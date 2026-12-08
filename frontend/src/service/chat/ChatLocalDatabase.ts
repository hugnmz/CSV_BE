import type { ChatMessage, ChatMessageSendPayload } from '../../types/chat.types';

export interface LocalSession { account: string; epoch: string; durable?: boolean }
export interface PendingMessage {
  account: string; id: string; payload: ChatMessageSendPayload; createdAt: string;
  attempts: number; nextAttemptAt: number; error?: string;
}
export interface PendingReceipt { account: string; id: string; type: 'RECEIVED' | 'READ' }
type StoredMessage = ChatMessage & { account: string };
const stores = ['accounts', 'outbox', 'inbox', 'cursors', 'receipts'] as const;
export class LocalChatError extends Error {}
const request = <T>(value: IDBRequest<T>): Promise<T> => new Promise((resolve, reject) => {
  value.onsuccess = () => resolve(value.result);
  value.onerror = () => reject(value.error ?? new LocalChatError('LOCAL_STORAGE_FAILED'));
});
const completion = (tx: IDBTransaction) => new Promise<void>((resolve, reject) => {
  tx.oncomplete = () => resolve();
  tx.onabort = () => reject(tx.error ?? new LocalChatError('SESSION_CHANGED'));
  tx.onerror = () => { /* onabort supplies the final result */ };
});

/**
 * Adapter lưu chat trong IndexedDB, tách khỏi UI và các lời gọi HTTP.
 * Mỗi account có một epoch. Mọi thao tác kiểm tra epoch ngay trong transaction local;
 * khi logout đổi epoch, callback của phiên cũ không được ghi lại tin đã yêu cầu xóa.
 */
export class ChatLocalDatabase {
  private opening?: Promise<IDBDatabase>;
  /**
   * Mở và dùng lại một connection IndexedDB. Chỉ tạo schema khi nâng version;
   * khi tab khác nâng version thì đóng connection cũ để không chặn nâng cấp.
   */
  private open(): Promise<IDBDatabase> {
    if (!this.opening) {
      this.opening = new Promise<IDBDatabase>((resolve, reject) => {
        const operation = indexedDB.open('csv-chat-v1', 1);
        operation.onupgradeneeded = () => {
          const db = operation.result;
          // accounts: epoch và capability của account; các store còn lại có khóa ghép account + ID.
          // outbox giữ tin chờ gửi, inbox giữ bản nhận, cursors giữ mốc sync,
          // receipts giữ ACK nhận/đọc cần gửi. Index account giúp đọc/xóa đúng phạm vi tài khoản.
          db.createObjectStore('accounts', { keyPath: 'account' });
          for (const name of ['outbox', 'inbox', 'cursors', 'receipts']) {
            const store = db.createObjectStore(name, { keyPath: ['account', 'id'] });
            store.createIndex('account', 'account');
            if (name === 'inbox') store.createIndex('recent', ['account', 'createdTimestamp']);
          }
        };
        operation.onsuccess = () => {
          const db = operation.result;
          db.onversionchange = () => { db.close(); this.opening = undefined; };
          resolve(db);
        };
        operation.onerror = () => reject(operation.error);
        operation.onblocked = () => reject(new LocalChatError('LOCAL_STORAGE_BLOCKED'));
      }).catch(error => { this.opening = undefined; throw error; });
    }
    return this.opening;
  }
  /**
   * Chạy một đơn vị lưu local nguyên tử. Lỗi quota, lỗi request hoặc epoch sai làm abort;
   * caller chỉ được báo đã lưu/đã nhận sau khi transaction hoàn tất.
   */
  private async transaction<T>(action: (tx: IDBTransaction) => Promise<T>): Promise<T> {
    const db = await this.open();
    const tx = db.transaction([...stores], 'readwrite');
    const done = completion(tx);
    // Bắt cả lỗi abort khi phần xử lý action đã reject trước, tránh Promise rejection không được xử lý.
    // Chỉ resolve method sau sự kiện oncomplete, không coi request.put thành công là transaction đã commit.
    void done.catch(() => undefined);
    try { const result = await action(tx); await done; return result; }
    catch (error) { try { tx.abort(); } catch { /* already completed */ } await done.catch(() => undefined); throw error; }
  }
  private async fenced<T>(session: LocalSession, action: (tx: IDBTransaction) => Promise<T>): Promise<T> {
    return this.transaction(async tx => {
      const current = await request(tx.objectStore('accounts').get(session.account));
      // Kiểm tra nằm trong cùng transaction với action để logout và write không chen giữa hai bước.
      if (current?.epoch !== session.epoch) throw new LocalChatError('SESSION_CHANGED');
      return action(tx);
    });
  }
  /**
   * Lấy epoch đang có để reload tiếp tục đọc đúng hàng chờ. Chỉ tạo epoch mới
   * khi account chưa có dữ liệu; logout chủ động thay epoch ở clear().
   */
  async session(account: string): Promise<LocalSession> {
    return this.transaction(async tx => {
      const store = tx.objectStore('accounts');
      let current = await request(store.get(account));
      if (!current) { current = { account, epoch: crypto.randomUUID() }; store.put(current); }
      return current as LocalSession;
    });
  }
  /**
   * Lưu capability đã xác nhận với backend để lần reload sau có thể nhận biết
   * đường gửi durable khi tạm mất mạng. Việc khôi phục đăng nhập vẫn do lớp auth quản lý.
   */
  async capability(session: LocalSession, durable: boolean): Promise<void> {
    await this.fenced(session, async tx => {
      tx.objectStore('accounts').put({ ...session, durable });
    });
  }
  /**
   * Đổi epoch và xóa dữ liệu chat local của đúng account trong cùng transaction.
   * Không xóa lịch sử trên PostgreSQL; chỉ thực hiện chính sách xóa local khi logout.
   */
  async clear(account: string): Promise<void> {
    await this.transaction(async tx => {
      tx.objectStore('accounts').put({ account, epoch: crypto.randomUUID() });
      for (const name of stores.filter(name => name !== 'accounts')) {
        const store = tx.objectStore(name);
        const keys = await request(store.index('account').getAllKeys(account));
        for (const key of keys) store.delete(key);
      }
    });
  }
  /**
   * Ghi tin chờ trước khi gửi HTTP. UUID đã có trong payload và phải giữ nguyên qua retry;
   * giới hạn 100 dòng/account, không tự hết hạn hoặc âm thầm xóa tin chưa gửi.
   */
  async enqueue(session: LocalSession, payload: ChatMessageSendPayload): Promise<PendingMessage> {
    return this.fenced(session, async tx => {
      const store = tx.objectStore('outbox');
      // Kiểm tra quota và thêm tin trong cùng transaction, tránh hai tab đồng thời vượt giới hạn.
      // Không tự loại tin chưa rõ kết quả để nhường chỗ cho tin mới.
      if (await request(store.index('account').count(session.account)) >= 100) throw new LocalChatError('TOO_MANY_PENDING');
      const row = { account: session.account, id: payload.clientMessageId, payload,
        createdAt: new Date().toISOString(), attempts: 0, nextAttemptAt: 0 };
      store.add(row);
      return row;
    });
  }
  async pending(session: LocalSession): Promise<PendingMessage[]> {
    return this.fenced(session, tx => request(tx.objectStore('outbox').index('account').getAll(session.account)));
  }
  async discard(session: LocalSession, id: string): Promise<void> {
    await this.fenced(session, async tx => { tx.objectStore('outbox').delete([session.account, id]); });
  }
  /**
   * Lưu backoff tăng dần, tối đa khoảng 60 giây cộng jitter. attempts được chặn giá trị
   * để phép tính không tăng vô hạn; không phải giới hạn tổng số lần retry. permanent có giá trị
   * thì service sẽ giữ tin ở FAILED và không tự gửi lại.
   */
  async retryLater(session: LocalSession, id: string, permanent?: string): Promise<void> {
    await this.fenced(session, async tx => {
      const store = tx.objectStore('outbox');
      const row: PendingMessage | undefined = await request(store.get([session.account, id]));
      // Tab khác có thể đã nhận canonical và bỏ dòng này khỏi outbox; không tạo lại tin đã hoàn tất.
      if (!row) return;
      row.attempts = Math.min(row.attempts + 1, 20);
      row.nextAttemptAt = Date.now() + Math.min(60_000, 1000 * 2 ** row.attempts) + Math.random() * 1000;
      row.error = permanent;
      store.put(row);
    });
  }
  private async storeMessage(tx: IDBTransaction, session: LocalSession, message: ChatMessage): Promise<void> {
    if (message.persistence !== 'persisted') throw new LocalChatError('NOT_CANONICAL');
    const inbox = tx.objectStore('inbox');
    const previous: StoredMessage | undefined = await request(inbox.get([session.account, message.id]));
    // Giữ receipt đã biết khi nhận snapshot cũ hơn. Message canonical có thể đến từ
    // REST, STOMP hoặc catch-up; các nguồn phải gộp về một bản trong inbox.
    const merged = { ...message, account: session.account, createdTimestamp: Date.parse(message.createdAt),
      receivedAt: previous?.receivedAt ?? message.receivedAt,
      readAt: previous?.readAt ?? message.readAt };
    inbox.put(merged);
    // Với tin mình gửi: chỉ hoàn tất outbox khi UUID, hội thoại và nội dung khớp canonical.
    // Với tin của đối phương: chỉ tạo RECEIVED trong transaction đã lưu inbox thành công.
    if (message.senderId === session.account && message.clientMessageId) {
      const outbox = tx.objectStore('outbox');
      const row: PendingMessage | undefined = await request(outbox.get([session.account, message.clientMessageId]));
      if (row?.payload.conversationId === message.conversationId && row.payload.content.trim() === message.content
          && (row.payload.attachmentId ?? null) === (message.attachmentId ?? null)) {
        outbox.delete([session.account, message.clientMessageId]);
      }
    } else if (message.senderId !== session.account && !merged.receivedAt && !merged.readAt) {
      const receipts = tx.objectStore('receipts');
      const key = [session.account, message.id];
      if (!await request(receipts.get(key))) receipts.put({ account: session.account, id: message.id, type: 'RECEIVED' });
    }
  }
  /**
   * Lưu một batch canonical cùng cursor nếu có. Message, ACK chờ gửi và cursor cùng
   * commit hoặc cùng rollback, nên không báo đã nhận trong khi bản local chưa được lưu.
   */
  async save(session: LocalSession, messages: ChatMessage[], cursor?: { conversation: string; sequence: number }): Promise<void> {
    await this.fenced(session, async tx => {
      for (const message of messages) await this.storeMessage(tx, session, message);
      // Chỉ trang REST đã lưu đầy đủ mới đẩy cursor tiến lên. Event live có sequence cao hơn
      // không được đẩy cursor vượt phần tin còn thiếu giữa hai lần kết nối.
      if (cursor) {
        const store = tx.objectStore('cursors');
        const previous = await request(store.get([session.account, cursor.conversation]));
        store.put({ account: session.account, id: cursor.conversation, sequence: Math.max(previous?.sequence ?? 0, cursor.sequence) });
      }
    });
  }
  async cursor(session: LocalSession, conversation: string): Promise<number> {
    return this.fenced(session, async tx => (await request(tx.objectStore('cursors').get([session.account, conversation])))?.sequence ?? 0);
  }
  /**
   * Đọc tối đa 500 tin gần nhất vào RAM bằng index; không tải toàn bộ inbox để sort.
   * Giới hạn này không xóa lịch sử local; UI còn có thể lấy lịch sử sâu từ server.
   */
  async recent(session: LocalSession): Promise<ChatMessage[]> {
    return this.fenced(session, async tx => {
      const operation = tx.objectStore('inbox').index('recent').openCursor(
        IDBKeyRange.bound([session.account, 0], [session.account, Number.MAX_SAFE_INTEGER]), 'prev');
      return new Promise<ChatMessage[]>((resolve, reject) => {
        const rows: ChatMessage[] = [];
        operation.onerror = () => reject(operation.error);
        operation.onsuccess = () => {
          const cursor = operation.result;
          if (!cursor || rows.length === 500) { resolve(rows); return; }
          rows.push(cursor.value as StoredMessage);
          cursor.continue();
        };
      });
    });
  }
  /**
   * Chỉ xếp READ cho tin của đối phương đã có trong inbox local. Không đánh dấu tin
   * của chính account; READ được giữ trong queue để gửi tiếp nếu mạng tạm lỗi.
   */
  async markRead(session: LocalSession, id: string): Promise<boolean> {
    return this.fenced(session, async tx => {
      const message: StoredMessage | undefined = await request(tx.objectStore('inbox').get([session.account, id]));
      if (!message) return false;
      if (message.senderId === session.account || message.readAt) return true;
      tx.objectStore('receipts').put({ account: session.account, id, type: 'READ' });
      return true;
    });
  }
  async receipts(session: LocalSession): Promise<PendingReceipt[]> {
    return this.fenced(session, tx => request(tx.objectStore('receipts').index('account').getAll(session.account, 100)));
  }
  async receiptDone(session: LocalSession, receipt: PendingReceipt, message: ChatMessage): Promise<void> {
    await this.fenced(session, async tx => {
      await this.storeMessage(tx, session, message);
      const store = tx.objectStore('receipts');
      // Trong lúc HTTP đang chạy, UI có thể nâng receipt từ RECEIVED thành READ.
      // Chỉ xóa đúng loại đã gửi; không xóa mất READ mới được xếp hàng ở tab khác.
      const current = await request(store.get([session.account, receipt.id]));
      if (current?.type === receipt.type) store.delete([session.account, receipt.id]);
    });
  }
}
export const chatLocalDatabase = new ChatLocalDatabase();
