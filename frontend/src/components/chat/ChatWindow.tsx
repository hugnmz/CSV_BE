import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  X,
  Send,
  Loader2,
  Sparkles,
  Minimize2,
} from 'lucide-react';
import { chatApi } from '../../api/chatApi';
import { useChatSocket } from '../../hooks/useChatSocket';
import { useAuthStore } from '../../stores/authStore';
import type { Conversation } from '../../types/chat.types';
import { useInfiniteQuery } from '@tanstack/react-query';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { chatKeys } from '../../service/chat/chatKeys';
import { chatMessageStatus } from './chatMessageStatus';
import { chatSyncService } from '../../service/chat/ChatSyncService';
import { mergeChatMessages } from '../../service/chat/chatProtocol';
import { PeerControls } from './PeerControls';
import { ChatAttachmentMessage, ChatFileButton, ChatFileTransfers } from './ChatFiles';

interface ChatWindowProps {
  conversation: Conversation;
  onMinimize: () => void;
  onClose: () => void;
}

export const ChatWindow: React.FC<ChatWindowProps> = ({
  conversation,
  onMinimize,
  onClose,
}) => {
  const { user } = useAuthStore();
  const accountId = user?.id ?? '';

  const { isConnected, sendText } = useChatSocket();

  const realtimeMessages = useChatRuntimeStore(
      (state) => state.messages
  );

  const durable = useChatRuntimeStore(state => state.durable);
  const localError = useChatRuntimeStore(state => state.localError);
  const [submitting, setSubmitting] = useState(false);
  const [inputText, setInputText] = useState('');
  const [sendError, setSendError] = useState<string | null>(null);

  const conversationId = conversation.id;
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const isInitialScrollDoneRef = useRef(false);
  const prevScrollHeightRef = useRef(0);

  // 1. TanStack Infinite Query để tải lịch sử tin nhắn riêng biệt cho từng hội thoại
  const {
    data,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isLoading,
  } = useInfiniteQuery({
    queryKey: chatKeys.messages(accountId, conversationId),
    queryFn: ({ pageParam, signal }) =>
        chatApi.getConversationMessages(
            conversationId,
            pageParam,
            30,
            signal
        ),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
        lastPage.hasNext && lastPage.nextCursor
            ? Number(lastPage.nextCursor)
            : undefined,
    enabled: Boolean(accountId && conversationId),
    staleTime: 30_000,
  });

  const serverMessages = React.useMemo(
      () => data?.pages.flatMap((page) => page.content) ?? [],
      [data]
  );

  const allDisplayMessages = React.useMemo(
      () =>
          mergeChatMessages(
              serverMessages,
              realtimeMessages.filter(
                  (message) =>
                      message.conversationId === conversationId
              )
          ),
      [serverMessages, realtimeMessages, conversationId]
  );

  // Lịch sử REST cũng phải đi qua lưu local trước khi client được phép tạo ACK nhận tin.
  // Side effect lưu/receipt nằm trong service, không nằm trong phần render từng bong bóng.
  useEffect(() => { void chatSyncService.observe(serverMessages); }, [serverMessages, durable]);

  useEffect(() => {
    if (!durable || !scrollContainerRef.current) return;
    const root = scrollContainerRef.current;
    const visible = new Set<string>();
    const acknowledge = () => {
      if (document.visibilityState !== 'visible') return;
      for (const id of visible) void chatSyncService.read(id);
    };
    // Chỉ xếp READ khi tin của đối phương hiện ít nhất 60% trong vùng cuộn và tab visible.
    // Cleanup observer khi UI đóng/thu nhỏ để cửa sổ không còn hiển thị không tiếp tục mark-read.
    const observer = new IntersectionObserver(entries => {
      for (const entry of entries) {
        const id = (entry.target as HTMLElement).dataset.receivedId;
        if (!id) continue;
        if (entry.isIntersecting && entry.intersectionRatio >= 0.6) visible.add(id); else visible.delete(id);
      }
      acknowledge();
    }, { root, threshold: [0, 0.6, 1] });
    root.querySelectorAll('[data-received-id]').forEach(element => observer.observe(element));
    document.addEventListener('visibilitychange', acknowledge);
    return () => { observer.disconnect(); document.removeEventListener('visibilitychange', acknowledge); };
  }, [allDisplayMessages, durable]);

  // Cuộn xuống đáy DUY NHẤT LẦN ĐẦU TIÊN khi mở hội thoại
  useEffect(() => {
    if (!isInitialScrollDoneRef.current && serverMessages.length > 0) {
      messagesEndRef.current?.scrollIntoView({ behavior: 'instant' });
      isInitialScrollDoneRef.current = true;
    }
  }, [serverMessages.length]);

  // 2. Tự động tải tin cũ khi cuộn lên đỉnh (Reverse Scroll Anchoring)
  const handleScroll = useCallback(() => {
    const container = scrollContainerRef.current;
    if (!container) return;
    if (container.scrollTop <= 60 && hasNextPage && !isFetchingNextPage) {
      // Lưu lại chiều cao trước khi tải thêm tin
      prevScrollHeightRef.current = container.scrollHeight;
      fetchNextPage().then(() => {
        // Neo lại vị trí màn hình: không cho bị giật về đáy
        requestAnimationFrame(() => {
          if (scrollContainerRef.current) {
            const heightDiff = scrollContainerRef.current.scrollHeight - prevScrollHeightRef.current;
            scrollContainerRef.current.scrollTop += heightDiff;
          }
        });
      });
    }
  }, [fetchNextPage, hasNextPage, isFetchingNextPage]);

  // 4. Gửi tin nhắn
  const handleSend = async (event: React.FormEvent) => {
    event.preventDefault();
    setSendError(null);

    if (submitting) return;
    setSubmitting(true);
    const draft = inputText;
    const result = await sendText(conversationId, draft);
    setSubmitting(false);

    if (result.ok) {
      setInputText(current => current === draft ? '' : current);

      requestAnimationFrame(() => {
        messagesEndRef.current?.scrollIntoView({
          behavior: 'smooth',
        });
      });

      return;
    }

    const errors: Record<
        Exclude<typeof result, { ok: true }>['code'],
        string
    > = {
      LOCAL_STORAGE_FAILED: 'Không thể lưu tin offline trên thiết bị. Nội dung được giữ lại.',
      NOT_CONNECTED: 'Chat chưa kết nối. Nội dung được giữ lại.',
      INVALID_CONTENT: 'Tin nhắn phải có nội dung và không vượt quá 8 KiB.',
      TOO_MANY_PENDING: 'Có quá nhiều tin chưa rõ kết quả. Hãy kiểm tra lại kết nối.',
      PUBLISH_FAILED: 'Chưa xác định được kết quả gửi. Không gửi lại ngay để tránh trùng tin.',
    };

    setSendError(errors[result.code]);

    // Publish lỗi có thể xảy ra sau khi đã chuyển dữ liệu xuống transport.
    // Giữ tin UNKNOWN trong store và tránh gợi ý tự động gửi lại.
    if (result.code === 'PUBLISH_FAILED') {
      setInputText(current => current === draft ? '' : current);
    }
  };

  return (
    <div className="pointer-events-auto w-[360px] sm:w-[380px] max-w-[calc(100vw-2rem)] h-[560px] max-h-[calc(100vh-2rem)] rounded-3xl bg-slate-950/90 text-slate-100 backdrop-blur-2xl border border-slate-800/80 shadow-[0_20px_50px_rgba(0,0,0,0.5)] flex flex-col overflow-hidden ring-1 ring-orange-500/20 shrink-0 animate-in fade-in zoom-in-95 duration-200">
      
      {/* ─── 1. HEADER KHUNG CHAT (GLASSMORPHIC & FUTURISTIC) ────────────────── */}
      <div className="relative border-b border-slate-800/80 p-3 bg-gradient-to-b from-slate-900/80 to-slate-950/40 shrink-0">
        <div className="flex items-center justify-between gap-3">
          {/* Avatar & Tên đối tác */}
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="relative shrink-0">
              <div className="w-8 h-8 rounded-full bg-gradient-to-tr from-orange-500 via-amber-500 to-yellow-400 flex items-center justify-center font-bold text-xs text-white shadow-md shadow-orange-500/20">
                {conversation.partnerName.charAt(0).toUpperCase()}
              </div>
              <span
                className={`absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full ring-2 ring-slate-950 ${
                  isConnected ? 'bg-emerald-400 animate-pulse' : 'bg-rose-500'
                }`}
                title={isConnected ? 'Đã kết nối Real-time' : 'Mất kết nối'}
              />
            </div>

            <div className="min-w-0">
              <div className="flex items-center gap-1.5">
                <h3 className="font-semibold text-xs tracking-tight text-slate-100 truncate">
                  {conversation.partnerName}
                </h3>
                <span className="px-1.5 py-0.5 rounded-full bg-orange-500/10 text-orange-400 text-[9px] font-medium border border-orange-500/20 shrink-0">
                  Sinh viên
                </span>
              </div>
              <p className="text-[10px] text-slate-400 flex items-center gap-1">
                {isConnected ? (
                  <span className="text-emerald-400 flex items-center gap-1">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
                    Chat đã kết nối
                  </span>
                ) : (
                  <span className="text-slate-500">Đang kết nối lại...</span>
                )}
              </p>
            </div>
          </div>

          {/* Nút thao tác (Minimize & Close) */}
          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              onClick={onMinimize}
              className="p-1.5 rounded-xl hover:bg-slate-800/70 text-slate-400 hover:text-slate-200 transition-colors cursor-pointer"
              title="Thu nhỏ thành thanh mini"
            >
              <Minimize2 className="w-3.5 h-3.5" />
            </button>
            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-xl hover:bg-rose-500/20 text-slate-400 hover:text-rose-400 transition-colors cursor-pointer"
              title="Đóng cuộc trò chuyện này"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

      </div>

      <div className="shrink-0 border-b border-slate-800/60 px-3 pb-2">
        <PeerControls conversationId={conversationId} />
      </div>

      {/* ─── 2. NỘI DUNG TIN NHẮN (INFINITE SCROLL CONTAINER) ───────────────── */}
      <div
        ref={scrollContainerRef}
        onScroll={handleScroll}
        className="flex-1 overflow-y-auto p-3.5 space-y-3 scroll-smooth overscroll-contain bg-slate-950/40"
      >
        {/* Loading khi cuộn lên xem tin cũ */}
        {isFetchingNextPage && (
          <div className="flex items-center justify-center py-1.5 text-slate-500 text-xs gap-1.5">
            <Loader2 className="w-3.5 h-3.5 animate-spin text-orange-400" />
            <span>Đang tải tin nhắn cũ...</span>
          </div>
        )}

        {/* Chạm mốc bắt đầu cuộc trò chuyện */}
        {!hasNextPage && serverMessages.length > 0 && (
          <div className="text-center py-2.5 my-1 border-b border-slate-800/60">
            <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-slate-900/60 border border-slate-800 text-[10px] text-slate-400 font-medium">
              <Sparkles className="w-3 h-3 text-orange-400" />
              <span>Bắt đầu cuộc trò chuyện</span>
            </div>
          </div>
        )}

        {/* Loading ban đầu */}
        {isLoading && (
          <div className="h-full flex items-center justify-center text-slate-500 text-xs gap-2">
            <Loader2 className="w-5 h-5 animate-spin text-orange-400" />
            <span>Đang tải tin nhắn...</span>
          </div>
        )}

        {/* Danh sách bong bóng tin nhắn */}
        {allDisplayMessages.map((msg, index) => {
          const isMe = msg.senderId === user?.id;
          const showTime =
            index === 0 ||
            Math.abs(
              new Date(msg.createdAt).getTime() -
                new Date(allDisplayMessages[index - 1].createdAt).getTime()
            ) > 1000 * 60 * 5;

          return (
            <div key={msg.id || msg.clientMessageId || index} data-received-id={!isMe && msg.persistence === 'persisted' ? msg.id : undefined} className="space-y-1">
              {showTime && (
                <div className="text-center my-1.5">
                  <span className="text-[10px] text-slate-500 font-medium px-2 py-0.5 rounded-md bg-slate-900/40">
                    {new Date(msg.createdAt).toLocaleTimeString([], {
                      hour: '2-digit',
                      minute: '2-digit',
                    })}
                  </span>
                </div>
              )}

              <div className={`flex items-end gap-1.5 ${isMe ? 'justify-end' : 'justify-start'}`}>
                {/* Bong bóng tin nhắn */}
                <div
                  className={`max-w-[80%] px-3 py-2 rounded-2xl text-xs leading-relaxed break-words shadow-xs transition-all ${
                    isMe
                      ? 'bg-gradient-to-br from-orange-500 to-amber-600 text-white rounded-br-xs font-medium shadow-orange-500/10'
                      : 'bg-slate-900 text-slate-100 border border-slate-800/80 rounded-bl-xs'
                  }`}
                >
                  {msg.kind === 'FILE' && msg.attachmentId
                    ? <ChatAttachmentMessage id={msg.attachmentId} filename={msg.content} />
                    : <p className="whitespace-pre-wrap">{msg.content}</p>}
                  {isMe && msg.sendState === 'FAILED' && msg.clientMessageId && (
                    <button type="button" className="mt-1 underline text-xs"
                      onClick={() => void chatSyncService.discard(msg.clientMessageId!)}>
                      Bỏ khỏi hàng chờ
                    </button>
                  )}

                  <div
                    className={`flex items-center justify-end gap-1 mt-0.5 text-[9px] select-none ${
                      isMe ? 'text-orange-200/90' : 'text-slate-400'
                    }`}
                  >
                    <span>
                      {new Date(msg.createdAt).toLocaleTimeString([], {
                        hour: '2-digit',
                        minute: '2-digit',
                      })}
                    </span>
                    {(isMe || msg.sendState === 'PEER_PENDING') && (
                      <span>
                        {chatMessageStatus(msg)}
                      </span>
                    )}
                  </div>
                </div>
              </div>
            </div>
          );
        })}

        <div ref={messagesEndRef} />
      </div>

      {/* ─── 3. Ô NHẬP TIN NHẮN (FUTURISTIC CAPSULE INPUT) ──────────────────── */}
      <ChatFileTransfers conversationId={conversationId} />
      <form
        onSubmit={handleSend}
        className="p-2.5 border-t border-slate-800/80 bg-slate-950/80 backdrop-blur-md shrink-0"
      >
        {localError && <p role="alert" className="mb-2 text-xs text-rose-400">{localError}</p>}
        {sendError && <p role="alert" className="mb-2 text-xs text-rose-400">{sendError}</p>}
        <div className="relative flex items-center bg-slate-900/90 border border-slate-800/80 focus-within:border-orange-500/50 focus-within:ring-2 focus-within:ring-orange-500/15 rounded-2xl px-3 py-1.5 transition-all shadow-inner">
          <ChatFileButton conversationId={conversationId} />
          <input
            type="text"
            aria-label="Nội dung tin nhắn"
            value={inputText}
            onChange={(e) => setInputText(e.target.value)}
            placeholder={isConnected ? 'Nhập tin nhắn trao đổi...' : durable ? 'Tin sẽ gửi khi có mạng...' : 'Đang khôi phục kết nối...'}
            className="w-full bg-transparent text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none pr-9 py-1"
          />

          <button
            type="submit"
            disabled={!inputText.trim() || submitting || (!isConnected && !durable)}
            className="absolute right-1.5 p-1.5 rounded-xl bg-gradient-to-r from-orange-500 to-amber-500 text-white disabled:opacity-30 disabled:pointer-events-none hover:shadow-md hover:shadow-orange-500/25 active:scale-95 transition-all cursor-pointer flex items-center justify-center shrink-0"
            title="Gửi tin nhắn"
          >
            <Send className="w-3 h-3" />
          </button>
        </div>
      </form>
    </div>
  );
};
