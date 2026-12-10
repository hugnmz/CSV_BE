import React, { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ChevronRight, Clock, Inbox, MessageSquare, X } from 'lucide-react';
import { chatApi } from '../../api/chatApi';
import { useChatStore } from '../../stores/chatStore';
import type { Conversation } from '../../types/chat.types';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { chatKeys } from '../../service/chat/chatKeys';

export const ConversationDrawer: React.FC = () => {
  const { isDrawerOpen, setDrawerOpen, openChat } = useChatStore();
  const unread = useChatRuntimeStore(state => state.unread);
  const accountId = useAuthStore(state => state.user?.id ?? '');
  const realtimeMessages = useChatRuntimeStore(state => state.messages);

  const { data: serverConversations, isLoading } = useQuery({
    queryKey: chatKeys.conversations(accountId),
    queryFn: ({ signal }) => chatApi.getUserConversations(signal),
    enabled: Boolean(accountId && isDrawerOpen),
    staleTime: 30_000,
  });

  const conversations = useMemo(() => {
    const latest = new Map<string, (typeof realtimeMessages)[number]>();
    for (const message of realtimeMessages) {
      const previous = latest.get(message.conversationId);
      if (!previous || Date.parse(message.createdAt) >= Date.parse(previous.createdAt)) {
        latest.set(message.conversationId, message);
      }
    }

    return (serverConversations ?? [])
      .map(item => {
        const conversation = { ...item, unreadCount: unread[item.id] ?? item.unreadCount };
        const message = latest.get(conversation.id);
        if (!message || Date.parse(message.createdAt) < Date.parse(conversation.lastMessageAt ?? '1970-01-01')) {
          return conversation;
        }
        return {
          ...conversation,
          lastMessage: message.content,
          lastMessageAt: message.createdAt,
        };
      })
      .sort(
        (left, right) =>
          Date.parse(right.lastMessageAt ?? '1970-01-01') - Date.parse(left.lastMessageAt ?? '1970-01-01')
      );
  }, [serverConversations, realtimeMessages, unread]);

  if (!isDrawerOpen) return null;

  const handleSelectConversation = (conv: Conversation) => {
    openChat(conv);
  };

  return (
    <div className="fixed inset-0 z-50 overflow-hidden animate-in fade-in duration-200">
      <div
        className="absolute inset-0 bg-slate-900/20 backdrop-blur-xs transition-opacity"
        onClick={() => setDrawerOpen(false)}
      />

      <div className="fixed inset-y-0 right-0 flex max-w-full pl-10">
        <div className="flex w-screen max-w-md flex-col border-l border-slate-200/90 bg-white/95 text-slate-900 shadow-[0_24px_64px_-16px_rgba(15,23,42,0.22)] ring-1 ring-white backdrop-blur-2xl">
          <div className="flex items-center justify-between border-b border-slate-200/80 bg-gradient-to-b from-white to-slate-50/85 p-4">
            <div className="flex items-center gap-2.5">
              <div className="flex h-9 w-9 items-center justify-center rounded-xl border border-orange-200/80 bg-orange-50 text-orange-600">
                <MessageSquare className="h-4 w-4" aria-hidden="true" />
              </div>
              <div>
                <h2 className="flex items-center gap-2 text-sm font-bold tracking-tight text-slate-900">
                  <span>Hộp Thư Trao Đổi</span>
                  {conversations.length > 0 && (
                    <span className="rounded-full bg-orange-500 px-2 py-0.5 text-[10px] font-bold text-white">
                      {conversations.length}
                    </span>
                  )}
                </h2>
                <p className="text-[11px] text-slate-500">Trò chuyện & gọi video trực tiếp 1-1</p>
              </div>
            </div>

            <button
              type="button"
              onClick={() => setDrawerOpen(false)}
              aria-label="Đóng hộp thư"
              className="flex h-9 w-9 cursor-pointer items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-900"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>

          <div className="flex-1 space-y-2 overflow-y-auto bg-slate-50/60 p-3">
            {isLoading && (
              <div className="flex flex-col items-center justify-center gap-2 py-12 text-slate-500">
                <div className="h-6 w-6 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
                <span className="text-xs">Đang tải hộp thư…</span>
              </div>
            )}

            {!isLoading && conversations.length === 0 && (
              <div className="flex flex-col items-center px-4 py-16 text-center text-slate-500">
                <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-slate-200 bg-white text-slate-400 shadow-2xs">
                  <Inbox className="h-6 w-6" aria-hidden="true" />
                </div>
                <p className="mb-1 text-xs font-semibold text-slate-800">Chưa có tin nhắn nào</p>
                <p className="max-w-xs text-[11px] text-slate-500">
                  Mở hồ sơ hoặc tin đăng của một sinh viên và chọn nhắn tin để bắt đầu trò chuyện.
                </p>
              </div>
            )}

            {conversations.map(conv => (
              <button
                key={conv.id}
                type="button"
                onClick={() => handleSelectConversation(conv)}
                className="group relative flex w-full cursor-pointer items-start gap-3 rounded-2xl border border-slate-200/80 bg-white p-3 text-left shadow-2xs transition-all hover:border-orange-300 hover:bg-orange-50/30"
              >
                <div className="relative shrink-0">
                  <div className="flex h-10 w-10 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 to-amber-400 text-xs font-bold text-white shadow-xs">
                    {conv.partnerName.charAt(0).toUpperCase()}
                  </div>
                  {(conv.unreadCount ?? 0) > 0 && (
                    <span className="absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-orange-500 px-1 text-[9px] font-bold text-white ring-2 ring-white">
                      {conv.unreadCount! > 9 ? '9+' : conv.unreadCount}
                    </span>
                  )}
                </div>

                <div className="min-w-0 flex-1">
                  <div className="mb-0.5 flex items-center justify-between gap-1">
                    <h4 className="truncate text-xs font-semibold text-slate-900 transition-colors group-hover:text-orange-600">
                      {conv.partnerName}
                    </h4>
                    {conv.lastMessageAt && (
                      <span className="flex shrink-0 items-center gap-0.5 text-[10px] text-slate-400">
                        <Clock className="h-2.5 w-2.5" aria-hidden="true" />
                        {new Date(conv.lastMessageAt).toLocaleDateString([], { month: 'numeric', day: 'numeric' })}
                      </span>
                    )}
                  </div>
                  <p className="truncate text-[11px] text-slate-500 group-hover:text-slate-700">
                    {conv.lastMessage || 'Bắt đầu cuộc trò chuyện'}
                  </p>
                </div>

                <ChevronRight className="h-4 w-4 shrink-0 self-center text-slate-300 transition-colors group-hover:text-orange-500" />
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
