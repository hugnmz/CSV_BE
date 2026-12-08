import React from 'react';
import { useQuery } from '@tanstack/react-query';
import { X, MessageSquare, Clock, ChevronRight, Inbox } from 'lucide-react';
import { chatApi } from '../../api/chatApi';
import { useChatStore } from '../../stores/chatStore';
import type { Conversation } from '../../types/chat.types';
import { useMemo } from 'react';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { chatKeys } from '../../service/chat/chatKeys';

export const ConversationDrawer: React.FC = () => {
  const { isDrawerOpen, setDrawerOpen, openChat } = useChatStore();

  const unread = useChatRuntimeStore(state => state.unread);
  const accountId = useAuthStore(
      (state) => state.user?.id ?? ''
  );

  const realtimeMessages = useChatRuntimeStore(
      (state) => state.messages
  );

  const { data: serverConversations, isLoading } = useQuery({
    queryKey: chatKeys.conversations(accountId),
    queryFn: ({ signal }) => chatApi.getUserConversations(signal),
    enabled: Boolean(accountId && isDrawerOpen),
    staleTime: 30_000,
  });

  const conversations = useMemo(() => {
    const latest = new Map<
        string,
        (typeof realtimeMessages)[number]
    >();

    for (const message of realtimeMessages) {
      if (message.sequenceNumber === null) continue;

      const previous = latest.get(message.conversationId);

      if (
          !previous ||
          message.sequenceNumber > (previous.sequenceNumber ?? 0)
      ) {
        latest.set(message.conversationId, message);
      }
    }

    return (serverConversations ?? [])
        .map((item) => {
          const conversation = { ...item, unreadCount: unread[item.id] ?? item.unreadCount };
          const message = latest.get(conversation.id);

          if (
              !message ||
              Date.parse(message.createdAt) <
              Date.parse(conversation.lastMessageAt ?? '1970-01-01')
          ) {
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
                Date.parse(right.lastMessageAt ?? '1970-01-01') -
                Date.parse(left.lastMessageAt ?? '1970-01-01')
        );
  }, [serverConversations, realtimeMessages, unread]);

  if (!isDrawerOpen) {
    return null;
  }

  const handleSelectConversation = (conv: Conversation) => {
    openChat(conv);
  };

  return (
    <div className="fixed inset-0 z-50 overflow-hidden animate-in fade-in duration-200">
      {/* Backdrop mờ phía sau */}
      <div
        className="absolute inset-0 bg-black/60 backdrop-blur-xs transition-opacity"
        onClick={() => setDrawerOpen(false)}
      />

      <div className="fixed inset-y-0 right-0 flex max-w-full pl-10">
        <div className="w-screen max-w-md bg-slate-950/95 text-slate-100 backdrop-blur-2xl border-l border-slate-800/80 shadow-2xl flex flex-col ring-1 ring-orange-500/10">
          
          {/* Header Drawer */}
          <div className="p-4 border-b border-slate-800/80 flex items-center justify-between bg-slate-900/60">
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-xl bg-orange-500/10 text-orange-400 flex items-center justify-center border border-orange-500/20">
                <MessageSquare className="w-4 h-4" />
              </div>
              <div>
                <h2 className="text-sm font-bold tracking-tight text-white flex items-center gap-2">
                  <span>Hộp Thư Trao Đổi</span>
                  {conversations && conversations.length > 0 && (
                    <span className="px-1.5 py-0.5 rounded-full bg-orange-500 text-white text-[10px] font-bold">
                      {conversations.length}
                    </span>
                  )}
                </h2>
                <p className="text-[10px] text-slate-400">Các cuộc trò chuyện mua bán trực tiếp</p>
              </div>
            </div>

            <button
              onClick={() => setDrawerOpen(false)}
              className="p-2 rounded-xl text-slate-400 hover:text-white hover:bg-slate-800/80 transition-colors cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          {/* Danh sách các cuộc trò chuyện */}
          <div className="flex-1 overflow-y-auto p-3 space-y-2">
            {isLoading && (
              <div className="py-12 flex flex-col items-center justify-center text-slate-500 gap-2">
                <div className="w-6 h-6 border-2 border-orange-500 border-t-transparent rounded-full animate-spin" />
                <span className="text-xs">Đang tải hộp thư...</span>
              </div>
            )}

            {!isLoading && (!conversations || conversations.length === 0) && (
              <div className="py-16 px-4 text-center text-slate-500 flex flex-col items-center">
                <div className="w-12 h-12 rounded-2xl bg-slate-900 flex items-center justify-center text-slate-600 mb-3 border border-slate-800">
                  <Inbox className="w-6 h-6" />
                </div>
                <p className="text-xs font-semibold text-slate-300 mb-1">Chưa có tin nhắn nào</p>
                <p className="text-[11px] text-slate-500 max-w-xs">
                  Mở hồ sơ hoặc thẻ thông tin của một người và chọn nhắn tin để bắt đầu trò chuyện.
                </p>
              </div>
            )}

            {conversations?.map((conv) => (
              <button
                key={conv.id}
                onClick={() => handleSelectConversation(conv)}
                className="w-full text-left p-3 rounded-2xl bg-slate-900/60 hover:bg-slate-900 border border-slate-800/80 hover:border-orange-500/30 transition-all cursor-pointer group flex items-start gap-3 relative"
              >
                {/* Avatar */}
                <div className="relative flex-shrink-0">
                  <div className="w-10 h-10 rounded-full bg-gradient-to-tr from-orange-500 to-amber-500 flex items-center justify-center font-bold text-xs text-white shadow-sm">
                    {conv.partnerName.charAt(0).toUpperCase()}
                  </div>
                </div>

                {/* Chi tiết nội dung */}
                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1 mb-0.5">
                    <h4 className="text-xs font-semibold text-slate-100 group-hover:text-orange-400 transition-colors truncate">
                      {conv.partnerName}
                    </h4>
                    {conv.lastMessageAt && (
                      <span className="text-[9px] text-slate-500 flex items-center gap-0.5 flex-shrink-0">
                        <Clock className="w-2.5 h-2.5" />
                        {new Date(conv.lastMessageAt).toLocaleDateString([], {
                          month: 'numeric',
                          day: 'numeric',
                        })}
                      </span>
                    )}
                  </div>

                  {/* Tin nhắn gần nhất */}
                  <p className="text-[11px] text-slate-400 group-hover:text-slate-300 truncate font-normal">
                    {conv.lastMessage || 'Bắt đầu cuộc trò chuyện'}
                  </p>
                </div>

                <ChevronRight className="w-4 h-4 text-slate-600 group-hover:text-orange-400 transition-colors self-center flex-shrink-0" />
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
