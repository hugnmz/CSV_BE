import api from '../../api/axiosInstance';
import type { ApiResponse } from '../../types/api.types';
import { bytes, isObject, isUuid } from './chatValidation';

export type CallMediaMode = 'AUDIO' | 'VIDEO';

export type CallPhase =
  | 'IDLE'
  | 'OUTGOING'
  | 'INCOMING'
  | 'CONNECTING'
  | 'CONNECTED'
  | 'ENDED';

export type CallEndReason =
  | 'COMPLETED'
  | 'REJECTED'
  | 'CANCELLED'
  | 'BUSY'
  | 'TIMEOUT'
  | 'DISCONNECTED'
  | 'GLARE_LOSE'
  | 'ACCEPTED_ELSEWHERE'
  | 'PEER_OFFLINE'
  | 'FAILED';

export interface CallCredentials {
  iceTransportPolicy: RTCIceTransportPolicy;
  expiresAtEpochMillis: number;
  iceServers: RTCIceServer[];
}

export interface IncomingCallPayload {
  callId: string;
  conversationId: string;
  callerId: string;
  callerName: string;
  mediaMode: CallMediaMode;
  directAllowed: boolean;
  sdpOffer: string;
  credentials: CallCredentials;
}

export interface AcceptedPayload {
  callId: string;
  conversationId: string;
  directAllowed: boolean;
  sdpAnswer: string | null;
}

export interface IceForwardPayload {
  callId: string;
  ice: RTCIceCandidateInit;
}

export interface MediaStatePayload {
  callId: string;
  senderId: string;
  audioEnabled: boolean;
  videoEnabled: boolean;
}

export interface GlareLosePayload {
  losingCallId: string;
  winningCallId: string;
  conversationId: string;
}

export interface CallSummaryPayload {
  callId: string;
  conversationId: string;
  callerId: string;
  callerName: string;
  content: string;
  metadata: string;
  createdAt: string;
}

export interface EndedPayload {
  callId: string;
  conversationId: string;
  reason: CallEndReason;
  durationSeconds: number;
  summary: CallSummaryPayload | null;
}

export interface CallEvent {
  type:
    | 'ACK'
    | 'ERROR'
    | 'RINGING'
    | 'INCOMING_CALL'
    | 'ACCEPTED'
    | 'ICE'
    | 'MEDIA_STATE'
    | 'ENDED'
    | 'GLARE_LOSE'
    | 'ACCEPTED_ELSEWHERE';
  requestId: string | null;
  callId: string | null;
  payload: unknown;
  errorCode: string | null;
  retryable: boolean;
}

export interface CallMessageMetadata {
  version: number;
  callId: string;
  mediaMode: CallMediaMode;
  outcome: CallEndReason;
  durationSeconds: number;
}

export class CallError extends Error {
  readonly retryable: boolean;
  constructor(message: string, retryable = false) {
    super(message);
    this.retryable = retryable;
  }
}

const VALID_EVENT_TYPES = new Set([
  'ACK',
  'ERROR',
  'RINGING',
  'INCOMING_CALL',
  'ACCEPTED',
  'ICE',
  'MEDIA_STATE',
  'ENDED',
  'GLARE_LOSE',
  'ACCEPTED_ELSEWHERE',
]);

export function parseCallEvent(raw: string): CallEvent {
  if (bytes(raw) > 80_000) throw new CallError('CALL_FRAME_LIMIT');
  const parsed: unknown = JSON.parse(raw);
  if (
    !isObject(parsed) ||
    !VALID_EVENT_TYPES.has(String(parsed.type)) ||
    (parsed.requestId !== null && !isUuid(parsed.requestId)) ||
    (parsed.callId !== null && !isUuid(parsed.callId)) ||
    typeof parsed.retryable !== 'boolean'
  ) {
    throw new CallError('INVALID_CALL_EVENT');
  }
  return parsed as unknown as CallEvent;
}

export function parseCallMetadata(raw?: string): CallMessageMetadata | null {
  if (!raw) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (
      !isObject(value) ||
      typeof value.callId !== 'string' ||
      (value.mediaMode !== 'AUDIO' && value.mediaMode !== 'VIDEO') ||
      typeof value.outcome !== 'string' ||
      typeof value.durationSeconds !== 'number'
    ) {
      return null;
    }
    return value as unknown as CallMessageMetadata;
  } catch {
    return null;
  }
}

export const callApi = {
  async issueCredentials(
    conversationId: string,
    relayOnly: boolean,
    signal?: AbortSignal
  ): Promise<CallCredentials> {
    const response = await api.post<ApiResponse<CallCredentials>>(
      '/calls/credentials',
      { conversationId, relayOnly },
      { signal, timeout: 10_000 }
    );
    if (!response.data.success || !response.data.data) {
      throw new CallError('CALL_CREDENTIALS_FAILED', true);
    }
    return response.data.data;
  },
};
