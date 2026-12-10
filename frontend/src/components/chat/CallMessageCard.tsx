import React from 'react';
import { Phone, PhoneIncoming, PhoneMissed, PhoneOff, Video } from 'lucide-react';
import type { ChatViewMessage } from '../../types/chat.types';
import { parseCallMetadata, type CallMediaMode } from '../../service/chat/callProtocol';

interface CallMessageCardProps {
  message: ChatViewMessage;
  isMe: boolean;
  onCallAgain: (mode: CallMediaMode) => void;
  canCall: boolean;
}

export const CallMessageCard: React.FC<CallMessageCardProps> = ({
  message,
  isMe,
  onCallAgain,
  canCall,
}) => {
  const meta = parseCallMetadata(message.metadata);
  const mode: CallMediaMode = meta?.mediaMode ?? (message.content.toLowerCase().includes('video') ? 'VIDEO' : 'AUDIO');
  const outcome = meta?.outcome ?? 'COMPLETED';
  const isMissed = outcome === 'TIMEOUT' || outcome === 'PEER_OFFLINE' || outcome === 'REJECTED' || outcome === 'BUSY';

  const Icon = isMissed
    ? PhoneMissed
    : outcome === 'CANCELLED'
      ? PhoneOff
      : mode === 'VIDEO'
        ? Video
        : isMe
          ? Phone
          : PhoneIncoming;

  return (
    <div className="flex items-center gap-3 rounded-2xl border border-slate-200/90 bg-white/95 px-3.5 py-2.5 shadow-[0_6px_20px_-8px_rgba(15,23,42,0.1)] ring-1 ring-white">
      <div
        className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${
          isMissed
            ? 'bg-rose-50 text-rose-600 ring-1 ring-rose-200/80'
            : 'bg-orange-50 text-orange-600 ring-1 ring-orange-200/80'
        }`}
      >
        <Icon className="h-4 w-4" aria-hidden="true" />
      </div>

      <div className="min-w-0 flex-1">
        <p className="truncate text-xs font-semibold text-slate-900">{message.content}</p>
        <p className="mt-0.5 text-[11px] text-slate-500">
          {new Date(message.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
        </p>
      </div>

      {canCall && (
        <button
          type="button"
          onClick={() => onCallAgain(mode)}
          className="shrink-0 cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-[11px] font-semibold text-slate-700 transition-all duration-200 hover:border-orange-300 hover:bg-orange-50 hover:text-orange-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500 active:scale-95"
        >
          Gọi lại
        </button>
      )}
    </div>
  );
};
