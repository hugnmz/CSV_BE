import axios from 'axios';
import { useAuthStore } from '../../stores/authStore';
import { useCallStore } from '../../stores/callStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { useChatStore } from '../../stores/chatStore';
import type { ChatCapabilities, ChatMessage, InboxState, SendTextResult } from '../../types/chat.types';
import type { PeerPreview } from './peerProtocol';
import { chatLocalDatabase, LocalChatError, type ChatLocalDatabase, type LocalSession } from './ChatLocalDatabase';
import { chatSyncApi } from '../../api/chatSyncApi';
import { peerRuntime } from './PeerRuntime';
import { MAX_TEXT_BYTES, utf8Size } from './chatProtocol';

interface OutboxCallbacks {
  inbox: (state: InboxState[]) => void;
  changed: () => void;
  onCapabilities?: (capabilities: ChatCapabilities) => void;
}

export class ChatOutboxService {
  private generation = 0;
  private sessionVersion = -1;
  private session?: LocalSession;
  private controller?: AbortController;
  private timer?: ReturnType<typeof setInterval>;
  private onlineHandler?: () => void;
  private flight?: Promise<void>;
  private nudgeFlight?: Promise<void>;
  private readonly pendingNudges = new Map<string, number>();
  private syncRevision = 0;
  private syncedRevision = -1;
  private callbacks?: OutboxCallbacks;
  private readonly db: ChatLocalDatabase;
  private readonly api: typeof chatSyncApi;

  constructor(db = chatLocalDatabase, api = chatSyncApi) {
    this.db = db;
    this.api = api;
  }

  get available(): boolean {
    return Boolean(this.session);
  }

  start(account: string, callbacks: OutboxCallbacks): () => void {
    this.stop();
    const generation = this.generation;
    const version = useAuthStore.getState().sessionVersion;
    this.sessionVersion = version;
    const controller = new AbortController();
    this.controller = controller;
    this.callbacks = callbacks;

    const current = () =>
      this.generation === generation &&
      useAuthStore.getState().sessionVersion === version &&
      useAuthStore.getState().user?.id === account &&
      !controller.signal.aborted;

    this.onlineHandler = () => {
      if (current()) {
        this.syncRevision++;
        void this.tick();
      }
    };
    window.addEventListener('online', this.onlineHandler);

    void (async () => {
      const session = await this.db.session(account);
      if (!current()) return;
      this.session = session;
      useChatRuntimeStore.getState().setDurable(true);

      const local = await this.db.recent(session);
      if (!current()) return;
      for (const message of local) {
        useChatRuntimeStore.getState().receive(message);
      }
      await this.restorePending(session, current);

      const configure = async () => {
        if (!current()) return;
        try {
          const capabilities = await this.api.capabilities(controller.signal);
          if (!current()) return;
          peerRuntime.configure(capabilities.protocolVersion === 1 && capabilities.peer === true);
          useChatRuntimeStore.getState().setAttachments(capabilities.attachments === true);
          callbacks.onCapabilities?.(capabilities);
          this.syncRevision++;
          await this.tick();
        } catch (error) {
          if (current() && error instanceof LocalChatError) this.localError();
        }
      };

      await configure();
      if (!current()) return;

      // Timer 3s dùng flush outbox lên server; /inbox + /sync toàn bộ chạy lúc mở phiên / reconnect,
      // còn đồng bộ fallback tức thì theo từng hội thoại được kích hoạt bởi STOMP /user/queue/chat-sync.
      this.timer = setInterval(() => {
        void this.tick();
      }, 3000);
    })().catch(() => {
      if (current()) this.localError();
    });

    return () => {
      if (this.generation === generation) this.stop();
    };
  }

  stop(): void {
    this.generation++;
    this.controller?.abort();
    this.controller = undefined;
    if (this.timer) clearInterval(this.timer);
    this.timer = undefined;
    if (this.onlineHandler) {
      window.removeEventListener('online', this.onlineHandler);
      this.onlineHandler = undefined;
    }
    this.session = undefined;
    this.flight = undefined;
    this.nudgeFlight = undefined;
    this.pendingNudges.clear();
    this.syncRevision++;
    useChatRuntimeStore.getState().setDurable(false);
    useChatRuntimeStore.getState().setAttachments(false);
  }

  async clear(account: string): Promise<void> {
    await this.db.clear(account);
  }

  reconnect(): void {
    this.syncRevision++;
    void this.tick();
  }

  syncConversation(conversationId: string, latestSequence = 0): void {
    if (!conversationId) return;
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return;

    const existing = this.pendingNudges.get(conversationId) ?? 0;
    this.pendingNudges.set(conversationId, Math.max(existing, latestSequence));

    if (this.nudgeFlight) return;
    const flight = this.drainNudges(session, controller)
      .catch(error => {
        if (this.current(session, controller) && error instanceof LocalChatError) {
          this.localError();
        }
      })
      .finally(() => {
        if (this.nudgeFlight === flight) {
          this.nudgeFlight = undefined;
          if (this.pendingNudges.size > 0 && this.current(session, controller)) {
            const [nextId, nextSeq] = this.pendingNudges.entries().next().value as [string, number];
            this.syncConversation(nextId, nextSeq);
          }
        }
      });
    this.nudgeFlight = flight;
  }


  async sendText(conversationId: string, raw: string): Promise<SendTextResult> {
    return this.enqueue(conversationId, raw);
  }

  async sendAttachment(conversationId: string, attachment: { id: string; filename: string }): Promise<SendTextResult> {
    return this.enqueue(conversationId, attachment.filename, attachment.id);
  }

  async receivePeerChat(preview: PeerPreview): Promise<void> {
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return;
    if (preview.senderId === session.account) return;

    const message: ChatMessage = {
      id: `peer:${preview.senderId}:${preview.clientMessageId}`,
      conversationId: preview.conversationId,
      senderId: preview.senderId,
      content: preview.content,
      sequenceNumber: 0,
      createdAt: preview.createdAt ?? new Date().toISOString(),
      clientMessageId: preview.clientMessageId,
      persistence: 'local',
      kind: preview.kind ?? (preview.attachmentId ? 'FILE' : 'TEXT'),
      attachmentId: preview.attachmentId,
    };

    useChatRuntimeStore.getState().receive(message);
    const activeChats = useChatStore.getState().activeChats;
    const isWindowVisible = activeChats.some(
      chat => chat.conversation.id === preview.conversationId && !chat.isMinimized
    );
    if (!isWindowVisible) {
      useChatRuntimeStore.getState().incrementUnread(preview.conversationId);
    }

    try {
      await this.db.save(session, [message]);
      this.callbacks?.changed();
    } catch {
      this.localError();
    }
  }

  async recordLocalMessage(message: ChatMessage): Promise<void> {
    const session = this.session;
    const controller = this.controller;
    useChatRuntimeStore.getState().receive(message);
    if (!session || !controller || !this.current(session, controller)) return;
    try {
      await this.db.save(session, [message]);
      this.callbacks?.changed();
    } catch {
      this.localError();
    }
  }

  async observe(messages: ChatMessage[]): Promise<void> {
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return;
    const persisted = messages.filter(item => item.persistence === 'persisted');
    if (persisted.length === 0) return;
    try {
      for (let index = 0; index < persisted.length; index += 100) {
        if (!this.current(session, controller)) return;
        await this.db.save(session, persisted.slice(index, index + 100));
      }
      if (!this.current(session, controller)) return;
      for (const message of persisted) {
        useChatRuntimeStore.getState().receive(message);
      }
      this.callbacks?.changed();
    } catch {
      if (this.current(session, controller)) this.localError();
    }
  }

  async discard(id: string): Promise<void> {
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return;
    try {
      await this.db.discard(session, id);
      if (this.current(session, controller)) {
        useChatRuntimeStore.getState().removePending(id);
      }
    } catch {
      if (this.current(session, controller)) this.localError();
    }
  }

  tick(): Promise<void> {
    if (this.flight) return this.flight;
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return Promise.resolve();
    const flight = this.flush(session, controller)
      .catch(error => {
        if (this.current(session, controller) && error instanceof LocalChatError) {
          this.localError();
        }
      })
      .finally(() => {
        if (this.flight === flight) this.flight = undefined;
      });
    this.flight = flight;
    return flight;
  }

  private async enqueue(conversationId: string, raw: string, attachmentId?: string): Promise<SendTextResult> {
    const content = raw.trim();
    if (!content || !conversationId || utf8Size(content) > MAX_TEXT_BYTES) {
      return { ok: false, code: 'INVALID_CONTENT' };
    }
    const session = this.session;
    const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) {
      return { ok: false, code: 'NOT_CONNECTED' };
    }

    const clientMessageId = crypto.randomUUID();
    const createdAt = new Date().toISOString();
    const payload = {
      conversationId,
      content,
      clientMessageId,
      ...(attachmentId ? { attachmentId } : {}),
    };

    try {
      await this.db.enqueue(session, payload, createdAt);
      if (!this.current(session, controller)) return { ok: false, code: 'NOT_CONNECTED' };
      useChatRuntimeStore.getState().upsertPending({
        id: clientMessageId,
        clientMessageId,
        conversationId,
        senderId: session.account,
        senderName: useAuthStore.getState().user?.fullName,
        content,
        createdAt,
        sequenceNumber: null,
        kind: attachmentId ? 'FILE' : 'TEXT',
        attachmentId,
        sendState: 'QUEUED',
      });
      peerRuntime.sendChat(payload, createdAt);
      peerRuntime.notifyQueued();
      void this.tick();
      return { ok: true, clientMessageId };
    } catch (error) {
      return {
        ok: false,
        code:
          error instanceof LocalChatError && error.message === 'TOO_MANY_PENDING'
            ? 'TOO_MANY_PENDING'
            : 'LOCAL_STORAGE_FAILED',
      };
    }
  }

  private async restorePending(session: LocalSession, current: () => boolean): Promise<void> {
    const rows = await this.db.pending(session);
    if (!current()) return;
    for (const row of rows) {
      useChatRuntimeStore.getState().upsertPending({
        id: row.id,
        clientMessageId: row.id,
        conversationId: row.payload.conversationId,
        senderId: session.account,
        senderName: useAuthStore.getState().user?.fullName,
        content: row.payload.content,
        createdAt: row.createdAt,
        sequenceNumber: null,
        kind: row.payload.attachmentId ? 'FILE' : 'TEXT',
        attachmentId: row.payload.attachmentId,
        sendState: row.error ? 'FAILED' : 'QUEUED',
        errorCode: row.error,
      });
    }
  }

  private async flush(session: LocalSession, controller: AbortController): Promise<void> {
    const current = () => this.current(session, controller);
    const rows = await this.db.pending(session);
    const due = rows.filter(row => !row.error && row.nextAttemptAt <= Date.now()).slice(0, 20);

    if (due.length > 0 && peerRuntime.canFlush) {
      for (const row of due) {
        useChatRuntimeStore.getState().markSending(row.id);
      }
      try {
        const result = await this.api.sendBatch(
          due.map(row => row.payload),
          controller.signal
        );
        if (!current()) return;
        const senderName = useAuthStore.getState().user?.fullName;
        const saved = await this.db.markSent(session, result.acceptedClientMessageIds, senderName);
        if (!current()) return;
        for (const msg of saved) {
          useChatRuntimeStore.getState().receive(msg);
        }
        this.callbacks?.changed();
      } catch (error) {
        if (!current()) return;
        const status = axios.isAxiosError(error) ? error.response?.status : undefined;
        const details = axios.isAxiosError(error) ? error.response?.data?.errors : undefined;
        const permanent =
          details?.retryable === false || status === 400 || status === 403 || status === 409 || status === 422;
        const code = typeof details?.errorCode === 'string' ? details.errorCode : status ? `HTTP_${status}` : undefined;

        for (const row of due) {
          await this.db.retryLater(session, row.id, permanent ? code ?? 'SEND_REJECTED' : undefined);
        }
        await this.restorePending(session, current);
      }
    }

    if (!current() || this.syncedRevision === this.syncRevision) return;
    const targetRevision = this.syncRevision;
    try {
      const inbox = await this.api.inbox(controller.signal);
      if (!current()) return;
      this.callbacks?.inbox(inbox);
      for (const item of inbox) {
        let cursor = await this.db.cursor(session, item.conversationId);
        let rounds = 0;
        let hasMore = true;
        while (hasMore && rounds++ < 5) {
          const page = await this.api.sync(item.conversationId, cursor, controller.signal);
          if (!current()) return;
          await this.db.save(session, page.messages, {
            conversation: item.conversationId,
            sequence: page.nextSequence,
          });
          for (const message of page.messages) {
            useChatRuntimeStore.getState().receive(message);
          }
          cursor = page.nextSequence;
          hasMore = page.hasMore;
        }
      }
      this.syncedRevision = targetRevision;
      this.callbacks?.changed();
    } catch (error) {
      if (current() && error instanceof LocalChatError) this.localError();
    }
  }

  private async drainNudges(session: LocalSession, controller: AbortController): Promise<void> {
    const current = () => this.current(session, controller);
    while (this.pendingNudges.size > 0 && current()) {
      const next = this.pendingNudges.entries().next().value as [string, number] | undefined;
      if (!next) break;
      const [conversationId, targetSequence] = next;
      this.pendingNudges.delete(conversationId);

      let cursor = await this.db.cursor(session, conversationId);
      if (!current()) return;
      if (targetSequence > 0 && cursor >= targetSequence) continue;

      let rounds = 0;
      let hasMore = true;
      let syncedAny = false;

      while (hasMore && rounds++ < 5 && current()) {
        const page = await this.api.sync(conversationId, cursor, controller.signal);
        if (!current()) return;

        const existingMessages = useChatRuntimeStore.getState().messages;
        const activeChats = useChatStore.getState().activeChats;
        const isWindowVisible = activeChats.some(
          chat => chat.conversation.id === conversationId && !chat.isMinimized
        );
        const callState = useCallStore.getState();
        const isInCallForConversation =
          callState.conversationId === conversationId && callState.phase === 'CONNECTED';

        await this.db.save(session, page.messages, {
          conversation: conversationId,
          sequence: page.nextSequence,
        });
        if (!current()) return;

        for (const message of page.messages) {
          const alreadySeen = existingMessages.some(
            item =>
              item.id === message.id ||
              Boolean(
                item.clientMessageId &&
                  message.clientMessageId &&
                  item.clientMessageId === message.clientMessageId &&
                  item.senderId === message.senderId &&
                  item.conversationId === message.conversationId
              )
          );
          useChatRuntimeStore.getState().receive(message);
          if (!alreadySeen && message.senderId !== session.account) {
            if (!isWindowVisible) {
              useChatRuntimeStore.getState().incrementUnread(conversationId);
            }
            if (isInCallForConversation) {
              callState.bumpInCallUnread();
            }
          }
          syncedAny = true;
        }

        cursor = page.nextSequence;
        hasMore = page.hasMore;
      }

      if (syncedAny && current()) {
        this.callbacks?.changed();
      }
    }
  }

  private current(session: LocalSession, controller: AbortController): boolean {
    return (
      this.session === session &&
      this.controller === controller &&
      !controller.signal.aborted &&
      useAuthStore.getState().sessionVersion === this.sessionVersion &&
      useAuthStore.getState().user?.id === session.account
    );
  }

  private localError(): void {
    useChatRuntimeStore
      .getState()
      .setLocalError('Không thể lưu dữ liệu chat cục bộ trên trình duyệt này.');
  }
}

export const chatOutboxService = new ChatOutboxService();
