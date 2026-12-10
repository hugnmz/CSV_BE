import React from 'react';
import { PhoneOff, X } from 'lucide-react';
import { useCallStore } from '../../stores/callStore';
import { IncomingCallModal } from './IncomingCallModal';
import { VideoCallModal } from './VideoCallModal';

export const CallViewport: React.FC = () => {
  const toastMessage = useCallStore(state => state.toastMessage);
  const clearToast = useCallStore(state => state.clearToast);

  return (
    <>
      <IncomingCallModal />
      <VideoCallModal />
      {toastMessage && (
        <div
          role="status"
          aria-live="polite"
          className="fixed top-20 right-4 z-[85] flex max-w-sm items-center gap-3 rounded-2xl border border-slate-200/90 bg-white/95 px-4 py-3 text-xs font-medium text-slate-800 shadow-[0_18px_45px_-12px_rgba(15,23,42,0.2)] ring-1 ring-white backdrop-blur-xl animate-in fade-in slide-in-from-top-2"
        >
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-slate-100 text-slate-600">
            <PhoneOff className="h-4 w-4" aria-hidden="true" />
          </div>
          <span className="flex-1 leading-relaxed">{toastMessage}</span>
          <button
            type="button"
            onClick={clearToast}
            aria-label="Đóng thông báo cuộc gọi"
            className="flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700"
          >
            <X className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        </div>
      )}
    </>
  );
};
