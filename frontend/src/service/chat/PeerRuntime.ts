import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';
import { usePeerStore } from '../../stores/peerStore';
import { peerBus } from './PeerBus';
import { isUuid, parseOwnerState, type Owner, type PeerPreview } from './peerProtocol';
import { PeerConnectionManager } from './PeerConnectionManager';
import type { ChatAttachment } from '../../api/chatAttachmentApi';

const FALLBACK_GROUP = '00000000-0000-0000-0000-000000000000';

/** Owner lock cục bộ + server lease. Follower vẫn được enqueue vào IndexedDB chung. */
export class PeerRuntime {
  private enabled = false;
  private lifecycle?: AbortController;
  private ownerLifecycle?: AbortController;
  private owner?: Owner;
  private leaseUntil = 0;
  private manager?: PeerConnectionManager;
  private channel?: BroadcastChannel;
  private unsubscribeConnection?: () => void;
  private unsubscribeEvent?: () => void;
  private unsubscribeChats?: () => void;
  private accountId?: string;
  private sessionVersion = -1;
  private onPreview?: (preview: PeerPreview) => void;
  private onWake?: () => void;

  get canFlush(): boolean { return !this.enabled || this.isOwner(); }

  start(accountId: string, sessionVersion: number, onPreview: (preview: PeerPreview) => void, onWake: () => void): () => void {
    this.stop();
    const lifecycle = new AbortController();
    this.lifecycle = lifecycle; this.accountId = accountId; this.sessionVersion = sessionVersion;
    this.onPreview = onPreview; this.onWake = onWake;
    if (typeof BroadcastChannel !== 'undefined') {
      this.channel = new BroadcastChannel(`csv-chat-owner:${accountId}`);
      this.channel.onmessage = event => { if (event.data === 'OUTBOX_CHANGED' && this.isOwner()) this.onWake?.(); };
    }
    this.unsubscribeConnection = peerBus.onConnection(ready => {
      usePeerStore.setState({ signaling: ready ? 'READY' : 'OFFLINE' });
      this.restartOwner();
    });
    this.unsubscribeEvent = peerBus.onEvent(event => { if (this.isOwner()) this.manager?.accept(event); });
    this.unsubscribeChats = useChatStore.subscribe(() => { if (this.manager && this.isOwner()) this.warm(this.manager); });
    usePeerStore.setState({ signaling: peerBus.ready ? 'READY' : 'OFFLINE' });
    this.restartOwner();
    return () => { if (this.lifecycle === lifecycle) this.stop(); };
  }

  configure(enabled: boolean): void {
    if (this.enabled === enabled) return;
    this.enabled = enabled;
    usePeerStore.setState({ enabled });
    this.restartOwner();
  }
  sendChat(payload: { conversationId: string; clientMessageId: string; content: string; attachmentId?: string }, createdAt?: string): void {
    if (this.isOwner()) this.manager?.sendChat(payload, createdAt);
  }
  preview(payload: { conversationId: string; clientMessageId: string; content: string }): void {
    this.sendChat(payload);
  }
  notifyQueued(): void { this.channel?.postMessage('OUTBOX_CHANGED'); if (this.canFlush) this.onWake?.(); }
  offerFile(file: File, attachment: ChatAttachment): boolean {
    return this.isOwner() && Boolean(this.manager?.offerFile(file, attachment));
  }
  acceptFile(id: string): void { if (this.isOwner()) this.manager?.acceptFile(id); }
  cancelFile(id: string): void { this.manager?.cancelFile(id); }
  async consent(conversationId: string, allowed: boolean): Promise<void> {
    if (!this.isOwner() || !this.manager) throw new Error('PEER_OWNER_REQUIRED');
    await this.manager.consent(conversationId, allowed);
  }
  stop(): void {
    this.lifecycle?.abort(); this.ownerLifecycle?.abort(); this.manager?.close();
    this.manager = undefined; this.owner = undefined; this.leaseUntil = 0;
    this.unsubscribeConnection?.(); this.unsubscribeEvent?.(); this.unsubscribeChats?.();
    this.channel?.close(); this.channel = undefined;
    this.lifecycle = undefined; this.accountId = undefined; this.onPreview = undefined; this.onWake = undefined;
    usePeerStore.setState({ owner: false, directEnabled: false, signaling: 'OFFLINE', links: {} });
  }
  private current(): boolean {
    const auth = useAuthStore.getState();
    return Boolean(this.lifecycle && !this.lifecycle.signal.aborted && auth.isAuthenticated
      && auth.user?.id === this.accountId && auth.sessionVersion === this.sessionVersion);
  }
  private isOwner(): boolean {
    return this.current() && this.enabled && peerBus.ready && Boolean(this.owner)
      && !this.ownerLifecycle?.signal.aborted && performance.now() < this.leaseUntil;
  }
  private restartOwner(): void {
    this.ownerLifecycle?.abort(); this.manager?.close();
    this.manager = undefined; this.owner = undefined; this.leaseUntil = 0;
    usePeerStore.setState({ owner: false, links: {} });
    const lifecycle = this.lifecycle;
    const accountId = this.accountId;
    if (!lifecycle || !accountId || !this.current() || !this.enabled || !peerBus.ready) return;
    const controller = new AbortController();
    this.ownerLifecycle = controller;
    const abort = () => controller.abort();
    lifecycle.signal.addEventListener('abort', abort, { once: true });
    void (async () => {
      try {
        if ('locks' in navigator) {

          // các tab tranh nhau giữ web lock
          await navigator.locks.request(`chat-owner:${accountId}`, { signal: controller.signal }, async () => {

            // tab bị đóng thì retunr
            if (controller.signal.aborted) return;

            // Chỉ khởi tạo browser group khi đang giữ Web Lock.
            const key = `csv-chat-owner-group:${accountId}`;
            let groupId: string | null = null;
            try {
              groupId = localStorage.getItem(key);
              if (!isUuid(groupId)) { groupId = crypto.randomUUID();
                localStorage.setItem(key, groupId);
              }
            } catch { groupId = FALLBACK_GROUP; }
            await this.serveOwner(controller, groupId);
          });
        } else {
          // Không Web Locks: server chỉ cấp một owner/group/account.
          await this.serveOwner(controller, FALLBACK_GROUP);
        }
      } catch { /* Có thể bị abort hoặc lease đang thuộc tab khác. */ }
      finally {
        lifecycle.signal.removeEventListener('abort', abort);
        if (this.ownerLifecycle === controller) {
          this.manager?.close(); this.manager = undefined; this.owner = undefined; this.leaseUntil = 0;
          usePeerStore.setState({ owner: false, links: {} });
          if (!controller.signal.aborted && this.current() && this.enabled && peerBus.ready) {
            const retry = setTimeout(() => {
              if (this.ownerLifecycle === controller) this.restartOwner();
            }, 2000);
            controller.signal.addEventListener('abort', () => clearTimeout(retry), { once: true });
          }
        }
      }
    })();
  }
  private async serveOwner(controller: AbortController, ownerGroupId: string): Promise<void> {
    let acquired: Owner | undefined;
    try {
      const sentAt = performance.now();
      const response = await peerBus.request('register', { ownerGroupId });
      const registered = parseOwnerState(response.payload);
      acquired = registered.owner;
      if (controller.signal.aborted || !this.current()) return;

      this.owner = acquired;

      // thời gian hết hạn từ lúc sentAt
      this.leaseUntil = sentAt + acquired.leaseMillis - 1000;
      if (!this.isOwner()) throw new Error('PEER_LEASE_EXPIRED');
      const manager = new PeerConnectionManager(() => this.owner,
        () => this.ownerLifecycle === controller && this.isOwner(), controller.signal,
        preview => { if (this.ownerLifecycle === controller && this.isOwner()) this.onPreview?.(preview); });
      this.manager = manager;
      usePeerStore.setState({ owner: true, directEnabled: acquired.directEnabled });
      this.onWake?.();
      manager.reconcile(registered.links, sentAt); this.warm(manager);

      // kiểm tra tín hiệu có bị ngắt ko và bắn heartbeat để gia hạn lease
      while (!controller.signal.aborted && this.current()) {
        await this.pause(acquired.heartbeatMillis, controller.signal);
        if (!this.isOwner()) throw new Error('PEER_LEASE_EXPIRED');
        const startedAt = performance.now();
        const response = await peerBus.request('heartbeat', { sessionId: acquired.sessionId, ownerGeneration: acquired.ownerGeneration });
        if (controller.signal.aborted || !this.current()) return;
        const state = parseOwnerState(response.payload);
        if (state.owner.sessionId !== acquired.sessionId || state.owner.ownerGeneration !== acquired.ownerGeneration) throw new Error('PEER_OWNER_STALE');
        this.leaseUntil = startedAt + state.owner.leaseMillis - 1000;
        if (!this.isOwner()) throw new Error('PEER_LEASE_EXPIRED');
        manager.reconcile(state.links, startedAt); this.warm(manager);
      }
    } finally {
      if (this.ownerLifecycle === controller) {
        this.owner = undefined; this.leaseUntil = 0; this.manager?.close(); this.manager = undefined;
        usePeerStore.setState({ owner: false, links: {} });
      }
      if (acquired && peerBus.ready) {
        try { await peerBus.request('release', { sessionId: acquired.sessionId, ownerGeneration: acquired.ownerGeneration }); }
        catch { /* TTL/disconnect sẽ thu hồi owner nếu không gửi được release. */ }
      }
    }
  }
  private warm(manager: PeerConnectionManager): void {
    const state = useChatStore.getState();
    const conversations = new Set(state.activeChats.map(chat => chat.conversation.id));
    if (state.activeConversation) conversations.add(state.activeConversation.id);
    for (const conversationId of conversations) void manager.open(conversationId);
  }
  private pause(milliseconds: number, signal: AbortSignal): Promise<void> {
    return new Promise((resolve, reject) => {
      if (signal.aborted) { reject(new Error('ABORTED')); return; }
      const abort = () => { clearTimeout(timer); signal.removeEventListener('abort', abort); reject(new Error('ABORTED')); };
      const timer = setTimeout(() => { signal.removeEventListener('abort', abort); resolve(); }, milliseconds);
      signal.addEventListener('abort', abort, { once: true });
    });
  }
}
export const peerRuntime = new PeerRuntime();
