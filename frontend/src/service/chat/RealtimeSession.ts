import { Client, type StompConfig } from '@stomp/stompjs';
import { refreshAccessToken } from '../../api/axiosInstance';
import { useAuthStore } from '../../stores/authStore';
import { peerBus } from './PeerBus';
import { chatSyncBus } from './ChatSyncBus';
import { mediaStatusBus } from '../media/mediaStatusBus';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';

// refresh token trước 30s
function isJwtExpiringSoon(token: string, skewSeconds = 30): boolean {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return false;
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized.padEnd(normalized.length + ((4 - (normalized.length % 4)) % 4), '=');
    const payload = JSON.parse(atob(padded)) as { exp?: unknown };
    if (typeof payload.exp !== 'number') return false;
    return payload.exp <= Math.floor(Date.now() / 1000) + skewSeconds;
  } catch {
    return false;
  }
}

export function resolveWebSocketUrl(): string {
  const explicit = import.meta.env?.VITE_WS_URL as string | undefined;
  if (explicit) return explicit;

  const apiBase = import.meta.env?.VITE_API_BASE_URL as string | undefined;
  let origin = window.location.origin;
  if (apiBase && /^https?:\/\//i.test(apiBase)) {
    origin = new URL(apiBase).origin;
  }

  const url = new URL('/ws', origin);
  url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
  return url.toString();
}

export interface SignalingAttachment {
  attach: (client: Client) => void;
  detach: (expected?: Client) => void;
}

interface SessionCallbacks {
  onConnected: () => void;
}

export class RealtimeSession {
  private readonly createClient: (config: StompConfig) => Client;
  private readonly attachments = new Set<SignalingAttachment>([peerBus, mediaStatusBus, chatSyncBus]);
  private client: Client | null = null;
  private generation = 0;
  private teardown: Promise<void> = Promise.resolve();

  constructor(createClient: (config: StompConfig) => Client = config => new Client(config)) {
    this.createClient = createClient;
  }

  registerAttachment(attachment: SignalingAttachment): () => void {
    this.attachments.add(attachment);
    if (this.client?.connected) {
      attachment.attach(this.client);
    }
    return () => {
      attachment.detach(this.client ?? undefined);
      this.attachments.delete(attachment);
    };
  }

  start(accountId: string, callbacks: SessionCallbacks): () => void {
    this.stop();

    const generation = this.generation;
    const sessionVersion = useAuthStore.getState().sessionVersion;
    let cancelled = false;

    const isCurrent = () => {
      const auth = useAuthStore.getState();
      return (
        !cancelled &&
        generation === this.generation &&
        auth.sessionVersion === sessionVersion &&
        auth.isAuthenticated &&
        auth.user?.id === accountId &&
        Boolean(auth.accessToken)
      );
    };

    useChatRuntimeStore.getState().setConnection('CONNECTING');

    void this.teardown.then(() => {
      if (!isCurrent()) return;

      const client = this.createClient({
        brokerURL: resolveWebSocketUrl(),
        reconnectDelay: 3_000 + Math.floor(Math.random() * 2_000),
        connectionTimeout: 10_000,
        heartbeatIncoming: 10_000,
        heartbeatOutgoing: 10_000,
        debug: () => {},
      });

      this.client = client;

      client.beforeConnect = async () => {
        if (!isCurrent()) {
          await client.deactivate({ force: true });
          return;
        }
        let token = useAuthStore.getState().accessToken;
        if (!token) {
          await client.deactivate({ force: true });
          return;
        }
        if (isJwtExpiringSoon(token)) {
          try {
            token = await refreshAccessToken(sessionVersion);
          } catch {
            if (!isCurrent()) {
              await client.deactivate({ force: true });
            }
            throw new Error('ACCESS_TOKEN_REFRESH_FAILED');
          }
          if (!isCurrent()) {
            await client.deactivate({ force: true });
            return;
          }
        }
        client.connectHeaders = {
          Authorization: `Bearer ${token}`,
        };
      };

      client.onConnect = () => {
        if (!isCurrent()) {
          void client.deactivate({ force: true });
          return;
        }
        useChatRuntimeStore.getState().setConnection('CONNECTED');
        for (const attachment of this.attachments) {
          attachment.attach(client);
        }
        callbacks.onConnected();
      };

      client.onWebSocketClose = () => {
        if (!isCurrent()) return;
        for (const attachment of this.attachments) {
          attachment.detach(client);
        }
        useChatRuntimeStore.getState().setConnection('RECONNECTING');
      };

      client.onStompError = () => {
        if (!isCurrent()) return;
        for (const attachment of this.attachments) {
          attachment.detach(client);
        }
        useChatRuntimeStore
          .getState()
          .setConnection('ERROR', 'Kết nối báo hiệu bị từ chối. Kiểm tra phiên đăng nhập.');
      };

      client.activate();
    });

    return () => {
      cancelled = true;
      if (generation === this.generation) {
        this.stop();
      }
    };
  }

  stop(): void {
    this.generation += 1;
    const previous = this.client;
    this.client = null;
    if (previous) {
      for (const attachment of this.attachments) {
        attachment.detach(previous);
      }
    }
    useChatRuntimeStore.getState().setConnection('IDLE');
    if (previous) {
      this.teardown = this.teardown
        .then(() => previous.deactivate({ force: true }))
        .catch(() => {});
    }
  }
}

export const realtimeSession = new RealtimeSession();
