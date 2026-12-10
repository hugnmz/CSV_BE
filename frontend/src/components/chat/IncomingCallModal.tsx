import React, { useEffect, useState } from 'react';
import { Phone, PhoneOff, ShieldCheck, Video } from 'lucide-react';
import { useCallStore } from '../../stores/callStore';
import { callManager } from '../../service/chat/CallManager';

export const IncomingCallModal: React.FC = () => {
  const phase = useCallStore(state => state.phase);
  const partnerName = useCallStore(state => state.partnerName);
  const mediaMode = useCallStore(state => state.mediaMode);
  const [relayOnly, setRelayOnly] = useState(false);

  useEffect(() => {
    if (phase !== 'INCOMING') return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        void callManager.rejectCall();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [phase]);

  if (phase !== 'INCOMING') return null;

  const displayName = partnerName || 'Sinh viên';
  const isVideo = mediaMode === 'VIDEO';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Cuộc gọi đến từ ${displayName}`}
      className="fixed inset-0 z-[80] flex items-center justify-center bg-slate-900/25 p-4 backdrop-blur-md animate-in fade-in duration-200"
    >
      <div className="w-full max-w-sm rounded-3xl border border-slate-200/90 bg-gradient-to-b from-white via-white to-slate-50/95 p-6 text-slate-900 shadow-[0_32px_80px_-20px_rgba(15,23,42,0.22),0_0_0_1px_rgba(255,255,255,0.9)_inset] backdrop-blur-2xl">
        <div className="flex flex-col items-center text-center">
          <div className="relative mb-4">
            <span className="absolute -inset-2 rounded-full bg-orange-400/20 motion-safe:animate-ping" />
            <div className="relative flex h-20 w-20 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 via-amber-500 to-orange-400 text-2xl font-bold text-white shadow-[0_12px_30px_-6px_rgba(249,115,22,0.45)] ring-4 ring-white">
              {displayName.charAt(0).toUpperCase()}
            </div>
          </div>

          <span className="inline-flex items-center gap-1.5 rounded-full border border-orange-200/80 bg-orange-50 px-3 py-1 text-xs font-semibold text-orange-600">
            {isVideo ? <Video className="h-3.5 w-3.5" aria-hidden="true" /> : <Phone className="h-3.5 w-3.5" aria-hidden="true" />}
            {isVideo ? 'Cuộc gọi Video 1-1' : 'Cuộc gọi Thoại 1-1'}
          </span>

          <h2 className="mt-3 text-xl font-bold tracking-tight text-slate-900">{displayName}</h2>
          <p className="mt-1 text-sm text-slate-500">Đang gọi cho bạn trên Chợ Sinh Viên…</p>
        </div>

        <label className="mt-5 flex cursor-pointer items-start gap-2.5 rounded-2xl border border-slate-200/80 bg-slate-50/80 p-3 text-left transition-colors hover:border-slate-300">
          <input
            type="checkbox"
            checked={relayOnly}
            onChange={event => setRelayOnly(event.currentTarget.checked)}
            className="mt-0.5 h-4 w-4 cursor-pointer rounded border-slate-300 accent-orange-500 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500"
          />
          <span className="text-xs leading-relaxed text-slate-600">
            <span className="inline-flex items-center gap-1 font-semibold text-slate-800">
              <ShieldCheck className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
              Ẩn địa chỉ IP của tôi
            </span>
            <span className="block text-[11px] text-slate-500">
              Chuyển tiếp qua máy chủ Relay (bảo mật hơn với người lạ).
            </span>
          </span>
        </label>

        <div className="mt-6 grid grid-cols-2 gap-3">
          <button
            type="button"
            onClick={() => void callManager.rejectCall()}
            className="flex min-h-12 cursor-pointer items-center justify-center gap-2 rounded-2xl border border-rose-200 bg-rose-50 px-4 text-sm font-semibold text-rose-600 transition-all duration-200 hover:bg-rose-500 hover:text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-rose-500 active:scale-95"
          >
            <PhoneOff className="h-4 w-4" aria-hidden="true" />
            Từ chối
          </button>

          <button
            type="button"
            onClick={() => void callManager.acceptCall({ relayOnly })}
            className="flex min-h-12 cursor-pointer items-center justify-center gap-2 rounded-2xl bg-gradient-to-r from-emerald-500 to-teal-500 px-4 text-sm font-semibold text-white shadow-[0_10px_24px_-6px_rgba(16,185,129,0.45)] transition-all duration-200 hover:brightness-105 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-500 active:scale-95"
          >
            {isVideo ? <Video className="h-4 w-4" aria-hidden="true" /> : <Phone className="h-4 w-4" aria-hidden="true" />}
            Trả lời
          </button>
        </div>
      </div>
    </div>
  );
};
