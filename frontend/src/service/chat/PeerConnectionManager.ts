import type { ChatMessageSendPayload } from '../../types/chat.types';
import { usePeerStore } from '../../stores/peerStore';
import type { ChatAttachment } from '../../api/chatAttachmentApi';
import { FileTransferManager, type FileEndpoint } from './FileTransferManager';
import { peerBus, type PeerBus } from './PeerBus';
import {
  bytes,
  isObject,
  isUuid,
  linkAuth,
  parseLink,
  parseSignal,
  peerApi,
  type Link,
  type Owner,
  type PeerEvent,
  type PeerPreview,
  type SignalFrame,
  type SignalKind,
} from './peerProtocol';

interface QueuedIce {
  negotiationId: string;
  ice: RTCIceCandidateInit;
}

interface OutboundChatItem {
  payload: ChatMessageSendPayload;
  createdAt: string;
}

interface Entry {
  link: Link;
  bornAt: number;
  lastUsed: number;
  pc?: RTCPeerConnection;
  control?: RTCDataChannel;
  file?: RTCDataChannel;
  ready: Promise<void>;
  chain: Promise<void>;
  negotiationId?: string;
  descriptionSent: boolean;
  remoteIce: QueuedIce[];
  localIce: RTCIceCandidateInit[];
  verified: boolean;
  rxStarted: number;
  rxCount: number;
  timers: Set<ReturnType<typeof setTimeout>>;
  files?: FileEndpoint;
}

interface Attempt {
  startedAt: number;
  count: number;
  nextAt: number;
}

interface Dependencies {
  api: typeof peerApi;
  bus: PeerBus;
  createPeer: (configuration: RTCConfiguration) => RTCPeerConnection;
}

export class PeerConnectionManager {
  private readonly entries = new Map<string, Entry>();
  private readonly opening = new Map<string, Promise<void>>();
  private readonly attempts = new Map<string, Attempt>();
  private readonly outboundQueues = new Map<string, OutboundChatItem[]>();
  private closed = false;
  private readonly dependencies: Dependencies;
  private readonly owner: () => Owner | undefined;
  private readonly active: () => boolean;
  private readonly signal: AbortSignal;
  private readonly onPreview: (preview: PeerPreview) => void;
  private readonly revoked = new Map<string, Link>();
  private readonly files = new FileTransferManager();

  constructor(
    owner: () => Owner | undefined,
    active: () => boolean,
    signal: AbortSignal,
    onPreview: (preview: PeerPreview) => void,
    dependencies: Partial<Dependencies> = {}
  ) {
    this.owner = owner;
    this.active = active;
    this.signal = signal;
    this.onPreview = onPreview;
    this.dependencies = {
      api: peerApi,
      bus: peerBus,
      createPeer: configuration => new RTCPeerConnection(configuration),
      ...dependencies,
    };
  }

  async open(conversationId: string): Promise<void> {
    if (this.closed || !this.active() || !isUuid(conversationId)) return;
    const existing = [...this.entries.values()].find(entry => entry.link.conversationId === conversationId);
    if (existing) {
      existing.lastUsed = performance.now();
      return existing.ready;
    }
    const opening = this.opening.get(conversationId);
    if (opening) return opening;
    const owner = this.owner();
    if (!owner) return;

    if (this.entries.size + this.opening.size >= owner.maxPeerLinks) {
      this.evictLeastRecentlyUsed();
    }
    if (this.entries.size + this.opening.size >= owner.maxPeerLinks || !this.allowAttempt(conversationId)) return;

    const flight = (async () => {
      const link = await this.dependencies.api.create(owner, conversationId, this.signal);
      if (!this.active() || this.closed) return;
      await this.ensure(link).ready;
    })()
      .catch(() => undefined)
      .finally(() => {
        if (this.opening.get(conversationId) === flight) this.opening.delete(conversationId);
      });
    this.opening.set(conversationId, flight);
    return flight;
  }

  accept(event: PeerEvent): void {
    if (!this.active() || this.closed) return;
    try {
      if (event.type === 'LINK') {
        this.ensure(parseLink(event.payload));
        return;
      }
      if (event.type === 'CLOSED' && isObject(event.payload)) {
        const entry = typeof event.payload.linkId === 'string' ? this.entries.get(event.payload.linkId) : undefined;
        if (entry && entry.link.generation === event.payload.generation) this.dispose(entry, false);
        return;
      }
      if (event.type !== 'SIGNAL') return;
      const frame = parseSignal(event.payload);
      const entry = this.ensure(frame.link);
      if (entry.link.generation !== frame.link.generation) return;
      entry.chain = entry.chain
        .then(() => entry.ready)
        .then(async () => {
          if (this.live(entry)) await this.apply(entry, frame);
        })
        .catch(() => this.dispose(entry, true));
    } catch {
      return;
    }
  }

  reconcile(links: Link[], heartbeatStartedAt: number): void {
    if (!this.active() || this.closed) return;
    const ids = new Set(links.map(link => link.id));
    for (const entry of this.entries.values()) {
      if (entry.bornAt < heartbeatStartedAt && !ids.has(entry.link.id)) this.dispose(entry, false);
    }
    for (const link of links) {
      try {
        this.ensure(link);
      } catch {
        continue;
      }
    }
  }

  sendChat(payload: ChatMessageSendPayload, createdAt = new Date().toISOString()): void {
    if (!this.active() || this.closed) return;
    const entry = [...this.entries.values()].find(value => value.link.conversationId === payload.conversationId);
    if (entry && this.canTransmit(entry)) {
      this.transmitFrame(entry, { payload, createdAt });
      return;
    }
    this.enqueueOutbound(payload.conversationId, { payload, createdAt });
    if (!entry) void this.open(payload.conversationId);
  }

  preview(payload: ChatMessageSendPayload): void {
    this.sendChat(payload);
  }

  async consent(conversationId: string, allowed: boolean): Promise<void> {
    const entry = [...this.entries.values()].find(value => value.link.conversationId === conversationId);
    const owner = this.owner();
    const link = entry?.link ?? this.revoked.get(conversationId);
    if (!link || !owner || !this.active()) throw new Error('PEER_NOT_READY');
    if (!allowed) {
      this.revoked.set(conversationId, link);
      if (entry) this.dispose(entry, false);
    } else {
      this.revoked.delete(conversationId);
    }
    const updated = await this.dependencies.api.consent(owner, link, allowed, this.signal);
    if (!updated.directAllowed) this.revoked.delete(conversationId);
    if (this.active() && !this.closed) this.ensure(updated);
  }

  offerFile(file: File, attachment: ChatAttachment): boolean {
    const entry = [...this.entries.values()].find(value => value.link.conversationId === attachment.conversationId);
    return Boolean(entry?.files && this.files.offer(entry.files, file, attachment));
  }

  acceptFile(id: string): void {
    this.files.accept(id);
  }

  cancelFile(id: string): void {
    this.files.cancel(id);
  }

  close(): void {
    this.closed = true;
    this.files.close();
    for (const entry of [...this.entries.values()]) this.dispose(entry, false);
    this.opening.clear();
    this.attempts.clear();
    this.revoked.clear();
    this.outboundQueues.clear();
  }

  private evictLeastRecentlyUsed(): boolean {
    let victim: Entry | undefined;
    for (const entry of this.entries.values()) {
      if (!victim || entry.lastUsed < victim.lastUsed) {
        victim = entry;
      }
    }
    if (!victim) return false;
    this.dispose(victim, true);
    return true;
  }

  private enqueueOutbound(conversationId: string, item: OutboundChatItem): void {
    let queue = this.outboundQueues.get(conversationId);
    if (!queue) {
      if (this.outboundQueues.size >= 64) {
        const oldestKey = this.outboundQueues.keys().next().value;
        if (oldestKey) this.outboundQueues.delete(oldestKey);
      }
      queue = [];
      this.outboundQueues.set(conversationId, queue);
    }
    if (queue.some(existing => existing.payload.clientMessageId === item.payload.clientMessageId)) return;
    if (queue.length >= 32) queue.shift();
    queue.push(item);
  }

  private canTransmit(entry: Entry): boolean {
    const channel = entry.control;
    return Boolean(this.live(entry) && entry.verified && channel?.readyState === 'open' && channel.bufferedAmount <= 131_072);
  }

  private flushOutboundQueue(entry: Entry): void {
    if (!this.canTransmit(entry)) return;
    const queue = this.outboundQueues.get(entry.link.conversationId);
    if (!queue || queue.length === 0) return;

    while (queue.length > 0 && this.canTransmit(entry)) {
      const next = queue.shift()!;
      if (!this.transmitFrame(entry, next)) break;
    }
    if (queue.length === 0) {
      this.outboundQueues.delete(entry.link.conversationId);
    }
  }

  private transmitFrame(entry: Entry, item: OutboundChatItem): boolean {
    const channel = entry.control;
    if (!channel || channel.readyState !== 'open') return false;
    entry.lastUsed = performance.now();
    const raw = JSON.stringify({
      version: 1,
      type: 'TEXT',
      kind: item.payload.attachmentId ? 'FILE' : 'TEXT',
      linkId: entry.link.id,
      generation: entry.link.generation,
      policyVersion: entry.link.policyVersion,
      createdAt: item.createdAt,
      ...item.payload,
    });
    const maximum = entry.pc?.sctp?.maxMessageSize;
    if (bytes(raw) > 65_536 || (maximum && bytes(raw) > maximum)) return false;
    try {
      channel.send(raw);
      return true;
    } catch {
      this.dispose(entry, true);
      return false;
    }
  }

  private ensure(link: Link): Entry {
    const owner = this.owner();
    if (this.closed || !owner || !this.active() || link.selfSessionId !== owner.sessionId) {
      throw new Error('PEER_OWNER_STALE');
    }
    const revoked = this.revoked.get(link.conversationId);
    if (revoked) {
      if (link.directAllowed) {
        if (link.id === revoked.id && link.revision >= revoked.revision) this.revoked.set(link.conversationId, link);
        throw new Error('PEER_LOCAL_REVOKED');
      }
      this.revoked.delete(link.conversationId);
    }
    const existing = this.entries.get(link.id);
    if (existing) {
      if (existing.link.generation > link.generation || existing.link.revision > link.revision) return existing;
      if (existing.link.generation === link.generation) {
        existing.link = link;
        this.state(existing);
        return existing;
      }
      this.dispose(existing, false);
    }
    if (this.entries.size >= owner.maxPeerLinks && !this.evictLeastRecentlyUsed()) {
      throw new Error('PEER_CAPACITY');
    }
    const entry: Entry = {
      link,
      bornAt: performance.now(),
      lastUsed: performance.now(),
      ready: Promise.resolve(),
      chain: Promise.resolve(),
      descriptionSent: false,
      remoteIce: [],
      localIce: [],
      verified: false,
      rxStarted: performance.now(),
      rxCount: 0,
      timers: new Set(),
    };
    this.entries.set(link.id, entry);
    entry.files = {
      link: () => entry.link,
      live: () => this.live(entry) && entry.verified && entry.control?.readyState === 'open' && entry.file?.readyState === 'open',
      control: value => {
        if (entry.control?.readyState !== 'open' || entry.control.bufferedAmount > 131072) {
          throw new Error('FILE_CONTROL_UNAVAILABLE');
        }
        entry.lastUsed = performance.now();
        entry.control.send(JSON.stringify(value));
      },
      binary: value => {
        if (entry.file?.readyState !== 'open') throw new Error('FILE_CHANNEL_UNAVAILABLE');
        entry.lastUsed = performance.now();
        entry.file.send(value);
      },
      buffered: () => entry.file?.bufferedAmount ?? Number.MAX_SAFE_INTEGER,
      maximum: () => entry.pc?.sctp?.maxMessageSize ?? 0,
    };
    this.state(entry, 'SIGNALING');
    entry.ready = this.initialize(entry).catch(() => this.dispose(entry, true));
    return entry;
  }

  private async initialize(entry: Entry): Promise<void> {
    const owner = this.owner();
    if (!owner) return;
    const credentials = await this.dependencies.api.credentials(owner, entry.link, this.signal);
    if (!this.live(entry)) return;
    const pc = this.dependencies.createPeer({
      iceServers: credentials.iceServers,
      iceTransportPolicy: credentials.iceTransportPolicy,
      iceCandidatePoolSize: 2,
      bundlePolicy: 'max-bundle',
    });
    entry.pc = pc;
    pc.onicecandidate = event => {
      if (!event.candidate || !this.live(entry)) return;
      const candidate = event.candidate.toJSON();
      if (!entry.link.directAllowed && !/\styp relay(?:\s|$)/.test(candidate.candidate ?? '')) return;
      if (entry.localIce.length >= 128) {
        this.dispose(entry, true);
        return;
      }
      entry.localIce.push(candidate);
      if (entry.descriptionSent) this.flushLocalIce(entry);
    };
    pc.ondatachannel = event => this.bindChannel(entry, event.channel);
    pc.onconnectionstatechange = () => {
      if (!this.live(entry)) return;
      if (pc.connectionState === 'connected') {
        void this.verifyTransport(entry).catch(() => this.dispose(entry, true));
      } else if (pc.connectionState === 'failed' || pc.connectionState === 'closed') {
        this.dispose(entry, true);
      } else if (pc.connectionState === 'disconnected') {
        this.later(entry, 5000, () => {
          if (pc.connectionState === 'disconnected') this.dispose(entry, true);
        });
      }
    };
    this.state(entry, 'CONNECTING');
    this.later(entry, 15_000, () => {
      if (!entry.verified) this.dispose(entry, true);
    });
    this.later(entry, credentials.expiresAtEpochMillis - Date.now() - 30_000, () => this.dispose(entry, true));
    const idle = () => {
      if (performance.now() - entry.lastUsed > 180_000) this.dispose(entry, true);
      else this.later(entry, 30_000, idle);
    };
    this.later(entry, 30_000, idle);
    if (entry.link.initiator) {
      this.bindChannel(entry, pc.createDataChannel('chat-control', { ordered: true }));
      this.bindChannel(entry, pc.createDataChannel('file-data', { ordered: true }));
      entry.negotiationId = crypto.randomUUID();
      const offer = await pc.createOffer();
      if (!this.live(entry)) return;
      await pc.setLocalDescription(offer);
      if (!this.live(entry)) return;
      await this.send(entry, 'OFFER', pc.localDescription?.sdp);
      if (!this.live(entry)) return;
      entry.descriptionSent = true;
      this.flushLocalIce(entry);
    }
  }

  private async apply(entry: Entry, frame: SignalFrame): Promise<void> {
    const pc = entry.pc;
    if (!pc || frame.link.generation !== entry.link.generation || frame.link.policyVersion !== entry.link.policyVersion) {
      return;
    }
    if (frame.kind === 'ICE' && frame.ice) {
      if (!entry.link.directAllowed && frame.ice.candidate && !/\styp relay(?:\s|$)/.test(frame.ice.candidate)) {
        throw new Error('PEER_RELAY_REQUIRED');
      }
      if (entry.negotiationId && entry.negotiationId !== frame.negotiationId) return;
      if (entry.remoteIce.length >= 128) throw new Error('PEER_ICE_QUEUE_FULL');
      entry.remoteIce.push({ negotiationId: frame.negotiationId, ice: frame.ice });
      await this.flushRemoteIce(entry);
      return;
    }
    if (frame.kind === 'OFFER') {
      if (entry.link.initiator || pc.signalingState !== 'stable' || !frame.sdp) throw new Error('PEER_OFFER_COLLISION');
      entry.negotiationId = frame.negotiationId;
      await pc.setRemoteDescription({ type: 'offer', sdp: frame.sdp });
      if (!this.live(entry)) return;
      await this.flushRemoteIce(entry);
      const answer = await pc.createAnswer();
      if (!this.live(entry)) return;
      await pc.setLocalDescription(answer);
      if (!this.live(entry)) return;
      await this.send(entry, 'ANSWER', pc.localDescription?.sdp);
      if (!this.live(entry)) return;
      entry.descriptionSent = true;
      this.flushLocalIce(entry);
    } else if (frame.kind === 'ANSWER') {
      if (frame.negotiationId !== entry.negotiationId) return;
      if (!entry.link.initiator || pc.signalingState !== 'have-local-offer' || !frame.sdp) {
        throw new Error('PEER_INVALID_ANSWER');
      }
      await pc.setRemoteDescription({ type: 'answer', sdp: frame.sdp });
      if (this.live(entry)) await this.flushRemoteIce(entry);
    }
  }

  private flushLocalIce(entry: Entry): void {
    const candidates = entry.localIce.splice(0);
    entry.chain = entry.chain
      .then(async () => {
        for (const candidate of candidates) {
          if (!this.live(entry)) return;
          await this.send(entry, 'ICE', undefined, candidate);
        }
      })
      .catch(() => this.dispose(entry, true));
  }

  private async flushRemoteIce(entry: Entry): Promise<void> {
    const pc = entry.pc;
    if (!pc?.remoteDescription || !entry.negotiationId) return;
    for (const queued of entry.remoteIce.splice(0)) {
      if (!this.live(entry)) return;
      if (queued.negotiationId === entry.negotiationId && queued.ice.candidate) {
        await pc.addIceCandidate(queued.ice);
      }
    }
  }

  private async send(entry: Entry, kind: SignalKind, sdp?: string, ice?: RTCIceCandidateInit): Promise<void> {
    const owner = this.owner();
    if (!owner || !this.live(entry)) throw new Error('PEER_OWNER_STALE');
    await this.dependencies.bus.request('signal', {
      auth: linkAuth(owner, entry.link),
      negotiationId: entry.negotiationId ?? crypto.randomUUID(),
      kind,
      sdp,
      ice,
    });
  }

  private bindChannel(entry: Entry, channel: RTCDataChannel): void {
    if (!this.live(entry)) {
      channel.close();
      return;
    }
    if (channel.label === 'chat-control' && !entry.control) entry.control = channel;
    else if (channel.label === 'file-data' && !entry.file) entry.file = channel;
    else {
      channel.close();
      this.dispose(entry, true);
      return;
    }
    channel.binaryType = 'arraybuffer';
    channel.onopen = () => {
      if (channel.label === 'chat-control' && this.live(entry)) {
        this.flushOutboundQueue(entry);
      }
    };
    channel.onmessage = event => {
      if (!this.live(entry)) return;
      entry.lastUsed = performance.now();
      if (channel.label === 'chat-control') this.receiveText(entry, event.data);
      else if (entry.files && entry.verified) {
        void this.files.binary(entry.files, event.data).catch(() => this.dispose(entry, true));
      }
    };
    channel.onclose = () => {
      if (this.live(entry)) this.dispose(entry, true);
    };
    channel.onerror = () => {
      if (this.live(entry)) this.dispose(entry, true);
    };
  }

  private receiveText(entry: Entry, raw: unknown): void {
    try {
      const now = performance.now();
      if (now - entry.rxStarted >= 1000) {
        entry.rxStarted = now;
        entry.rxCount = 0;
      }
      if (++entry.rxCount > 60 || typeof raw !== 'string' || bytes(raw) > 65_536) throw new Error('PEER_FRAME_LIMIT');
      const value: unknown = JSON.parse(raw);
      if (
        !isObject(value) ||
        value.version !== 1 ||
        value.linkId !== entry.link.id ||
        value.generation !== entry.link.generation ||
        value.policyVersion !== entry.link.policyVersion ||
        value.conversationId !== entry.link.conversationId
      ) {
        throw new Error('INVALID_PEER_FRAME');
      }
      if (typeof value.type === 'string' && value.type.startsWith('FILE_')) {
        if (!entry.files || !entry.verified || bytes(raw) > 4096) throw new Error('INVALID_FILE_FRAME');
        void this.files.control(entry.files, value).catch(() => this.dispose(entry, true));
        return;
      }
      if (
        value.type !== 'TEXT' ||
        !isUuid(value.clientMessageId) ||
        typeof value.content !== 'string' ||
        !value.content.trim() ||
        bytes(value.content) > 8192
      ) {
        throw new Error('INVALID_PEER_TEXT');
      }
      const attachmentId = typeof value.attachmentId === 'string' && isUuid(value.attachmentId) ? value.attachmentId : undefined;
      const createdAt = typeof value.createdAt === 'string' && Number.isFinite(Date.parse(value.createdAt))
        ? value.createdAt
        : new Date().toISOString();
      entry.lastUsed = now;
      this.onPreview({
        conversationId: entry.link.conversationId,
        senderId: entry.link.remoteAccountId,
        clientMessageId: value.clientMessageId,
        content: value.content,
        kind: attachmentId ? 'FILE' : 'TEXT',
        attachmentId,
        createdAt,
      });
    } catch {
      this.dispose(entry, true);
    }
  }

  private async verifyTransport(entry: Entry): Promise<void> {
    const pc = entry.pc;
    if (!pc) return;
    for (let attempt = 0; attempt < 5; attempt++) {
      const stats = await pc.getStats();
      if (!this.live(entry)) return;
      let selectedId: string | undefined;
      stats.forEach(report => {
        if (report.type === 'transport') selectedId = report.selectedCandidatePairId;
      });
      let pair = selectedId ? stats.get(selectedId) : undefined;
      if (!pair) {
        stats.forEach(report => {
          if (report.type === 'candidate-pair' && report.state === 'succeeded' && report.nominated) pair = report;
        });
      }
      if (pair) {
        const local = stats.get(pair.localCandidateId);
        const remote = stats.get(pair.remoteCandidateId);
        if (local && remote) {
          const relay = local.candidateType === 'relay' && remote.candidateType === 'relay';
          if (!entry.link.directAllowed && !relay) throw new Error('PEER_PRIVACY_VIOLATION');
          entry.verified = true;
          this.state(entry, 'CONNECTED', relay ? 'relay' : 'direct');
          this.flushOutboundQueue(entry);
          return;
        }
      }
      await new Promise<void>(resolve => setTimeout(resolve, 100));
    }
    throw new Error('PEER_TRANSPORT_UNVERIFIED');
  }

  private live(entry: Entry): boolean {
    return !this.closed && !this.signal.aborted && this.active() && this.entries.get(entry.link.id) === entry;
  }

  private dispose(entry: Entry, notify: boolean): void {
    if (this.entries.get(entry.link.id) !== entry) return;
    this.entries.delete(entry.link.id);
    if (entry.files) this.files.detach(entry.files);
    for (const timer of entry.timers) clearTimeout(timer);
    entry.timers.clear();
    if (notify && this.active()) {
      const owner = this.owner();
      if (owner) {
        void this.dependencies.bus
          .request('signal', {
            auth: linkAuth(owner, entry.link),
            negotiationId: entry.negotiationId ?? crypto.randomUUID(),
            kind: 'CLOSE',
          })
          .catch(() => undefined);
      }
    }
    entry.pc?.close();
    usePeerStore.setState(previous => {
      if (this.revoked.has(entry.link.conversationId)) {
        return {
          links: {
            ...previous.links,
            [entry.link.id]: { link: entry.link, state: 'FALLBACK', transport: null },
          },
        };
      }
      const links = { ...previous.links };
      delete links[entry.link.id];
      return { links };
    });
  }

  private later(entry: Entry, delay: number, action: () => void): void {
    const timer = setTimeout(() => {
      entry.timers.delete(timer);
      if (this.live(entry)) action();
    }, Math.max(0, delay));
    entry.timers.add(timer);
  }

  private state(entry: Entry, state?: 'SIGNALING' | 'CONNECTING' | 'CONNECTED', transport?: 'relay' | 'direct'): void {
    usePeerStore.setState(previous => ({
      links: {
        ...previous.links,
        [entry.link.id]: {
          link: entry.link,
          state: state ?? previous.links[entry.link.id]?.state ?? 'SIGNALING',
          transport: transport ?? previous.links[entry.link.id]?.transport ?? null,
        },
      },
    }));
  }

  private allowAttempt(conversationId: string): boolean {
    const now = performance.now();
    let attempt = this.attempts.get(conversationId);
    if (!attempt || now - attempt.startedAt >= 60_000) attempt = { startedAt: now, count: 0, nextAt: 0 };
    if (attempt.count >= 5 || now < attempt.nextAt) return false;
    attempt.count++;
    attempt.nextAt = now + 3_000 * attempt.count;
    if (this.attempts.size >= 128 && !this.attempts.has(conversationId)) {
      const first = this.attempts.keys().next().value;
      if (first) this.attempts.delete(first);
    }
    this.attempts.set(conversationId, attempt);
    return true;
  }
}
