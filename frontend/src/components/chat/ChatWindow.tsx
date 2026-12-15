import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Loader2, Minimize2, Phone, Send, Sparkles, Video, X } from 'lucide-react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { chatApi } from '../../api/chatApi';
import { useChatSocket } from '../../hooks/useChatSocket';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { useCallStore } from '../../stores/callStore';
import type { Conversation } from '../../types/chat.types';
import { chatKeys } from '../../service/chat/chatKeys';
import { chatOutboxService } from '../../service/chat/ChatOutboxService';
import { mergeChatMessages } from '../../service/chat/chatProtocol';
import { callManager } from '../../service/chat/CallManager';
import type { CallMediaMode } from '../../service/chat/callProtocol';
import { chatMessageStatus } from './chatMessageStatus';
import { PeerControls } from './PeerControls';
import { ChatAttachmentMessage, ChatFileButton, ChatFileTransfers, ChatOptimisticMediaBubbles } from './ChatFiles';
import { chatFileService } from '../../service/chat/ChatFileService';
import { CallMessageCard } from './CallMessageCard';

interface ChatWindowProps {
  conversation: Conversation;
  onMinimize: () => void;
  onClose: () => void;
}

export const ChatWindow: React.FC<ChatWindowProps> = ({ conversation, onMinimize, onClose }) => {
  const { user } = useAuthStore();
  const accountId = user?.id ?? '';
  const { isConnected, sendText } = useChatSocket();
  const realtimeMessages = useChatRuntimeStore(state => state.messages);
  const localError = useChatRuntimeStore(state => state.localError);
  const clearConversationUnread = useChatRuntimeStore(state => state.clearConversationUnread);
  const callEnabled = useCallStore(state => state.enabled);
  const callPhase = useCallStore(state => state.phase);

  const [submitting, setSubmitting] = useState(false);
  const [inputText, setInputText] = useState('');
  const [sendError, setSendError] = useState<string | null>(null);

  const conversationId = conversation.id;
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const isInitialScrollDoneRef = useRef(false);
  const prevScrollHeightRef = useRef(0);

  useEffect(() => {
    clearConversationUnread(conversationId);
  }, [conversationId, clearConversationUnread, realtimeMessages.length]);

  const { data, fetchNextPage, hasNextPage, isFetchingNextPage, isLoading } = useInfiniteQuery({
    queryKey: chatKeys.messages(accountId, conversationId),
    queryFn: ({ pageParam, signal }) => chatApi.getConversationMessages(conversationId, pageParam, 30, signal),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: lastPage => (lastPage.hasNext && lastPage.nextCursor ? Number(lastPage.nextCursor) : undefined),
    enabled: Boolean(accountId && conversationId),
    staleTime: 30_000,
  });

  const serverMessages = useMemo(() => data?.pages.flatMap(page => page.content) ?? [], [data]);
  const allDisplayMessages = useMemo(
    () =>
      mergeChatMessages(
        serverMessages,
        realtimeMessages.filter(message => message.conversationId === conversationId)
      ),
    [serverMessages, realtimeMessages, conversationId]
  );

  useEffect(() => {
    void chatOutboxService.observe(serverMessages);
  }, [serverMessages]);

  useEffect(() => {
    if (!isInitialScrollDoneRef.current && allDisplayMessages.length > 0) {
      messagesEndRef.current?.scrollIntoView({ behavior: 'instant' });
      isInitialScrollDoneRef.current = true;
    }
  }, [allDisplayMessages.length]);

  const handleScroll = useCallback(() => {
    const container = scrollContainerRef.current;
    if (!container) return;
    if (container.scrollTop <= 60 && hasNextPage && !isFetchingNextPage) {
      prevScrollHeightRef.current = container.scrollHeight;
      void fetchNextPage().then(() => {
        requestAnimationFrame(() => {
          if (scrollContainerRef.current) {
            const heightDiff = scrollContainerRef.current.scrollHeight - prevScrollHeightRef.current;
            scrollContainerRef.current.scrollTop += heightDiff;
          }
        });
      });
    }
  }, [fetchNextPage, hasNextPage, isFetchingNextPage]);

  const handleSend = async (event: React.FormEvent) => {
    event.preventDefault();
    setSendError(null);
    if (submitting) return;
    setSubmitting(true);
    const draft = inputText;
    const result = await sendText(conversationId, draft);
    setSubmitting(false);

    if (result.ok) {
      setInputText(current => (current === draft ? '' : current));
      requestAnimationFrame(() => {
        messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
      });
      return;
    }

    const errors: Record<Exclude<typeof result, { ok: true }>['code'], string> = {
      LOCAL_STORAGE_FAILED: 'Không thể lưu tin cục bộ trên thiết bị. Nội dung được giữ lại.',
      NOT_CONNECTED: 'Phiên chat chưa sẵn sàng. Nội dung được giữ lại.',
      INVALID_CONTENT: 'Tin nhắn phải có nội dung và không vượt quá 8 KiB.',
      TOO_MANY_PENDING: 'Có quá nhiều tin đang chờ gửi. Hãy kiểm tra kết nối.',
      PUBLISH_FAILED: 'Chưa gửi được tin. Vui lòng thử lại.',
    };
    setSendError(errors[result.code]);
  };

  const canStartCall = callEnabled && isConnected && callPhase === 'IDLE';
  const handleCall = (mode: CallMediaMode) => {
    if (!canStartCall) return;
    void callManager.startCall(conversation, mode);
  };

  return (
    <div className="pointer-events-auto flex h-[min(560px,calc(100vh-5.5rem))] w-[348px] max-w-[calc(100vw-2rem)] shrink-0 flex-col overflow-hidden rounded-3xl border border-slate-200/90 bg-white/95 text-slate-900 shadow-[0_24px_64px_-16px_rgba(15,23,42,0.16),0_6px_20px_-6px_rgba(15,23,42,0.06)] ring-1 ring-white backdrop-blur-2xl animate-in fade-in zoom-in-95 duration-200 lg:w-[376px] xl:w-[396px]">
      <div className="shrink-0 border-b border-slate-200/80 bg-gradient-to-b from-white via-white to-slate-50/85 px-3.5 py-3">
        <div className="flex items-center justify-between gap-2">
          <div className="flex min-w-0 items-center gap-2.5">
            <div className="relative shrink-0">
              <div className="flex h-9 w-9 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 via-amber-500 to-orange-400 text-xs font-bold text-white shadow-sm ring-2 ring-white">
                {conversation.partnerName.charAt(0).toUpperCase()}
              </div>
              <span
                className={`absolute -right-0.5 -bottom-0.5 h-2.5 w-2.5 rounded-full ring-2 ring-white ${
                  isConnected ? 'bg-emerald-500' : 'bg-rose-400'
                }`}
                title={isConnected ? 'Đang trực tuyến' : 'Mất kết nối'}
              />
            </div>

            <div className="min-w-0">
              <div className="flex items-center gap-1.5">
                <h3 className="truncate text-xs font-bold tracking-tight text-slate-900 sm:text-[13px]">
                  {conversation.partnerName}
                </h3>
                <span className="shrink-0 rounded-full border border-orange-200/80 bg-orange-50 px-1.5 py-0.5 text-[9px] font-semibold text-orange-600">
                  Sinh viên
                </span>
              </div>
              <p className="flex items-center gap-1 text-[10px] font-medium text-slate-500">
                {isConnected ? (
                  <span className="flex items-center gap-1 text-emerald-600">
                    <span className="h-1.5 w-1.5 rounded-full bg-emerald-500" />
                    Sẵn sàng P2P
                  </span>
                ) : (
                  <span className="text-slate-400">Đang kết nối lại…</span>
                )}
              </p>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-1">
            {callEnabled && (
              <>
                <button
                  type="button"
                  disabled={!canStartCall}
                  onClick={() => handleCall('AUDIO')}
                  aria-label="Gọi thoại 1-1"
                  title={canStartCall ? 'Gọi thoại 1-1' : 'Đang bận hoặc chưa kết nối'}
                  className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl text-slate-600 transition-all hover:bg-emerald-50 hover:text-emerald-600 focus-visible:outline-2 focus-visible:outline-orange-500 disabled:pointer-events-none disabled:opacity-40"
                >
                  <Phone className="h-4 w-4" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  disabled={!canStartCall}
                  onClick={() => handleCall('VIDEO')}
                  aria-label="Gọi video 1-1"
                  title={canStartCall ? 'Gọi video 1-1' : 'Đang bận hoặc chưa kết nối'}
                  className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl text-slate-600 transition-all hover:bg-orange-50 hover:text-orange-600 focus-visible:outline-2 focus-visible:outline-orange-500 disabled:pointer-events-none disabled:opacity-40"
                >
                  <Video className="h-4 w-4" aria-hidden="true" />
                </button>
              </>
            )}
            <button
              type="button"
              onClick={onMinimize}
              aria-label="Thu nhỏ khung chat"
              title="Thu nhỏ thành thanh mini"
              className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-800 focus-visible:outline-2 focus-visible:outline-orange-500"
            >
              <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Đóng khung chat"
              title="Đóng cuộc trò chuyện này"
              className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-rose-50 hover:text-rose-600 focus-visible:outline-2 focus-visible:outline-orange-500"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
      </div>

      <div className="shrink-0 border-b border-slate-100 bg-white px-3.5 py-1.5">
        <PeerControls conversationId={conversationId} />
      </div>

      <div
        ref={scrollContainerRef}
        onScroll={handleScroll}
        className="flex-1 space-y-3 overflow-y-auto overscroll-contain bg-gradient-to-b from-slate-50/70 via-white to-slate-50/60 p-3.5 scroll-smooth"
      >
        {isFetchingNextPage && (
          <div className="flex items-center justify-center gap-1.5 py-1.5 text-xs text-slate-500">
            <Loader2 className="h-3.5 w-3.5 animate-spin text-orange-500" />
            <span>Đang tải tin nhắn cũ…</span>
          </div>
        )}

        {!hasNextPage && serverMessages.length > 0 && (
          <div className="my-1 border-b border-slate-100 py-2.5 text-center">
            <div className="inline-flex items-center gap-1.5 rounded-full border border-slate-200/80 bg-white px-2.5 py-1 text-[10px] font-medium text-slate-500 shadow-2xs">
              <Sparkles className="h-3 w-3 text-orange-500" aria-hidden="true" />
              <span>Bắt đầu cuộc trò chuyện</span>
            </div>
          </div>
        )}

        {isLoading && (
          <div className="flex h-full items-center justify-center gap-2 text-xs text-slate-500">
            <Loader2 className="h-5 w-5 animate-spin text-orange-500" />
            <span>Đang tải tin nhắn…</span>
          </div>
        )}

        {allDisplayMessages.map((msg, index) => {
          const isMe = msg.senderId === user?.id;
          const showTime =
            index === 0 ||
            Math.abs(
              new Date(msg.createdAt).getTime() - new Date(allDisplayMessages[index - 1].createdAt).getTime()
            ) >
              1000 * 60 * 5;

          return (
            <div key={msg.id || msg.clientMessageId || index} className="space-y-1.5">
              {showTime && (
                <div className="my-1.5 text-center">
                  <span className="rounded-full border border-slate-200/70 bg-white/90 px-2.5 py-0.5 text-[10px] font-medium text-slate-500 shadow-2xs">
                    {new Date(msg.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                  </span>
                </div>
              )}

              {msg.kind === 'CALL' ? (
                <div className="px-1">
                  <CallMessageCard
                    message={msg}
                    isMe={isMe}
                    onCallAgain={handleCall}
                    canCall={canStartCall}
                  />
                </div>
              ) : (
                <div className={`flex items-end gap-1.5 ${isMe ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[82%] rounded-2xl px-3.5 py-2 text-xs leading-relaxed break-words shadow-xs transition-all ${
                      isMe
                        ? 'rounded-br-sm bg-gradient-to-br from-orange-500 to-amber-500 font-medium text-white shadow-orange-500/15'
                        : 'rounded-bl-sm border border-slate-200/90 bg-white text-slate-800'
                    }`}
                  >
                    {msg.kind === 'FILE' && msg.attachmentId ? (
                      <ChatAttachmentMessage id={msg.attachmentId} filename={msg.content} />
                    ) : (
                      <p className="whitespace-pre-wrap">{msg.content}</p>
                    )}

                    {isMe && msg.sendState === 'FAILED' && msg.clientMessageId && (
                      <button
                        type="button"
                        className="mt-1 cursor-pointer text-xs underline"
                        onClick={() => void chatOutboxService.discard(msg.clientMessageId!)}
                      >
                        Bỏ khỏi hàng chờ
                      </button>
                    )}

                    <div
                      className={`mt-1 flex items-center justify-end gap-1.5 text-[10px] select-none ${
                        isMe ? 'text-orange-100' : 'text-slate-400'
                      }`}
                    >
                      <span>
                        {new Date(msg.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                      </span>
                      {isMe && <span>{chatMessageStatus(msg)}</span>}
                    </div>
                  </div>
                </div>
              )}
            </div>
          );
        })}

        <ChatOptimisticMediaBubbles conversationId={conversationId} />
        <div ref={messagesEndRef} />
      </div>

      <ChatFileTransfers conversationId={conversationId} />

      <form onSubmit={handleSend} className="shrink-0 border-t border-slate-200/80 bg-white/95 p-3 backdrop-blur-md">
        {localError && (
          <p role="alert" className="mb-2 text-xs font-medium text-rose-600">
            {localError}
          </p>
        )}
        {sendError && (
          <p role="alert" className="mb-2 text-xs font-medium text-rose-600">
            {sendError}
          </p>
        )}
        <div className="relative flex items-center rounded-2xl border border-slate-200 bg-slate-50/90 px-2.5 py-1.5 shadow-inner transition-all focus-within:border-orange-400 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/15">
          <ChatFileButton conversationId={conversationId} />
          <input
            type="text"
            aria-label="Nội dung tin nhắn"
            value={inputText}
            onChange={event => setInputText(event.target.value)}
            onPaste={event => {
              const items = Array.from(event.clipboardData?.items ?? []);
              const imageFiles = items
                .filter(item => item.kind === 'file' && item.type.startsWith('image/'))
                .map(item => item.getAsFile())
                .filter((f): f is File => f !== null);
              if (imageFiles.length > 0) {
                event.preventDefault();
                for (const img of imageFiles) {
                  void chatFileService.send(conversationId, img);
                }
              }
            }}
            placeholder={isConnected ? 'Nhập tin nhắn trao đổi…' : 'Đang offline · Tin sẽ tự gửi khi có mạng…'}
            className="w-full bg-transparent py-1 pr-9 text-xs text-slate-800 placeholder:text-slate-400 focus:outline-none"
          />
          <button
            type="submit"
            disabled={!inputText.trim() || submitting}
            aria-label="Gửi tin nhắn"
            title="Gửi tin nhắn"
            className="absolute right-1.5 flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-xl bg-gradient-to-r from-orange-500 to-amber-500 text-white shadow-xs transition-all hover:shadow-md hover:shadow-orange-500/25 active:scale-95 disabled:pointer-events-none disabled:opacity-35"
          >
            <Send className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        </div>
      </form>
    </div>
  );
};
