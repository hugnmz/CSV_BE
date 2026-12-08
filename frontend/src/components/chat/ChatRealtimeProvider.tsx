import { useEffect, useRef, type PropsWithChildren } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { realtimeSession } from '../../service/chat/RealtimeSession';
import { chatSyncService } from '../../service/chat/ChatSyncService';
import { ChatQuerySynchronizer } from '../../service/chat/ChatQuerySynchronizer';
import { chatKeys } from '../../service/chat/chatKeys';
import { peerRuntime } from '../../service/chat/PeerRuntime';
import { chatFileService } from '../../service/chat/ChatFileService';

function resetChatUi(): void {
  useChatStore.setState({ activeChats: [], activeConversation: null,
    isChatBoxOpen: false, isDrawerOpen: false, unreadCount: 0 });
}

export function ChatRealtimeProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient();
  const accountId = useAuthStore(state => state.isAuthenticated ? state.user?.id ?? null : null);
  const token = useAuthStore(state => state.accessToken);
  const sessionVersion = useAuthStore(state => state.sessionVersion);
  const cleanup = useRef<Promise<void>>(Promise.resolve());
  const querySynchronizer = useRef<ChatQuerySynchronizer | null>(null);

  // Khối 1: Theo dõi logout/đổi account để xóa local đúng chính sách.
  // Refresh token và unmount đơn thuần không xóa tin offline. BroadcastChannel thông báo
  // logout cho các tab cùng origin; việc xóa được xếp tuần tự trước lần mở sync tiếp theo.
  useEffect(() => {
    const channel = typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('csv-chat-logout');
    if (channel) channel.onmessage = event => {
      if (typeof event.data === 'string' && useAuthStore.getState().user?.id === event.data) {
        useAuthStore.getState().clearAuth();
      }
    };
    const unsubscribe = useAuthStore.subscribe((current, previous) => {
      const previousAccount = previous.user?.id;
      if (!previousAccount || (current.isAuthenticated && current.user?.id === previousAccount)) return;
      peerRuntime.stop();
      chatFileService.stop();
      chatSyncService.stop();
      channel?.postMessage(previousAccount);
      cleanup.current = cleanup.current.then(() => chatSyncService.clear(previousAccount));
      void cleanup.current.catch(() => useChatRuntimeStore.getState().setLocalError(
        'Không thể xóa chat local. Hãy xóa dữ liệu trang trên thiết bị này.'));
    });
    return () => { unsubscribe(); channel?.close(); };
  }, []);

  useEffect(() => {
    if (!accountId) return;
    return peerRuntime.start(accountId, sessionVersion,
      preview => useChatRuntimeStore.getState().receivePeerPreview(preview),
      () => chatSyncService.reconnect());
  }, [accountId, sessionVersion]);

  useEffect(() => {
    if (!accountId) return;
    return chatFileService.start(accountId, sessionVersion);
  }, [accountId, sessionVersion]);

  // Khối 2: Mỗi phiên account sở hữu một lifecycle sync và cache riêng.
  // Đợi cleanup local của phiên trước hoàn tất rồi mới khôi phục IndexedDB cho phiên mới.
  useEffect(() => {
    useChatRuntimeStore.getState().reset(accountId);
    resetChatUi();
    if (!accountId) return;
    let cancelled = false;
    let stopSync: (() => void) | undefined;
    const synchronizer = new ChatQuerySynchronizer(queryClient, accountId, sessionVersion);
    querySynchronizer.current = synchronizer;
    const isCurrent = () => !cancelled && useAuthStore.getState().sessionVersion === sessionVersion;
    void cleanup.current.then(() => {
      if (!isCurrent()) return;
      stopSync = chatSyncService.start(accountId, {
        inbox: rows => {
          if (!isCurrent()) return;
          useChatRuntimeStore.getState().setUnread(Object.fromEntries(rows.map(row => [row.conversationId, row.unreadCount])));
          useChatStore.setState({ unreadCount: rows.reduce((total, row) => total + row.unreadCount, 0) });
        },
        changed: () => synchronizer.refreshConversations(),
      });
    }).catch(() => { /* Lỗi cleanup đã hiển thị; không khôi phục dữ liệu cũ nếu bước xóa khi logout thất bại. */ });
    return () => {
      cancelled = true;
      stopSync?.();
      synchronizer.dispose();
      querySynchronizer.current = null;
      const queryKey = chatKeys.account(accountId);
      void queryClient.cancelQueries({ queryKey });
      queryClient.removeQueries({ queryKey });
      useChatRuntimeStore.getState().reset(null);
      resetChatUi();
    };
  }, [accountId, sessionVersion, queryClient]);

  // Khối 3: Socket có lifecycle theo token, còn outbox theo account/sessionVersion.
  // Vì vậy refresh token chỉ tạo lại kết nối; dữ liệu chờ gửi không bị reset theo token.
  useEffect(() => {
    if (!accountId || !token) return;
    return realtimeSession.start(accountId, {
      onMessage: message => {
        void chatSyncService.observe([message]);
        querySynchronizer.current?.receive(message);
      },
      onReceipt: () => chatSyncService.reconnect(),
      onConnected: () => {
        chatSyncService.reconnect();
        querySynchronizer.current?.reconnect();
      },
    });
  }, [accountId, token, sessionVersion]);

  useEffect(() => {
    const timer = setInterval(() => useChatRuntimeStore.getState().expirePending(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);

  return children;
}
