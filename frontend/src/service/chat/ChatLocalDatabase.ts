import type { ChatMessage, ChatMessageSendPayload } from '../../types/chat.types';

export interface LocalSession {
  account: string;
  epoch: string;
  durable?: boolean;
}

export interface PendingMessage {
  account: string;
  id: string;
  payload: ChatMessageSendPayload;
  createdAt: string;
  attempts: number;
  nextAttemptAt: number;
  error?: string;
}

type StoredMessage = ChatMessage & { account: string; createdTimestamp: number };
const stores = ['accounts', 'outbox', 'inbox', 'cursors'] as const;

export class LocalChatError extends Error {}

const request = <T>(value: IDBRequest<T>): Promise<T> =>
  new Promise((resolve, reject) => {
    value.onsuccess = () => resolve(value.result);
    value.onerror = () => reject(value.error ?? new LocalChatError('LOCAL_STORAGE_FAILED'));
  });

const completion = (tx: IDBTransaction) =>
  new Promise<void>((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onabort = () => reject(tx.error ?? new LocalChatError('SESSION_CHANGED'));
    tx.onerror = () => {};
  });

export class ChatLocalDatabase {
  private opening?: Promise<IDBDatabase>;

  private open(): Promise<IDBDatabase> {
    if (!this.opening) {
      this.opening = new Promise<IDBDatabase>((resolve, reject) => {
        const operation = indexedDB.open('csv-chat-v2', 1);
        operation.onupgradeneeded = () => {
          const db = operation.result;
          db.createObjectStore('accounts', { keyPath: 'account' });
          for (const name of ['outbox', 'inbox', 'cursors']) {
            const store = db.createObjectStore(name, { keyPath: ['account', 'id'] });
            store.createIndex('account', 'account');
            if (name === 'inbox') {
              store.createIndex('recent', ['account', 'createdTimestamp']);
            }
          }
        };
        operation.onsuccess = () => {
          const db = operation.result;
          db.onversionchange = () => {
            db.close();
            this.opening = undefined;
          };
          resolve(db);
        };
        operation.onerror = () => reject(operation.error);
        operation.onblocked = () => reject(new LocalChatError('LOCAL_STORAGE_BLOCKED'));
      }).catch(error => {
        this.opening = undefined;
        throw error;
      });
    }
    return this.opening;
  }

  private async transaction<T>(action: (tx: IDBTransaction) => Promise<T>): Promise<T> {
    const db = await this.open();
    const tx = db.transaction([...stores], 'readwrite');
    const done = completion(tx);
    void done.catch(() => undefined);
    try {
      const result = await action(tx);
      await done;
      return result;
    } catch (error) {
      try {
        tx.abort();
      } catch {
        void 0;
      }
      await done.catch(() => undefined);
      throw error;
    }
  }

  private async fenced<T>(session: LocalSession, action: (tx: IDBTransaction) => Promise<T>): Promise<T> {
    return this.transaction(async tx => {
      const current = await request(tx.objectStore('accounts').get(session.account));
      if (current?.epoch !== session.epoch) throw new LocalChatError('SESSION_CHANGED');
      return action(tx);
    });
  }

  async session(account: string): Promise<LocalSession> {
    return this.transaction(async tx => {
      const store = tx.objectStore('accounts');
      let current = await request(store.get(account));
      if (!current) {
        current = { account, epoch: crypto.randomUUID(), durable: true };
        store.put(current);
      }
      return current as LocalSession;
    });
  }

  async clear(account: string): Promise<void> {
    await this.transaction(async tx => {
      tx.objectStore('accounts').put({ account, epoch: crypto.randomUUID(), durable: true });
      for (const name of ['outbox', 'inbox', 'cursors'] as const) {
        const store = tx.objectStore(name);
        const keys = await request(store.index('account').getAllKeys(account));
        for (const key of keys) store.delete(key);
      }
    });
  }

  async enqueue(session: LocalSession, payload: ChatMessageSendPayload, createdAt: string): Promise<PendingMessage> {
    return this.fenced(session, async tx => {
      const store = tx.objectStore('outbox');
      if ((await request(store.index('account').count(session.account))) >= 100) {
        throw new LocalChatError('TOO_MANY_PENDING');
      }
      const row: PendingMessage = {
        account: session.account,
        id: payload.clientMessageId,
        payload,
        createdAt,
        attempts: 0,
        nextAttemptAt: 0,
      };
      store.put(row);
      return row;
    });
  }

  async pending(session: LocalSession): Promise<PendingMessage[]> {
    return this.fenced(session, tx => request(tx.objectStore('outbox').index('account').getAll(session.account)));
  }

  async discard(session: LocalSession, id: string): Promise<void> {
    await this.fenced(session, async tx => {
      tx.objectStore('outbox').delete([session.account, id]);
    });
  }

  async markSent(session: LocalSession, acceptedIds: string[], senderName?: string): Promise<ChatMessage[]> {
    return this.fenced(session, async tx => {
      const outbox = tx.objectStore('outbox');
      const inbox = tx.objectStore('inbox');
      const saved: ChatMessage[] = [];

      for (const id of acceptedIds) {
        const row: PendingMessage | undefined = await request(outbox.get([session.account, id]));
        if (!row) continue;
        outbox.delete([session.account, id]);
        const localMessage: ChatMessage = {
          id: `local:${session.account}:${id}`,
          conversationId: row.payload.conversationId,
          senderId: session.account,
          senderName,
          content: row.payload.content,
          sequenceNumber: 0,
          createdAt: row.createdAt,
          clientMessageId: id,
          persistence: 'local',
          kind: row.payload.attachmentId ? 'FILE' : 'TEXT',
          attachmentId: row.payload.attachmentId,
        };
        inbox.put({
          ...localMessage,
          account: session.account,
          createdTimestamp: Date.parse(row.createdAt),
        });
        saved.push(localMessage);
      }

      return saved;
    });
  }

  async retryLater(session: LocalSession, id: string, permanent?: string): Promise<void> {
    await this.fenced(session, async tx => {
      const store = tx.objectStore('outbox');
      const row: PendingMessage | undefined = await request(store.get([session.account, id]));
      if (!row) return;
      row.attempts = Math.min(row.attempts + 1, 20);
      row.nextAttemptAt = Date.now() + Math.min(60_000, 1000 * 2 ** row.attempts) + Math.random() * 500;
      row.error = permanent;
      store.put(row);
    });
  }

  async save(
    session: LocalSession,
    messages: ChatMessage[],
    cursor?: { conversation: string; sequence: number }
  ): Promise<void> {
    await this.fenced(session, async tx => {
      const inbox = tx.objectStore('inbox');
      const outbox = tx.objectStore('outbox');

      for (const message of messages) {
        inbox.put({
          ...message,
          account: session.account,
          createdTimestamp: Date.parse(message.createdAt),
        });
        if (message.clientMessageId) {
          if (message.senderId === session.account) {
            outbox.delete([session.account, message.clientMessageId]);
          }
          if (message.persistence === 'persisted') {
            inbox.delete([session.account, `local:${message.senderId}:${message.clientMessageId}`]);
            inbox.delete([session.account, `peer:${message.senderId}:${message.clientMessageId}`]);
          }
        }
      }

      if (cursor) {
        const store = tx.objectStore('cursors');
        const previous = await request(store.get([session.account, cursor.conversation]));
        store.put({
          account: session.account,
          id: cursor.conversation,
          sequence: Math.max(previous?.sequence ?? 0, cursor.sequence),
        });
      }
    });
  }

  async cursor(session: LocalSession, conversation: string): Promise<number> {
    return this.fenced(session, async tx => {
      const entry = await request(tx.objectStore('cursors').get([session.account, conversation]));
      return entry?.sequence ?? 0;
    });
  }

  async recent(session: LocalSession): Promise<ChatMessage[]> {
    return this.fenced(session, async tx => {
      const operation = tx
        .objectStore('inbox')
        .index('recent')
        .openCursor(IDBKeyRange.bound([session.account, 0], [session.account, Number.MAX_SAFE_INTEGER]), 'prev');
      return new Promise<ChatMessage[]>((resolve, reject) => {
        const rows: ChatMessage[] = [];
        operation.onerror = () => reject(operation.error);
        operation.onsuccess = () => {
          const cursor = operation.result;
          if (!cursor || rows.length === 500) {
            resolve(rows);
            return;
          }
          rows.push(cursor.value as StoredMessage);
          cursor.continue();
        };
      });
    });
  }
}

export const chatLocalDatabase = new ChatLocalDatabase();
