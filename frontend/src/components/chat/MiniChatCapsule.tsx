import React from 'react';
import { X } from 'lucide-react';
import type { Conversation } from '../../types/chat.types';

interface MiniChatCapsuleProps {
  conversation: Conversation;
  onRestore: () => void;
  onClose: () => void;
}

export const MiniChatCapsule: React.FC<MiniChatCapsuleProps> = ({
  conversation,
  onRestore,
  onClose,
}) => {
  return (
    <div
      onClick={onRestore}
      className="pointer-events-auto flex items-center gap-2.5 px-3 py-2 rounded-2xl bg-slate-900/95 hover:bg-slate-900 text-white backdrop-blur-xl border border-slate-700/80 shadow-[0_12px_36px_rgba(0,0,0,0.45)] hover:border-orange-500/50 transition-all duration-200 cursor-pointer group select-none animate-in fade-in slide-in-from-bottom-2 shrink-0 max-w-[220px]"
      title={`Mở cuộc trò chuyện với ${conversation.partnerName}`}
    >
      {/* Avatar người đang trò chuyện */}
      <div className="relative shrink-0">
        <div className="w-8 h-8 rounded-full bg-gradient-to-tr from-orange-500 to-amber-500 flex items-center justify-center font-bold text-xs text-white shadow-xs">
          {conversation.partnerName.charAt(0).toUpperCase()}
        </div>
      </div>

      {/* Tên người nhận và tin nhắn gần nhất */}
      <div className="text-left min-w-0 flex-1">
        <p className="text-xs font-semibold text-slate-100 group-hover:text-orange-400 transition-colors truncate">
          {conversation.partnerName}
        </p>
        <p className="text-[10px] text-slate-400 truncate">
          {conversation.lastMessage || 'Trò chuyện cá nhân'}
        </p>
      </div>

      {/* Nút đóng riêng cho từng capsule */}
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          onClose();
        }}
        className="p-1 rounded-lg text-slate-400 hover:text-rose-400 hover:bg-slate-800/80 transition-colors shrink-0"
        title="Đóng cuộc trò chuyện này"
      >
        <X className="w-3.5 h-3.5" />
      </button>
    </div>
  );
};
