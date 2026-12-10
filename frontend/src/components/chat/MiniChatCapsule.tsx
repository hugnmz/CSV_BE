import React from 'react';
import { X } from 'lucide-react';
import type { Conversation } from '../../types/chat.types';

interface MiniChatCapsuleProps {
  conversation: Conversation;
  onRestore: () => void;
  onClose: () => void;
}

export const MiniChatCapsule: React.FC<MiniChatCapsuleProps> = ({ conversation, onRestore, onClose }) => {
  return (
    <div
      onClick={onRestore}
      className="group pointer-events-auto flex max-w-[230px] shrink-0 cursor-pointer items-center gap-2.5 rounded-2xl border border-slate-200/90 bg-white/95 px-3 py-2 text-slate-900 shadow-[0_14px_36px_-10px_rgba(15,23,42,0.16)] ring-1 ring-white backdrop-blur-2xl transition-all duration-200 select-none hover:border-orange-300 hover:bg-white animate-in fade-in slide-in-from-bottom-2"
      title={`Mở cuộc trò chuyện với ${conversation.partnerName}`}
    >
      <div className="relative shrink-0">
        <div className="flex h-8 w-8 items-center justify-center rounded-full bg-gradient-to-tr from-orange-500 to-amber-400 text-xs font-bold text-white shadow-xs">
          {conversation.partnerName.charAt(0).toUpperCase()}
        </div>
      </div>

      <div className="min-w-0 flex-1 text-left">
        <p className="truncate text-xs font-semibold text-slate-900 transition-colors group-hover:text-orange-600">
          {conversation.partnerName}
        </p>
        <p className="truncate text-[10px] text-slate-500">
          {conversation.lastMessage || 'Trò chuyện cá nhân'}
        </p>
      </div>

      <button
        type="button"
        onClick={event => {
          event.stopPropagation();
          onClose();
        }}
        aria-label="Đóng cuộc trò chuyện này"
        className="shrink-0 cursor-pointer rounded-lg p-1 text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600"
      >
        <X className="h-3.5 w-3.5" aria-hidden="true" />
      </button>
    </div>
  );
};
