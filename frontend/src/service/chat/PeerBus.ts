import type { Client, StompSubscription } from '@stomp/stompjs';
import { bytes, parseEvent, PeerError, type PeerEvent } from './peerProtocol';

interface Pending {
  type: string;
  resolve: (event: PeerEvent) => void;
  reject: (reason: Error) => void;
  timer: ReturnType<typeof setTimeout>;
}

/** Application ACK trên socket hiện có; không dùng STOMP publish làm business ACK. */
export class PeerBus {
  private client?: Client;
  private subscription?: StompSubscription;
  private readonly pending = new Map<string, Pending>();
  private readonly events = new Set<(event: PeerEvent) => void>();
  private readonly connections = new Set<(ready: boolean) => void>();
  get ready(): boolean { return this.client?.connected === true; }

  attach(client: Client): void {
    this.detach();
    this.client = client;
    this.subscription = client.subscribe('/user/queue/webrtc-signals', frame => {
      if (this.client !== client) return;
      try {
        const event = parseEvent(frame.body);
        if (event.type === 'ERROR' && !event.requestId) {
          this.rejectPending(new PeerError(event.errorCode ?? 'PEER_COMMAND_REJECTED', event.retryable));
          return;
        }
        const pending = event.requestId ? this.pending.get(event.requestId) : undefined;
        if (pending && event.requestId) {
          if (event.type !== 'ERROR' && event.type !== pending.type) {
            throw new PeerError('INVALID_PEER_ACK', false);
          }
          clearTimeout(pending.timer);
          this.pending.delete(event.requestId);
          if (event.type === 'ERROR') pending.reject(new PeerError(event.errorCode ?? 'PEER_COMMAND_REJECTED', event.retryable));
          else pending.resolve(event);
        }
        for (const listener of this.events) {
          try { listener(event); } catch { /* Một subscriber không được phá lifecycle socket. */ }
        }
      } catch {
        this.rejectPending(new PeerError('INVALID_PEER_EVENT', false));
      }
    });
    for (const listener of this.connections) listener(true);
  }

  detach(expected?: Client): void {
    if (expected && this.client !== expected) return;
    try { this.subscription?.unsubscribe(); } catch { /* Socket đã đóng. */ }
    this.subscription = undefined;
    this.client = undefined;
    this.rejectPending(new PeerError('PEER_SOCKET_CLOSED'));
    for (const listener of this.connections) listener(false);
  }

  request(command: 'register' | 'heartbeat' | 'release' | 'signal', payload: object): Promise<PeerEvent> {
    const client = this.client;
    if (!client?.connected || this.pending.size >= 32) return Promise.reject(new PeerError('PEER_SOCKET_UNAVAILABLE'));
    const requestId = crypto.randomUUID();
    const body = JSON.stringify({ ...payload, requestId });
    if (bytes(body) > 60_000) return Promise.reject(new PeerError('PEER_COMMAND_TOO_LARGE', false));
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => { this.pending.delete(requestId); reject(new PeerError('PEER_COMMAND_TIMEOUT')); }, 5000);
      this.pending.set(requestId, { resolve, reject, timer,
        type: command === 'register' ? 'REGISTERED' : command === 'heartbeat' ? 'HEARTBEAT' : 'ACK' });
      try { client.publish({ destination: `/app/webrtc.${command}`,
        headers: { 'content-type': 'application/json' }, body }); }
      catch { clearTimeout(timer); this.pending.delete(requestId); reject(new PeerError('PEER_PUBLISH_FAILED')); }
    });
  }

  onEvent(listener: (event: PeerEvent) => void): () => void { this.events.add(listener); return () => this.events.delete(listener); }
  onConnection(listener: (ready: boolean) => void): () => void { this.connections.add(listener); return () => this.connections.delete(listener); }
  private rejectPending(error: Error): void {
    for (const pending of this.pending.values()) { clearTimeout(pending.timer); pending.reject(error); }
    this.pending.clear();
  }
}
export const peerBus = new PeerBus();
