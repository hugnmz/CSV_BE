import axios from 'axios';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import type { ChatMessage, SendTextResult, InboxState } from '../../types/chat.types';
import { chatLocalDatabase, LocalChatError, type ChatLocalDatabase, type LocalSession } from './ChatLocalDatabase';
import { chatSyncApi } from '../../api/chatSyncApi';
import { peerRuntime } from './PeerRuntime';
import { MAX_TEXT_BYTES, utf8Size } from './chatProtocol';

interface Callbacks { inbox: (state: InboxState[]) => void; changed: () => void }
/**
 * Điều phối phase 3 bên client: khôi phục local, gửi outbox, đẩy receipt và bù tin bị lỡ.
 * Không phụ thuộc cửa sổ chat đang mở; UI chỉ gửi command và đọc trạng thái từ store.
 * generation/sessionVersion ngăn kết quả bất đồng bộ của phiên cũ cập nhật account mới.
 */
export class ChatSyncService {
  private generation = 0;
  private sessionVersion = -1;
  private session?: LocalSession;
  private controller?: AbortController;
  private timer?: ReturnType<typeof setInterval>;
  private enabled = false;
  private flight?: Promise<void>;
  private syncRevision = 0;
  private syncedRevision = -1;
  private callbacks?: Callbacks;
  private db: ChatLocalDatabase;
  private api: typeof chatSyncApi;
  private readonly deferredReads = new Set<string>();
  constructor(db = chatLocalDatabase, api = chatSyncApi) { this.db = db; this.api = api; }

  get available(): boolean { return this.enabled && Boolean(this.session); }
  /**
   * Mở lifecycle sync theo account và phiên đăng nhập. Mỗi callback kiểm tra phiên
   * trước khi ghi store; token được refresh trong cùng phiên không làm mất outbox.
   */
  start(account: string, callbacks: Callbacks): () => void {
    this.stop();
    const generation = this.generation;
    const version = useAuthStore.getState().sessionVersion;
    this.sessionVersion = version;
    const controller = new AbortController();
    this.controller = controller;
    this.callbacks = callbacks;
    const current = () => this.generation === generation && useAuthStore.getState().sessionVersion === version
      && useAuthStore.getState().user?.id === account && !controller.signal.aborted;
    void (async () => {
      const session = await this.db.session(account);
      if (!current()) return;
      this.session = session;
      // Khôi phục capability đã xác nhận trước đó để giữ khả năng enqueue khi tạm offline.
      // Không tự bật durable cho account/thiết bị chưa từng được backend xác nhận.
      this.enabled = session.durable === true;
      useChatRuntimeStore.getState().setDurable(this.enabled);
      // Nạp bản nhận gần đây và các tin chờ trước khi gọi mạng để UI khôi phục trạng thái local.
      const local = await this.db.recent(session);
      if (!current()) return;
      for (const message of local) useChatRuntimeStore.getState().receive(message);
      await this.restorePending(session, current);
      const configure = async () => {
        if (!current()) return;
        try {
          const capabilities = await this.api.capabilities(controller.signal);
          if (!current()) return;
          peerRuntime.configure(capabilities.protocolVersion === 1 && capabilities.durable && capabilities.peer === true);
          this.enabled = capabilities.protocolVersion === 1 && capabilities.durable;
          await this.db.capability(session, this.enabled);
          if (!current()) return;
          useChatRuntimeStore.getState().setDurable(this.enabled);
          useChatRuntimeStore.getState().setAttachments(this.enabled && capabilities.attachments === true);
          if (this.enabled) await this.tick();
        } catch (error) { if (current() && error instanceof LocalChatError) this.localError(error); }
      };
      await configure();
      if (!current()) return;
      // Mỗi 3 giây thử xử lý hàng chờ; mỗi 10 nhịp yêu cầu đồng bộ đầy đủ lại.
      // Reconnect hoặc receipt live cũng có thể tăng revision để yêu cầu sync sớm hơn.
      let cycles = 0;
      this.timer = setInterval(() => {
        if (++cycles % 10 === 0) this.syncRevision++;
        if (this.enabled) void this.tick(); else void configure();
      }, 3000);
    })().catch(error => { if (current()) this.localError(error); });
    return () => { if (this.generation === generation) this.stop(); };
  }
  /**
   * Vô hiệu generation, hủy request và dừng timer. Method này không xóa dữ liệu local;
   * clear(account) chỉ được gọi riêng khi logout/đổi account theo chính sách đã chọn.
   */
  stop(): void {
    this.generation++;
    this.controller?.abort();
    this.controller = undefined;
    if (this.timer) clearInterval(this.timer);
    this.timer = undefined;
    this.session = undefined;
    this.enabled = false;
    this.deferredReads.clear();
    this.flight = undefined;
    this.syncRevision++;
    useChatRuntimeStore.getState().setDurable(false);
    useChatRuntimeStore.getState().setAttachments(false);
  }
  async clear(account: string): Promise<void> {
    await this.db.clear(account);
  }
  reconnect(): void { this.syncRevision++; void this.tick(); }
  private localError(_error: unknown): void {
    useChatRuntimeStore.getState().setLocalError('Không thể lưu dữ liệu chat trên thiết bị. Tin chưa lưu sẽ không được xác nhận đã nhận.');
  }
  private current(session: LocalSession, controller: AbortController): boolean {
    return this.session === session && this.controller === controller && !controller.signal.aborted
      && useAuthStore.getState().sessionVersion === this.sessionVersion
      && useAuthStore.getState().user?.id === session.account;
  }
  private async restorePending(session: LocalSession, current: () => boolean): Promise<void> {
    const rows = await this.db.pending(session);
    if (!current()) return;
    for (const row of rows) useChatRuntimeStore.getState().upsertPending({
      id: row.id, clientMessageId: row.id, conversationId: row.payload.conversationId,
      senderId: session.account, content: row.payload.content, createdAt: row.createdAt, sequenceNumber: null,
      kind: row.payload.attachmentId ? 'FILE' : 'TEXT', attachmentId: row.payload.attachmentId,
      sendState: row.error ? 'FAILED' : 'QUEUED', errorCode: row.error,
    });
  }
  /**
   * Nhận lệnh từ UI: validate, lưu outbox rồi kích hoạt flush. Thành công ở đây nghĩa là
   * đã xếp hàng bền vững, chưa có nghĩa server hoặc đối phương đã nhận.
   */
  async sendText(conversationId: string, raw: string): Promise<SendTextResult> {
    return this.enqueue(conversationId, raw);
  }
  async sendAttachment(conversationId: string, attachment: { id: string; filename: string }): Promise<SendTextResult> {
    return this.enqueue(conversationId, attachment.filename, attachment.id);
  }
  private async enqueue(conversationId: string, raw: string, attachmentId?: string): Promise<SendTextResult> {
    const content = raw.trim();
    if (!content || !conversationId || utf8Size(content) > MAX_TEXT_BYTES) return { ok: false, code: 'INVALID_CONTENT' };
    const session = this.session;
    const controller = this.controller;
    if (!this.enabled || !session || !controller || !this.current(session, controller)) return { ok: false, code: 'NOT_CONNECTED' };
    // Chỉ tạo UUID ở lần người dùng bắt đầu gửi. Các lần flush dùng lại payload đã lưu,
    // tuyệt đối không tạo UUID mới chỉ vì HTTP timeout hoặc mất kết nối.
    const clientMessageId = crypto.randomUUID();
    try {
      // Chờ IndexedDB commit trước khi báo QUEUED và xóa nội dung ô nhập ở UI.
      // Lỗi lưu local trả về lỗi để UI giữ lại bản nháp, chưa gửi HTTP ở bước này.
      await this.db.enqueue(session, { conversationId, content, clientMessageId, ...(attachmentId ? { attachmentId } : {}) });
      if (!this.current(session, controller)) return { ok: false, code: 'NOT_CONNECTED' };
      await this.restorePending(session, () => this.current(session, controller));
      peerRuntime.notifyQueued();
      void this.tick();
      return { ok: true, clientMessageId };
    } catch (error) {
      return { ok: false, code: error instanceof LocalChatError && error.message === 'TOO_MANY_PENDING'
        ? 'TOO_MANY_PENDING' : 'LOCAL_STORAGE_FAILED' };
    }
  }
  async discard(id: string): Promise<void> {
    const session = this.session; const controller = this.controller;
    if (!session || !controller || !this.current(session, controller)) return;
    try {
      await this.db.discard(session, id);
      if (this.current(session, controller)) useChatRuntimeStore.getState().removePending(id);
    } catch (error) { if (this.current(session, controller)) this.localError(error); }
  }
  /**
   * Đưa canonical từ history/live vào inbox local và store. Message cũ chưa có
   * persistence=persisted không được dùng để xác nhận lưu hoặc tạo receipt mới.
   */
  async observe(messages: ChatMessage[]): Promise<void> {
    const session = this.session; const controller = this.controller;
    if (!this.enabled || !session || !controller || !this.current(session, controller)) return;
    try {
      const canonical = messages.filter(message => message.persistence === 'persisted');
      for (let index = 0; index < canonical.length; index += 100) {
        if (!this.current(session, controller)) return;
        await this.db.save(session, canonical.slice(index, index + 100));
        await this.applyDeferredReads(session, () => this.current(session, controller));
      }
      if (!this.current(session, controller)) return;
      for (const message of canonical) useChatRuntimeStore.getState().receive(message);
      this.callbacks?.changed();
    } catch (error) { if (this.current(session, controller)) this.localError(error); }
  }
  /**
   * UI gọi khi message đủ điều kiện hiển thị/visible. Xếp READ vào local trước rồi
   * để flush gửi lên server; đóng UI hoặc mất mạng không làm mất receipt đang chờ.
   */
  async read(id: string): Promise<void> {
    const session = this.session; const controller = this.controller;
    if (!this.enabled || !session || !controller || !this.current(session, controller)) return;
    if (this.deferredReads.size < 100) this.deferredReads.add(id);
    try {
      if (await this.db.markRead(session, id)) this.deferredReads.delete(id);
      if (this.current(session, controller)) { peerRuntime.notifyQueued(); void this.tick(); }
    }
    catch (error) { if (this.current(session, controller)) this.localError(error); }
  }
  private async applyDeferredReads(session: LocalSession, current: () => boolean): Promise<void> {
    for (const id of [...this.deferredReads]) {
      if (!current()) return;
      if (await this.db.markRead(session, id)) this.deferredReads.delete(id);
    }
  }
  /**
   * Điểm kích hoạt dùng chung cho timer, reconnect và gửi tin. Chống chạy trùng vòng
   * flush trong một service; idempotency PostgreSQL vẫn cần cho trường hợp nhiều tab.
   */
  tick(): Promise<void> {
    // Một instance service chỉ có một vòng flush đang chạy. Các trigger từ timer,
    // reconnect và UI dùng chung Promise thay vì mở nhiều vòng gửi song song.
    if (this.flight) return this.flight;
    const session = this.session; const controller = this.controller;
    if (!this.enabled || !session || !controller || !this.current(session, controller)) return Promise.resolve();
    const flight = this.flush(session, controller).catch(error => {
      if (this.current(session, controller) && error instanceof LocalChatError) this.localError(error);
    }).finally(() => { if (this.flight === flight) this.flight = undefined; });
    this.flight = flight;
    return flight;
  }
  private async flush(session: LocalSession, controller: AbortController): Promise<void> {
    const current = () => this.current(session, controller);
    // Khối 1: Gửi tối đa 10 tin đủ thời gian retry. Tin lỗi vĩnh viễn vẫn nằm trong local
    // nhưng được bỏ qua cho đến khi người dùng chủ động bỏ khỏi hàng chờ.
    const rows = await this.db.pending(session);
    for (const row of rows.filter(row => !row.error && row.nextAttemptAt <= Date.now()).slice(0, 10)) {
      if (!current()) return;
      if (!peerRuntime.canFlush) break;
      try {
        peerRuntime.preview(row.payload);
        const canonical = await this.api.send(row.payload, controller.signal);
        if (!current()) return;
        // Chỉ nhận kết quả đúng identity đã gửi. Response của hội thoại/UUID khác không được
        // dùng để xóa tin chờ hiện tại, kể cả response đó có định dạng hợp lệ.
        if (canonical.clientMessageId !== row.id || canonical.senderId !== session.account
          || canonical.conversationId !== row.payload.conversationId
          || (canonical.attachmentId ?? null) !== (row.payload.attachmentId ?? null)) throw new Error('CANONICAL_ID_MISMATCH');
        await this.db.save(session, [canonical]);
        if (current()) useChatRuntimeStore.getState().receive(canonical);
      } catch (error) {
        if (!current()) return;
        const status = axios.isAxiosError(error) ? error.response?.status : undefined;
        const details = axios.isAxiosError(error) ? error.response?.data?.errors : undefined;
        // Ưu tiên chỉ dẫn retryable của lỗi nghiệp vụ; các lỗi dữ liệu/quyền/conflict
        // không được gửi lại vô hạn. Lỗi mạng hoặc server tạm thời dùng backoff của local DB.
        const permanent = details?.retryable === false || status === 400 || status === 403 || status === 409 || status === 422;
        const code = typeof details?.errorCode === 'string' ? details.errorCode : `HTTP_${status}`;
        await this.db.retryLater(session, row.id, permanent ? code : undefined);
      }
    }
    await this.restorePending(session, current);
    await this.applyDeferredReads(session, current);
    // Khối 2: Đẩy ACK đã lưu local. Receipt chỉ được xếp hàng sau khi inbox được commit;
    // nếu gửi lỗi thì giữ queue cho nhịp sau, không tự coi server đã ghi nhận.
    for (const receipt of (await this.db.receipts(session)).slice(0, 20)) {
      if (!current()) return;
      if (!peerRuntime.canFlush) break;
      try {
        const canonical = await this.api.receipt(receipt.id, receipt.type, controller.signal);
        if (!current()) return;
        await this.db.receiptDone(session, receipt, canonical);
        if (current()) useChatRuntimeStore.getState().receive(canonical);
      } catch { if (!current()) return; break; }
    }
    if (!current()) return;
    // Khối 3: Lấy unread và watermark chính thức từ server; không cộng dồn theo event live.
    const inbox = await this.api.inbox(controller.signal);
    if (!current()) return;
    this.callbacks?.inbox(inbox);
    const revision = this.syncRevision;
    if (this.syncedRevision !== revision) {
      // Khối 4: Lấy đủ các trang bị lỡ từ cursor đã commit. Chỉ ghi syncedRevision
      // sau khi hoàn tất toàn bộ; lỗi giữa chừng vẫn giữ yêu cầu sync cho nhịp tiếp theo.
      for (const conversation of inbox) {
        let cursor = await this.db.cursor(session, conversation.conversationId);
        for (;;) {
          if (!current()) return;
          const page = await this.api.sync(conversation.conversationId, cursor, controller.signal);
          if (!current()) return;
          // Message và cursor của trang cùng commit trong IndexedDB. Nếu quota/lưu thất bại,
          // không nhảy cursor; lần sau có thể lấy lại trang này và gộp theo canonical ID.
          await this.db.save(session, page.messages, { conversation: conversation.conversationId, sequence: page.nextSequence });
          if (!current()) return;
          for (const message of page.messages) useChatRuntimeStore.getState().receive(message);
          cursor = page.nextSequence;
          if (!page.hasMore) break;
        }
      }
      // Khối 5: Bù trạng thái nhận/đọc của tin cũ. Chỉ lấy message mới theo sequence
      // chưa đủ, vì receipt có thể đổi khi không có tin mới nào được gửi.
      const recent = await this.db.recent(session);
      for (let offset = 0; offset < recent.length; offset += 100) {
        if (!current()) return;
        const snapshots = await this.api.snapshots(recent.slice(offset, offset + 100).map(message => message.id), controller.signal);
        if (!current()) return;
        await this.db.save(session, snapshots);
        if (!current()) return;
        for (const message of snapshots) useChatRuntimeStore.getState().receive(message);
      }
      if (current()) this.syncedRevision = revision;
    }
    if (current()) this.callbacks?.changed();
  }
}
export const chatSyncService = new ChatSyncService();
