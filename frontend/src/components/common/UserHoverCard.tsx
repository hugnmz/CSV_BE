import React, { useState, useRef, useEffect } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { MessageCircle, User as UserIcon, MapPin, Loader2 } from 'lucide-react';
import { chatApi } from '../../api/chatApi';
import { useChatStore } from '../../stores/chatStore';
import { useAuthStore } from '../../stores/authStore';
import { Avatar, VerifiedBadge, ReputationScore } from '../ui';

interface UserHoverCardProps {
  userId: string;
  userName: string;
  avatarUrl?: string | null;
  schoolName?: string | null;
  verifiedStudent?: boolean;
  reputationScore?: number;
  children: React.ReactNode;
  className?: string;
  align?: 'left' | 'right';
}

export const UserHoverCard: React.FC<UserHoverCardProps> = ({
  userId,
  userName,
  avatarUrl,
  schoolName,
  verifiedStudent,
  reputationScore,
  children,
  className = '',
  align = 'left',
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [isStartingChat, setIsStartingChat] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const timeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const navigate = useNavigate();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const { openChat } = useChatStore();

  const isSelf = currentUser?.id === userId;

  const handleMouseEnter = () => {
    if (timeoutRef.current) clearTimeout(timeoutRef.current);
    timeoutRef.current = setTimeout(() => {
      setIsOpen(true);
    }, 250);
  };

  const handleMouseLeave = () => {
    if (timeoutRef.current) clearTimeout(timeoutRef.current);
    timeoutRef.current = setTimeout(() => {
      setIsOpen(false);
    }, 200);
  };

  const handleTriggerClick = () => {
    setIsOpen((prev) => !prev);
  };

  // Tự động đóng popover khi click ra ngoài
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
    }
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [isOpen]);

  const handleStartChat = async (e: React.MouseEvent) => {
    e.preventDefault();
    e.stopPropagation();

    if (!isAuthenticated) {
      navigate('/login');
      return;
    }

    try {
      setIsStartingChat(true);
      const conversation = await chatApi.getOrCreateConversation({
        partnerId: userId,
      });
      openChat(conversation);
      setIsOpen(false);
    } catch (err: unknown) {
      console.error('Không thể khởi tạo cuộc trò chuyện:', err);
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể mở tin nhắn lúc này. Vui lòng thử lại!';
      alert(errorMsg);
    } finally {
      setIsStartingChat(false);
    }
  };

  return (
    <div
      ref={containerRef}
      className={`relative inline-block ${className}`}
      onMouseEnter={handleMouseEnter}
      onMouseLeave={handleMouseLeave}
    >
      {/* Trigger element (Avatar hoặc Tên) */}
      <div onClick={handleTriggerClick} className="cursor-pointer">
        {children}
      </div>

      {/* Floating Facebook-style Profile Hover Card */}
      {isOpen && (
        <div
          className={`absolute top-full z-50 mt-2 w-72 rounded-2xl bg-white border border-slate-200/90 p-4 shadow-[0_12px_36px_rgba(0,0,0,0.14)] text-slate-800 animate-in fade-in zoom-in-95 duration-150 ${
            align === 'right' ? 'right-0' : 'left-0'
          }`}
          onMouseEnter={handleMouseEnter}
          onMouseLeave={handleMouseLeave}
          onClick={(e) => e.stopPropagation()}
        >
          {/* Header Card: Avatar + Tên */}
          <div className="flex items-start gap-3 mb-3">
            <Link
              to={`/users/${userId}`}
              onClick={() => setIsOpen(false)}
              className="relative flex-shrink-0 group block"
            >
              <Avatar
                src={avatarUrl}
                name={userName}
                size="lg"
                className="ring-2 ring-slate-100 group-hover:ring-orange-400/40 transition-all shadow-xs"
              />
            </Link>

            <div className="min-w-0 flex-1">
              <Link
                to={`/users/${userId}`}
                onClick={() => setIsOpen(false)}
                className="font-bold text-sm text-slate-900 hover:text-orange-600 transition-colors flex items-center gap-1.5 truncate"
              >
                <span className="truncate">{userName}</span>
                {verifiedStudent && <VerifiedBadge />}
              </Link>

              {schoolName && (
                <p className="text-[11px] text-slate-500 flex items-center gap-1 mt-0.5 truncate">
                  <MapPin className="w-3 h-3 text-slate-400 flex-shrink-0" />
                  <span className="truncate">{schoolName}</span>
                </p>
              )}

              {typeof reputationScore === 'number' && (
                <div className="mt-1.5">
                  <ReputationScore score={reputationScore} />
                </div>
              )}
            </div>
          </div>

          {/* Action Buttons kiểu Facebook */}
          <div className="pt-2.5 border-t border-slate-100 flex items-center gap-2">
            <Link
              to={`/users/${userId}`}
              onClick={() => setIsOpen(false)}
              className="flex-1 py-1.5 px-2.5 rounded-xl bg-slate-100 hover:bg-slate-200/80 text-slate-700 font-semibold text-xs flex items-center justify-center gap-1.5 transition-colors"
            >
              <UserIcon className="w-3.5 h-3.5" />
              <span>{isSelf ? 'Hồ sơ của bạn' : 'Hồ sơ'}</span>
            </Link>

            {!isSelf && (
              <button
                type="button"
                onClick={handleStartChat}
                disabled={isStartingChat}
                className="flex-1 py-1.5 px-2.5 rounded-xl bg-gradient-to-r from-orange-500 to-amber-500 hover:from-orange-600 hover:to-amber-600 text-white font-semibold text-xs shadow-xs shadow-orange-500/20 flex items-center justify-center gap-1.5 transition-all cursor-pointer disabled:opacity-60 active:scale-95"
              >
                {isStartingChat ? (
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <MessageCircle className="w-3.5 h-3.5" />
                )}
                <span>Nhắn tin</span>
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
