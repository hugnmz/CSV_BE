import api from '../../api/axiosInstance';
import type { ApiResponse } from '../../types/api.types';
import { bytes, isObject, isUuid } from './chatValidation';
export { bytes, isObject, isUuid } from './chatValidation';

export interface Owner {
  sessionId: string;
  ownerGeneration: number;
  leaseMillis: number;
  heartbeatMillis: number;
  maxPeerLinks: number;
  directEnabled: boolean;
}

export interface Link {
  id: string;
  conversationId: string;
  selfSessionId: string;
  remoteSessionId: string;
  remoteAccountId: string;
  generation: number;
  policyVersion: number;
  revision: number;
  initiator: boolean;
  directAllowed: boolean;
  ownConsent: boolean;
  peerConsent: boolean;
}

export interface OwnerState { owner: Owner; links: Link[] }
export type SignalKind = 'OFFER' | 'ANSWER' | 'ICE' | 'CLOSE';
export interface SignalFrame {
  link: Link;
  negotiationId: string;
  kind: SignalKind;
  sdp: string | null;
  ice: RTCIceCandidateInit | null;
}
export interface PeerEvent {
  type: 'REGISTERED' | 'HEARTBEAT' | 'ACK' | 'ERROR' | 'LINK' | 'CLOSED' | 'SIGNAL';
  requestId: string | null;
  payload: unknown;
  errorCode: string | null;
  retryable: boolean;
}
export interface Credentials {
  linkId: string;
  generation: number;
  policyVersion: number;
  iceTransportPolicy: RTCIceTransportPolicy;
  expiresAtEpochMillis: number;
  iceServers: RTCIceServer[];
}
export interface PeerPreview {
  conversationId: string;
  senderId: string;
  clientMessageId: string;
  content: string;
  kind?: 'TEXT' | 'FILE';
  attachmentId?: string;
  createdAt?: string;
}

export class PeerError extends Error {
  readonly retryable: boolean;
  constructor(message: string, retryable = true) { super(message); this.retryable = retryable; }
}

const positive = (value: unknown): value is number => typeof value === 'number'
  && Number.isSafeInteger(value) && value > 0;

export function parseLink(value: unknown): Link {
  if (!isObject(value) || !isUuid(value.id) || !isUuid(value.conversationId)
    || !isUuid(value.selfSessionId) || !isUuid(value.remoteSessionId)
    || !isUuid(value.remoteAccountId) || !positive(value.generation)
    || !positive(value.policyVersion) || !positive(value.revision)
    || typeof value.initiator !== 'boolean' || typeof value.directAllowed !== 'boolean'
    || typeof value.ownConsent !== 'boolean' || typeof value.peerConsent !== 'boolean'
    || value.directAllowed !== (value.ownConsent && value.peerConsent)) {
    throw new PeerError('INVALID_PEER_LINK', false);
  }
  return value as unknown as Link;
}

export function parseOwnerState(value: unknown): OwnerState {
  if (!isObject(value) || !isObject(value.owner) || !Array.isArray(value.links)) {
    throw new PeerError('INVALID_PEER_OWNER', false);
  }
  const owner = value.owner;
  if (!isUuid(owner.sessionId) || !positive(owner.ownerGeneration)
    || !positive(owner.leaseMillis) || owner.leaseMillis > 120_000
    || !positive(owner.heartbeatMillis) || owner.heartbeatMillis > 40_000
    || !positive(owner.maxPeerLinks) || owner.maxPeerLinks > 64
    || typeof owner.directEnabled !== 'boolean' || value.links.length > owner.maxPeerLinks) {
    throw new PeerError('INVALID_PEER_OWNER', false);
  }
  return { owner: owner as unknown as Owner, links: value.links.map(parseLink) };
}

export function parseEvent(raw: string): PeerEvent {
  if (bytes(raw) > 65_536) throw new PeerError('PEER_FRAME_LIMIT', false);
  const value: unknown = JSON.parse(raw);
  if (!isObject(value)
    || !['REGISTERED', 'HEARTBEAT', 'ACK', 'ERROR', 'LINK', 'CLOSED', 'SIGNAL'].includes(String(value.type))
    || (value.requestId !== null && !isUuid(value.requestId))
    || typeof value.retryable !== 'boolean'
    || (value.errorCode !== null && typeof value.errorCode !== 'string')) {
    throw new PeerError('INVALID_PEER_EVENT', false);
  }
  return value as unknown as PeerEvent;
}

export function parseSignal(value: unknown): SignalFrame {
  if (!isObject(value) || !isUuid(value.negotiationId)
    || !['OFFER', 'ANSWER', 'ICE'].includes(String(value.kind))) {
    throw new PeerError('INVALID_PEER_SIGNAL', false);
  }
  if (value.kind === 'ICE') {
    if (!isObject(value.ice) || typeof value.ice.candidate !== 'string'
      || value.ice.candidate.length > 2048
      || /[\r\n\0]/.test(value.ice.candidate)
      || (value.ice.sdpMid !== null && typeof value.ice.sdpMid !== 'string')
      || (value.ice.sdpMLineIndex !== null && (!Number.isInteger(value.ice.sdpMLineIndex)
        || Number(value.ice.sdpMLineIndex) < 0 || Number(value.ice.sdpMLineIndex) > 8))) {
      throw new PeerError('INVALID_PEER_ICE', false);
    }
  } else if (typeof value.sdp !== 'string' || bytes(value.sdp) > 49_152) {
    throw new PeerError('INVALID_PEER_SDP', false);
  }
  return { ...value, link: parseLink(value.link) } as unknown as SignalFrame;
}

export function linkAuth(owner: Owner, link: Link) {
  return { sessionId: owner.sessionId, ownerGeneration: owner.ownerGeneration,
    linkId: link.id, generation: link.generation, policyVersion: link.policyVersion };
}

async function post(path: string, payload: unknown, signal: AbortSignal): Promise<unknown> {
  const response = await api.post<ApiResponse<unknown>>(`/webrtc/${path}`, payload,
    { signal, timeout: 10_000 });
  if (!response.data.success || response.data.data == null) throw new PeerError('INVALID_PEER_RESPONSE');
  return response.data.data;
}

export const peerApi = {
  async create(owner: Owner, conversationId: string, signal: AbortSignal): Promise<Link> {
    return parseLink(await post('peer-links', { sessionId: owner.sessionId,
      ownerGeneration: owner.ownerGeneration, conversationId }, signal));
  },
  async consent(owner: Owner, link: Link, allowed: boolean, signal: AbortSignal): Promise<Link> {
    return parseLink(await post('consent', { auth: linkAuth(owner, link), allowed }, signal));
  },
  async credentials(owner: Owner, link: Link, signal: AbortSignal): Promise<Credentials> {
    const value = await post('credentials', linkAuth(owner, link), signal);
    if (!isObject(value) || value.linkId !== link.id || value.generation !== link.generation
      || value.policyVersion !== link.policyVersion
      || value.iceTransportPolicy !== (link.directAllowed ? 'all' : 'relay')
      || typeof value.expiresAtEpochMillis !== 'number'
      || value.expiresAtEpochMillis < Date.now() + 30_000
      || !Array.isArray(value.iceServers) || value.iceServers.length !== 1) {
      throw new PeerError('INVALID_TURN_CREDENTIALS', false);
    }
    const server: unknown = value.iceServers[0];
    if (!isObject(server) || !Array.isArray(server.urls) || server.urls.length === 0
      || !server.urls.every(url => typeof url === 'string' && /^turns?:/.test(url))
      || typeof server.username !== 'string' || typeof server.credential !== 'string') {
      throw new PeerError('INVALID_TURN_SERVER', false);
    }
    return value as unknown as Credentials;
  },
};
