import { useEffect, useRef, type PropsWithChildren } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { useCallStore } from '../../stores/callStore';
import { realtimeSession } from '../../service/chat/RealtimeSession';
import { chatOutboxService } from '../../service/chat/ChatOutboxService';
import { ChatQuerySynchronizer } from '../../service/chat/ChatQuerySynchronizer';
import { chatKeys } from '../../service/chat/chatKeys';
import { peerRuntime } from '../../service/chat/PeerRuntime';
import { chatSyncBus } from '../../service/chat/ChatSyncBus';
import { chatFileService } from '../../service/chat/ChatFileService';
import { callManager } from '../../service/chat/CallManager';

function resetChatUi(): void {
  useChatStore.setState({
    activeChats: [],
    activeConversation: null,
    isChatBoxOpen: false,
    isDrawerOpen: false,
    unreadCount: 0,
  });
}

export function ChatRealtimeProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient();
  const accountId = useAuthStore(state => (state.isAuthenticated ? state.user?.id ?? null : null));
  const token = useAuthStore(state => state.accessToken);
  const sessionVersion = useAuthStore(state => state.sessionVersion);
  const cleanup = useRef<Promise<void>>(Promise.resolve());
  const querySynchronizer = useRef<ChatQuerySynchronizer | null>(null);

  useEffect(() => {
    const channel = typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('csv-chat-logout');
    if (channel) {
      channel.onmessage = event => {
        if (typeof event.data === 'string' && useAuthStore.getState().user?.id === event.data) {
          useAuthStore.getState().clearAuth();
        }
      };
    }
    const unsubscribe = useAuthStore.subscribe((current, previous) => {
      const previousAccount = previous.user?.id;
      if (!previousAccount || (current.isAuthenticated && current.user?.id === previousAccount)) return;
      callManager.stop();
      peerRuntime.stop();
      chatFileService.stop();
      chatOutboxService.stop();
      channel?.postMessage(previousAccount);
      cleanup.current = cleanup.current.then(() => chatOutboxService.clear(previousAccount));
      void cleanup.current.catch(() =>
        useChatRuntimeStore
          .getState()
          .setLocalError('Không thể xóa dữ liệu chat cục bộ trên thiết bị này.')
      );
    });
    return () => {
      unsubscribe();
      channel?.close();
    };
  }, []);

  useEffect(() => {
    if (!accountId) return;
    return peerRuntime.start(
      accountId,
      sessionVersion,
      preview => {
        void chatOutboxService.receivePeerChat(preview);
        const callState = useCallStore.getState();
        if (callState.conversationId === preview.conversationId && callState.phase === 'CONNECTED') {
          callState.bumpInCallUnread();
        }
        querySynchronizer.current?.refreshConversations();
      },
      () => chatOutboxService.reconnect()
    );
  }, [accountId, sessionVersion]);

  useEffect(() => {
    if (!accountId) return;
    return chatSyncBus.onNudge(event => {
      chatOutboxService.syncConversation(event.conversationId, event.latestSequence);
    });
  }, [accountId, sessionVersion]);

  useEffect(() => {
    if (!accountId) return;
    return callManager.start(accountId);
  }, [accountId, sessionVersion]);

  useEffect(() => {
    if (!accountId) return;
    return chatFileService.start(accountId, sessionVersion);
  }, [accountId, sessionVersion]);

  useEffect(() => {
    useChatRuntimeStore.getState().reset(accountId);
    resetChatUi();
    if (!accountId) return;
    let cancelled = false;
    let stopOutbox: (() => void) | undefined;
    const synchronizer = new ChatQuerySynchronizer(queryClient, accountId, sessionVersion);
    querySynchronizer.current = synchronizer;
    const isCurrent = () => !cancelled && useAuthStore.getState().sessionVersion === sessionVersion;

    void cleanup.current
      .then(() => {
        if (!isCurrent()) return;
        stopOutbox = chatOutboxService.start(accountId, {
          inbox: rows => {
            if (!isCurrent()) return;
            useChatRuntimeStore
              .getState()
              .setUnread(Object.fromEntries(rows.map(row => [row.conversationId, row.unreadCount])));
            useChatStore.setState({ unreadCount: rows.reduce((total, row) => total + row.unreadCount, 0) });
          },
          changed: () => synchronizer.refreshConversations(),
          onCapabilities: capabilities => {
            if (isCurrent()) {
              useCallStore.getState().setEnabled(capabilities.call === true);
            }
          },
        });
      })
      .catch(() => {});

    return () => {
      cancelled = true;
      stopOutbox?.();
      synchronizer.dispose();
      querySynchronizer.current = null;
      const queryKey = chatKeys.account(accountId);
      void queryClient.cancelQueries({ queryKey });
      queryClient.removeQueries({ queryKey });
      useChatRuntimeStore.getState().reset(null);
      resetChatUi();
    };
  }, [accountId, sessionVersion, queryClient]);

  useEffect(() => {
    if (!accountId || !token) return;
    return realtimeSession.start(accountId, {
      onConnected: () => {
        chatOutboxService.reconnect();
        querySynchronizer.current?.reconnect();
      },
    });
  }, [accountId, token, sessionVersion]);

  return children;
}
