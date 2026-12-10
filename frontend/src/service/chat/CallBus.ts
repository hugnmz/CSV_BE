import type { Client, StompSubscription } from '@stomp/stompjs';
import type { SignalingAttachment } from './RealtimeSession';
import { bytes } from './chatValidation';
import { CallError, parseCallEvent, type CallEvent } from './callProtocol';

interface PendingRequest {
  resolve: (event: CallEvent) => void;
  reject: (reason: Error) => void;
  timer: ReturnType<typeof setTimeout>;
}

export type CallCommandName = 'invite' | 'accept' | 'ice' | 'media-state' | 'end';

export class CallBus implements SignalingAttachment {
  private client?: Client;
  private subscription?: StompSubscription;
  private readonly pending = new Map<string, PendingRequest>();
  private readonly listeners = new Set<(event: CallEvent) => void>();

  get ready(): boolean {
    return this.client?.connected === true;
  }

  attach(client: Client): void {
    this.detach();
    this.client = client;
    this.subscription = client.subscribe('/user/queue/call-signals', frame => {
      if (this.client !== client) return;
      try {
        const event = parseCallEvent(frame.body);
        if (event.requestId) {
          const entry = this.pending.get(event.requestId);
          if (entry) {
            clearTimeout(entry.timer);
            this.pending.delete(event.requestId);
            if (event.type === 'ERROR') {
              entry.reject(new CallError(event.errorCode ?? 'CALL_COMMAND_REJECTED', event.retryable));
            } else {
              entry.resolve(event);
            }
          }
        }
        for (const listener of this.listeners) {
          try {
            listener(event);
          } catch {
            continue;
          }
        }
      } catch {
        this.rejectPending(new CallError('INVALID_CALL_EVENT'));
      }
    });
  }

  detach(expected?: Client): void {
    if (expected && this.client !== expected) return;
    try {
      this.subscription?.unsubscribe();
    } catch {
      void 0;
    }
    this.subscription = undefined;
    this.client = undefined;
    this.rejectPending(new CallError('CALL_SOCKET_CLOSED', true));
  }

  request(command: CallCommandName, payload: object): Promise<CallEvent> {
    const client = this.client;
    if (!client?.connected) {
      return Promise.reject(new CallError('CALL_SOCKET_UNAVAILABLE', true));
    }
    const requestId = crypto.randomUUID();
    const body = JSON.stringify({ ...payload, requestId });
    if (bytes(body) > 75_000) {
      return Promise.reject(new CallError('CALL_COMMAND_TOO_LARGE'));
    }
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(requestId);
        reject(new CallError('CALL_COMMAND_TIMEOUT', true));
      }, 6000);
      this.pending.set(requestId, { resolve, reject, timer });
      try {
        client.publish({
          destination: `/app/call.${command}`,
          headers: { 'content-type': 'application/json' },
          body,
        });
      } catch {
        clearTimeout(timer);
        this.pending.delete(requestId);
        reject(new CallError('CALL_PUBLISH_FAILED', true));
      }
    });
  }

  onEvent(listener: (event: CallEvent) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private rejectPending(error: Error): void {
    for (const entry of this.pending.values()) {
      clearTimeout(entry.timer);
      entry.reject(error);
    }
    this.pending.clear();
  }
}

export const callBus = new CallBus();
