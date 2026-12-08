import { Client, type StompConfig } from '@stomp/stompjs';
import { useAuthStore } from '../../stores/authStore';
import { peerBus } from './PeerBus';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import type {
    ChatMessage,
    SendTextResult,
} from '../../types/chat.types';
import {
    MAX_TEXT_BYTES,
    parseChatMessage,
    utf8Size,
} from './chatProtocol';

/**
 * URL WebSocket STOMP. Thứ tự ưu tiên:
 * 1. VITE_WS_URL (vd: wss://api.hungnm.id.vn/ws)
 * 2. Origin của VITE_API_BASE_URL nếu là URL tuyệt đối (FE và BE khác subdomain)
 * 3. window.location.origin (dev proxy / same-origin qua Nginx)
 */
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

interface SessionCallbacks {
    onMessage: (message: ChatMessage) => void;
    onConnected: () => void;
    onReceipt?: () => void;
}

/**
 * Quản lý một kết nối STOMP theo account/phiên đăng nhập ở cấp ứng dụng.
 * Đóng/thu nhỏ cửa sổ chat không làm mất subscriber. Lớp này nhận sự kiện realtime;
 * đường gửi bền vững/offline do ChatSyncService phụ trách khi backend bật durable.
 */
export class RealtimeSession {
    private readonly createClient: (config: StompConfig) => Client;

    constructor(createClient: (config: StompConfig) => Client = (config) => new Client(config)) {
        this.createClient = createClient;
    }
    private client: Client | null = null;
    private generation = 0;

    /**
     * Kết nối mới phải đợi teardown kết nối cũ.
     * Callback cũ bị vô hiệu ngay bằng generation.
     */
    private teardown: Promise<void> = Promise.resolve();

    start(
        accountId: string,
        callbacks: SessionCallbacks
    ): () => void {
        this.stop();

        const generation = this.generation;
        const sessionVersion = useAuthStore.getState().sessionVersion;
        let cancelled = false;

        // Kiểm tra cả account, generation và sessionVersion: cùng account đăng nhập lại
        // vẫn là phiên mới, nên callback của socket trước logout không được cập nhật store.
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

        useChatRuntimeStore
            .getState()
            .setConnection('CONNECTING');

        void this.teardown.then(() => {
            if (!isCurrent()) return;

            const client = this.createClient({
                brokerURL: resolveWebSocketUrl(),
                reconnectDelay: 3_000 + Math.floor(Math.random() * 2_000),
                connectionTimeout: 10_000,
                heartbeatIncoming: 10_000,
                heartbeatOutgoing: 10_000,
                debug: () => {
                    // Không log token, STOMP body hoặc nội dung chat.
                },
            });

            this.client = client;

            // Mỗi lần reconnect đọc token hiện tại từ auth store, không giữ token ở lần tạo client.
            // Đây là bước lấy token mới nhất, không tự thay thế cơ chế refresh token của lớp auth.
            client.beforeConnect = async () => {
                if (!isCurrent()) {
                    await client.deactivate({ force: true });
                    return;
                }

                const token = useAuthStore.getState().accessToken;

                if (!token) {
                    await client.deactivate({ force: true });
                    return;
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

                // Subscriber tập trung nhận tin kể cả khi chưa mở cửa sổ hội thoại.
                // Parser loại frame sai trước khi store/UI dùng dữ liệu.
                client.subscribe('/user/queue/messages', (frame) => {
                    if (!isCurrent()) return;

                    const message = parseChatMessage(frame.body);

                    if (!message) {
                        useChatRuntimeStore
                            .getState()
                            .setConnection(
                                'ERROR',
                                'Nhận được dữ liệu chat không hợp lệ.'
                            );
                        return;
                    }

                    useChatRuntimeStore.getState().receive(message);
                    callbacks.onMessage(message);
                });

                // Event receipt là tín hiệu yêu cầu đồng bộ snapshot từ server. Không lấy một
                // event đến muộn rồi tự ghi đè trực tiếp trạng thái READ đang có trong store.
                if (callbacks.onReceipt) client.subscribe('/user/queue/receipts', () => {
                    if (isCurrent()) callbacks.onReceipt?.();
                });
                useChatRuntimeStore
                    .getState()
                    .setConnection('CONNECTED');

                peerBus.attach(client);
                callbacks.onConnected();
            };

            client.onWebSocketClose = () => {
                if (!isCurrent()) return;
                peerBus.detach(client);

                useChatRuntimeStore
                    .getState()
                    .setConnection('RECONNECTING');
            };

            client.onStompError = () => {
                if (!isCurrent()) return;
                peerBus.detach(client);

                useChatRuntimeStore
                    .getState()
                    .setConnection(
                        'ERROR',
                        'Kết nối chat bị từ chối. Kiểm tra phiên đăng nhập.'
                    );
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
        if (previous) peerBus.detach(previous);

        useChatRuntimeStore.getState().setConnection('IDLE');

        if (previous) {
            this.teardown = this.teardown
                .then(() => previous.deactivate({ force: true }))
                .catch(() => {
                    // Client đã bị fence; không cho lỗi teardown hồi sinh session.
                });
        }
    }

    /**
     * Đường gửi tương thích khi durable chưa bật. Publish thành công chỉ chờ echo,
     * không chứng minh DB đã commit. Timeout chuyển UNKNOWN và không tự retry vì
     * writer cũ chưa có bảo đảm idempotency như đường ChatSyncService mới.
     */
    sendText(
        conversationId: string,
        rawContent: string
    ): SendTextResult {
        const auth = useAuthStore.getState();
        const runtime = useChatRuntimeStore.getState();
        const content = rawContent.trim();

        if (
            !content ||
            !conversationId ||
            utf8Size(content) > MAX_TEXT_BYTES
        ) {
            return { ok: false, code: 'INVALID_CONTENT' };
        }

        if (
            !auth.isAuthenticated ||
            !auth.user ||
            runtime.accountId !== auth.user.id ||
            !this.client?.connected
        ) {
            return { ok: false, code: 'NOT_CONNECTED' };
        }

        const clientMessageId = crypto.randomUUID();

        const added = runtime.addPending({
            id: clientMessageId,
            clientMessageId,
            conversationId,
            senderId: auth.user.id,
            senderName: auth.user.fullName,
            content,
            sequenceNumber: null,
            createdAt: new Date().toISOString(),
            sendState: 'SENDING',
        });

        if (!added) {
            return { ok: false, code: 'TOO_MANY_PENDING' };
        }

        try {
            this.client.publish({
                destination: '/app/chat.send',
                headers: {
                    'content-type': 'application/json',
                },
                body: JSON.stringify({
                    conversationId,
                    content,
                    clientMessageId,
                }),
            });

            return { ok: true, clientMessageId };
        } catch {
            useChatRuntimeStore
                .getState()
                .markUnknown(clientMessageId);

            return { ok: false, code: 'PUBLISH_FAILED' };
        }
    }
}

export const realtimeSession = new RealtimeSession();
