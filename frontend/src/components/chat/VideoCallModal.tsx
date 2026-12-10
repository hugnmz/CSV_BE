import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import {
  Maximize2,
  MessageSquare,
  Mic,
  MicOff,
  Minimize2,
  PhoneOff,
  Send,
  Shield,
  Video,
  VideoOff,
  Wifi,
  X,
} from 'lucide-react';
import { useCallStore } from '../../stores/callStore';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { callManager } from '../../service/chat/CallManager';
import { chatApi } from '../../api/chatApi';
import { chatKeys } from '../../service/chat/chatKeys';
import { mergeChatMessages } from '../../service/chat/chatProtocol';
import { useChatSocket } from '../../hooks/useChatSocket';
import { chatMessageStatus } from './chatMessageStatus';
import { ChatAttachmentMessage, ChatFileButton, ChatFileTransfers } from './ChatFiles';
import { PeerControls } from './PeerControls';

function formatTimer(seconds: number): string {
  const safe = Math.max(0, seconds);
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  if (h > 0) {
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

interface InCallChatPanelProps {
  conversationId: string;
  partnerName: string;
  onClose: () => void;
}

const InCallChatPanel: React.FC<InCallChatPanelProps> = ({ conversationId, partnerName, onClose }) => {
  const user = useAuthStore(state => state.user);
  const accountId = user?.id ?? '';
  const realtimeMessages = useChatRuntimeStore(state => state.messages);
  const { sendText } = useChatSocket();
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const endRef = useRef<HTMLDivElement>(null);

  const { data } = useInfiniteQuery({
    queryKey: chatKeys.messages(accountId, conversationId),
    queryFn: ({ pageParam, signal }) => chatApi.getConversationMessages(conversationId, pageParam, 30, signal),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: lastPage => (lastPage.hasNext && lastPage.nextCursor ? Number(lastPage.nextCursor) : undefined),
    enabled: Boolean(accountId && conversationId),
    staleTime: 30_000,
  });

  const serverMessages = useMemo(() => data?.pages.flatMap(page => page.content) ?? [], [data]);
  const displayMessages = useMemo(
    () =>
      mergeChatMessages(
        serverMessages,
        realtimeMessages.filter(msg => msg.conversationId === conversationId)
      ),
    [serverMessages, realtimeMessages, conversationId]
  );

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [displayMessages.length]);

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (sending || !draft.trim()) return;
    setSending(true);
    const current = draft;
    const res = await sendText(conversationId, current);
    setSending(false);
    if (res.ok) setDraft(value => (value === current ? '' : value));
  };

  return (
    <aside className="flex h-full w-full flex-col border-t border-slate-200/80 bg-white/95 md:w-[340px] md:border-t-0 md:border-l lg:w-[360px] xl:w-[390px]">
      <div className="flex items-center justify-between border-b border-slate-200/80 bg-gradient-to-b from-white to-slate-50/70 px-4 py-3">
        <div className="min-w-0">
          <h3 className="truncate text-sm font-bold text-slate-900">Trò chuyện 1-1</h3>
          <p className="truncate text-[11px] text-slate-500">Đang chat P2P với {partnerName}</p>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng khung chat trong cuộc gọi"
          className="flex h-9 w-9 cursor-pointer items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-900 focus-visible:outline-2 focus-visible:outline-orange-500"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <div className="border-b border-slate-100 px-4 py-1.5">
        <PeerControls conversationId={conversationId} />
      </div>

      <div className="flex-1 space-y-2.5 overflow-y-auto bg-slate-50/60 p-3.5">
        {displayMessages.map((msg, idx) => {
          const isMe = msg.senderId === accountId;
          return (
            <div key={msg.id || msg.clientMessageId || idx} className={`flex ${isMe ? 'justify-end' : 'justify-start'}`}>
              <div
                className={`max-w-[85%] rounded-2xl px-3.5 py-2 text-xs leading-relaxed shadow-xs ${
                  isMe
                    ? 'rounded-br-sm bg-gradient-to-br from-orange-500 to-amber-500 font-medium text-white shadow-orange-500/15'
                    : 'rounded-bl-sm border border-slate-200/90 bg-white text-slate-800'
                }`}
              >
                {msg.kind === 'FILE' && msg.attachmentId ? (
                  <ChatAttachmentMessage id={msg.attachmentId} filename={msg.content} />
                ) : (
                  <p className="whitespace-pre-wrap break-words">{msg.content}</p>
                )}
                <div className={`mt-1 flex items-center justify-end gap-1.5 text-[10px] ${isMe ? 'text-orange-100' : 'text-slate-400'}`}>
                  <span>{new Date(msg.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
                  {isMe && <span>{chatMessageStatus(msg)}</span>}
                </div>
              </div>
            </div>
          );
        })}
        <div ref={endRef} />
      </div>

      <ChatFileTransfers conversationId={conversationId} />

      <form onSubmit={handleSubmit} className="border-t border-slate-200/80 bg-white p-3">
        <div className="flex items-center gap-1.5 rounded-2xl border border-slate-200 bg-slate-50/90 px-2.5 py-1.5 transition-all focus-within:border-orange-400 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/15">
          <ChatFileButton conversationId={conversationId} />
          <input
            type="text"
            aria-label="Nhập tin nhắn trong cuộc gọi"
            value={draft}
            onChange={event => setDraft(event.target.value)}
            placeholder="Nhắn tin nhanh trong cuộc gọi…"
            className="min-w-0 flex-1 bg-transparent py-1 text-xs text-slate-800 placeholder:text-slate-400 focus:outline-none"
          />
          <button
            type="submit"
            disabled={!draft.trim() || sending}
            aria-label="Gửi tin nhắn"
            className="flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-xl bg-gradient-to-r from-orange-500 to-amber-500 text-white shadow-xs transition-all hover:brightness-105 active:scale-95 disabled:pointer-events-none disabled:opacity-40"
          >
            <Send className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        </div>
      </form>
    </aside>
  );
};

export const VideoCallModal: React.FC = () => {
  const phase = useCallStore(state => state.phase);
  const conversationId = useCallStore(state => state.conversationId);
  const partnerName = useCallStore(state => state.partnerName) || 'Sinh viên';
  const mediaMode = useCallStore(state => state.mediaMode);
  const transportType = useCallStore(state => state.transportType);
  const localStream = useCallStore(state => state.localStream);
  const remoteStream = useCallStore(state => state.remoteStream);
  const localAudioEnabled = useCallStore(state => state.localAudioEnabled);
  const localVideoEnabled = useCallStore(state => state.localVideoEnabled);
  const remoteAudioEnabled = useCallStore(state => state.remoteAudioEnabled);
  const remoteVideoEnabled = useCallStore(state => state.remoteVideoEnabled);
  const connectedAt = useCallStore(state => state.connectedAt);
  const isMinimized = useCallStore(state => state.isMinimized);
  const isInCallChatOpen = useCallStore(state => state.isInCallChatOpen);
  const unreadInCallCount = useCallStore(state => state.unreadInCallCount);
  const setMinimized = useCallStore(state => state.setMinimized);
  const setInCallChatOpen = useCallStore(state => state.setInCallChatOpen);

  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const [tickNow, setTickNow] = useState<number>(() => Date.now());

  const active = phase === 'OUTGOING' || phase === 'CONNECTING' || phase === 'CONNECTED';
  const elapsedSec = connectedAt && phase === 'CONNECTED' ? Math.max(0, Math.floor((tickNow - connectedAt) / 1000)) : 0;

  useEffect(() => {
    if (!connectedAt || phase !== 'CONNECTED') return;
    const timer = setInterval(() => setTickNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [connectedAt, phase]);

  useEffect(() => {
    if (remoteVideoRef.current && remoteStream) {
      remoteVideoRef.current.srcObject = remoteStream;
      void remoteVideoRef.current.play().catch(() => {});
    }
  }, [remoteStream, isMinimized, active]);

  useEffect(() => {
    if (localVideoRef.current && localStream) {
      localVideoRef.current.srcObject = localStream;
      void localVideoRef.current.play().catch(() => {});
    }
  }, [localStream, isMinimized, localVideoEnabled, active]);

  if (!active) return null;

  const isVideoCall = mediaMode === 'VIDEO';
  const showRemoteVideo = isVideoCall && remoteVideoEnabled && Boolean(remoteStream?.getVideoTracks().length);
  const statusText =
    phase === 'OUTGOING'
      ? 'Đang đổ chuông…'
      : phase === 'CONNECTING'
        ? 'Đang thiết lập kết nối…'
        : formatTimer(elapsedSec);

  const handleEnd = () => {
    if (phase === 'OUTGOING') {
      void callManager.cancelCall();
    } else {
      void callManager.hangup();
    }
  };

  if (isMinimized) {
    return (
      <div className="fixed bottom-20 right-4 z-[70] w-68 overflow-hidden rounded-3xl border border-slate-200/90 bg-white/95 shadow-[0_24px_60px_-15px_rgba(15,23,42,0.22)] ring-1 ring-white backdrop-blur-2xl sm:w-76">
        <div className="relative aspect-video w-full bg-gradient-to-br from-slate-100 via-white to-orange-50/60">
          <video
            ref={remoteVideoRef}
            autoPlay
            playsInline
            className={`h-full w-full object-cover ${showRemoteVideo ? 'opacity-100' : 'opacity-0'}`}
          />
          {!showRemoteVideo && (
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <div className="flex h-14 w-14 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 to-amber-400 text-lg font-bold text-white shadow-md">
                {partnerName.charAt(0).toUpperCase()}
              </div>
              <p className="mt-2 text-xs font-semibold text-slate-800">{partnerName}</p>
            </div>
          )}
          <div className="absolute top-2.5 left-2.5 flex items-center gap-1.5 rounded-full bg-white/90 px-2.5 py-1 text-[11px] font-semibold text-slate-800 shadow-xs backdrop-blur-md">
            <span className="h-2 w-2 rounded-full bg-emerald-500" />
            <span>{statusText}</span>
          </div>
          <button
            type="button"
            onClick={() => setMinimized(false)}
            aria-label="Phóng to cuộc gọi"
            className="absolute top-2.5 right-2.5 flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl bg-white/90 text-slate-700 shadow-xs backdrop-blur-md transition-colors hover:bg-white hover:text-orange-600"
          >
            <Maximize2 className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        <div className="flex items-center justify-between border-t border-slate-200/80 bg-white px-3.5 py-2.5">
          <span className="truncate text-xs font-semibold text-slate-800">{partnerName}</span>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => callManager.toggleAudio()}
              aria-label={localAudioEnabled ? 'Tắt micro' : 'Bật micro'}
              className={`flex h-9 w-9 cursor-pointer items-center justify-center rounded-xl transition-colors ${
                localAudioEnabled
                  ? 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                  : 'bg-rose-100 text-rose-600 hover:bg-rose-200'
              }`}
            >
              {localAudioEnabled ? <Mic className="h-4 w-4" /> : <MicOff className="h-4 w-4" />}
            </button>
            <button
              type="button"
              onClick={handleEnd}
              aria-label="Kết thúc cuộc gọi"
              className="flex h-9 w-9 cursor-pointer items-center justify-center rounded-xl bg-rose-500 text-white shadow-xs transition-all hover:bg-rose-600 active:scale-95"
            >
              <PhoneOff className="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Cuộc gọi với ${partnerName}`}
      className="fixed inset-0 z-[75] flex items-center justify-center bg-slate-900/20 p-3 backdrop-blur-md sm:p-5 lg:p-6 animate-in fade-in duration-200"
    >
      <div className="flex h-[min(90vh,780px)] w-full max-w-5xl flex-col overflow-hidden rounded-[28px] border border-slate-200/90 bg-white/95 shadow-[0_36px_90px_-20px_rgba(15,23,42,0.22),0_0_0_1px_rgba(255,255,255,0.95)_inset] backdrop-blur-2xl xl:max-w-6xl 2xl:max-w-7xl">
        <header className="flex shrink-0 items-center justify-between gap-3 border-b border-slate-200/80 bg-gradient-to-b from-white via-white to-slate-50/80 px-4 py-3 sm:px-6">
          <div className="flex min-w-0 items-center gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-tr from-orange-500 to-amber-400 text-sm font-bold text-white shadow-sm">
              {partnerName.charAt(0).toUpperCase()}
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <h2 className="truncate text-sm font-bold text-slate-900 sm:text-base">{partnerName}</h2>
                {phase === 'CONNECTED' && transportType !== 'unknown' && (
                  <span
                    className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                      transportType === 'relay'
                        ? 'border border-emerald-200 bg-emerald-50 text-emerald-700'
                        : 'border border-blue-200 bg-blue-50 text-blue-700'
                    }`}
                  >
                    {transportType === 'relay' ? (
                      <>
                        <Shield className="h-3 w-3" aria-hidden="true" />
                        Relay ẩn IP
                      </>
                    ) : (
                      <>
                        <Wifi className="h-3 w-3" aria-hidden="true" />
                        P2P Trực tiếp
                      </>
                    )}
                  </span>
                )}
              </div>
              <p className="flex items-center gap-1.5 text-xs font-medium text-slate-500">
                <span
                  className={`h-2 w-2 rounded-full ${
                    phase === 'CONNECTED' ? 'bg-emerald-500' : 'bg-amber-400 motion-safe:animate-pulse'
                  }`}
                />
                <span>{statusText}</span>
                {!remoteAudioEnabled && phase === 'CONNECTED' && (
                  <span className="ml-1 inline-flex items-center gap-1 rounded-md bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600">
                    <MicOff className="h-3 w-3" aria-hidden="true" />
                    Đối phương tắt mic
                  </span>
                )}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={() => setMinimized(true)}
            className="inline-flex h-10 cursor-pointer items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-700 shadow-2xs transition-all hover:border-slate-300 hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-orange-500"
          >
            <Minimize2 className="h-4 w-4" aria-hidden="true" />
            <span className="hidden sm:inline">Thu nhỏ PiP</span>
          </button>
        </header>

        <div className="flex min-h-0 flex-1 flex-col md:flex-row">
          <div className="relative flex min-h-0 flex-1 flex-col bg-gradient-to-br from-slate-100/90 via-white to-orange-50/40 p-3 sm:p-4">
            <div className="relative flex h-full w-full items-center justify-center overflow-hidden rounded-3xl border border-slate-200/90 bg-gradient-to-br from-slate-50 via-white to-slate-100/80 shadow-inner">
              <video
                ref={remoteVideoRef}
                autoPlay
                playsInline
                className={`h-full w-full object-cover transition-opacity duration-300 ${
                  showRemoteVideo ? 'opacity-100' : 'opacity-0'
                }`}
              />

              {!showRemoteVideo && (
                <div className="absolute inset-0 flex flex-col items-center justify-center p-6 text-center">
                  <div className="relative">
                    {phase !== 'CONNECTED' && (
                      <span className="absolute -inset-3 rounded-full bg-orange-400/20 motion-safe:animate-ping" />
                    )}
                    <div className="relative flex h-24 w-24 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 via-amber-500 to-orange-400 text-3xl font-bold text-white shadow-[0_16px_40px_-10px_rgba(249,115,22,0.45)] ring-4 ring-white sm:h-28 sm:w-28">
                      {partnerName.charAt(0).toUpperCase()}
                    </div>
                  </div>
                  <p className="mt-4 text-lg font-bold text-slate-900">{partnerName}</p>
                  <p className="mt-1 text-sm text-slate-500">
                    {phase === 'CONNECTED'
                      ? isVideoCall
                        ? 'Đối phương đang tắt camera'
                        : 'Đang trò chuyện thoại 1-1'
                      : statusText}
                  </p>
                </div>
              )}

              {isVideoCall && localStream && (
                <div className="absolute right-3 bottom-3 h-28 w-36 overflow-hidden rounded-2xl border-2 border-white bg-slate-100 shadow-[0_14px_32px_-8px_rgba(15,23,42,0.28)] sm:right-4 sm:bottom-4 sm:h-34 sm:w-48 lg:h-38 lg:w-56">
                  <video
                    ref={localVideoRef}
                    autoPlay
                    playsInline
                    muted
                    className={`h-full w-full -scale-x-100 object-cover ${localVideoEnabled ? 'opacity-100' : 'opacity-0'}`}
                  />
                  {!localVideoEnabled && (
                    <div className="absolute inset-0 flex flex-col items-center justify-center bg-white/95 text-slate-500">
                      <VideoOff className="h-5 w-5" aria-hidden="true" />
                      <span className="mt-1 text-[11px] font-medium">Camera đang tắt</span>
                    </div>
                  )}
                </div>
              )}
            </div>

            <div className="mt-3 flex shrink-0 items-center justify-center gap-2.5 sm:gap-3.5">
              <button
                type="button"
                onClick={() => callManager.toggleAudio()}
                aria-label={localAudioEnabled ? 'Tắt micro' : 'Bật micro'}
                className={`flex h-12 w-12 cursor-pointer items-center justify-center rounded-2xl border shadow-xs transition-all duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500 active:scale-95 ${
                  localAudioEnabled
                    ? 'border-slate-200 bg-white text-slate-800 hover:bg-slate-50'
                    : 'border-rose-200 bg-rose-50 text-rose-600 hover:bg-rose-100'
                }`}
              >
                {localAudioEnabled ? <Mic className="h-5 w-5" /> : <MicOff className="h-5 w-5" />}
              </button>

              {isVideoCall && (
                <button
                  type="button"
                  onClick={() => callManager.toggleVideo()}
                  aria-label={localVideoEnabled ? 'Tắt camera' : 'Bật camera'}
                  className={`flex h-12 w-12 cursor-pointer items-center justify-center rounded-2xl border shadow-xs transition-all duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500 active:scale-95 ${
                    localVideoEnabled
                      ? 'border-slate-200 bg-white text-slate-800 hover:bg-slate-50'
                      : 'border-rose-200 bg-rose-50 text-rose-600 hover:bg-rose-100'
                  }`}
                >
                  {localVideoEnabled ? <Video className="h-5 w-5" /> : <VideoOff className="h-5 w-5" />}
                </button>
              )}

              {conversationId && (
                <button
                  type="button"
                  onClick={() => setInCallChatOpen(!isInCallChatOpen)}
                  aria-label="Mở khung chat 1-1 trong cuộc gọi"
                  className={`relative flex h-12 cursor-pointer items-center gap-2 rounded-2xl border px-4 text-xs font-semibold shadow-xs transition-all duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500 active:scale-95 ${
                    isInCallChatOpen
                      ? 'border-orange-300 bg-orange-50 text-orange-700'
                      : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
                  }`}
                >
                  <MessageSquare className="h-4 w-4" aria-hidden="true" />
                  <span className="hidden sm:inline">Chat 1-1</span>
                  {unreadInCallCount > 0 && !isInCallChatOpen && (
                    <span className="absolute -top-1.5 -right-1.5 flex h-5 min-w-5 items-center justify-center rounded-full bg-orange-500 px-1 text-[10px] font-bold text-white shadow-xs">
                      {unreadInCallCount > 9 ? '9+' : unreadInCallCount}
                    </span>
                  )}
                </button>
              )}

              <button
                type="button"
                onClick={handleEnd}
                aria-label="Kết thúc cuộc gọi"
                className="flex h-12 cursor-pointer items-center gap-2 rounded-2xl bg-gradient-to-r from-rose-500 to-red-500 px-5 text-xs font-bold text-white shadow-[0_10px_24px_-6px_rgba(244,63,94,0.5)] transition-all duration-200 hover:brightness-105 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-rose-500 active:scale-95"
              >
                <PhoneOff className="h-5 w-5" aria-hidden="true" />
                <span className="hidden sm:inline">Kết thúc</span>
              </button>
            </div>
          </div>

          {isInCallChatOpen && conversationId && (
            <InCallChatPanel
              conversationId={conversationId}
              partnerName={partnerName}
              onClose={() => setInCallChatOpen(false)}
            />
          )}
        </div>
      </div>
    </div>
  );
};
