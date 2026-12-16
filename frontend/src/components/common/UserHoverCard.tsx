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
  const [chatError, setChatError] = useState<string | null>(null);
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
      setChatError(null);
      const conversation = await chatApi.getOrCreateConversation({
        partnerId: userId,
      });
      openChat(conversation);
      setIsOpen(false);
    } catch {
      setChatError('Không thể mở tin nhắn lúc này.');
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

          {/* Action Buttons */}
          <div className="flex items-center gap-2 border-t border-slate-100 pt-2.5">
            <Link
              to={`/users/${userId}`}
              onClick={() => setIsOpen(false)}
              className="flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-slate-100 px-2.5 py-2 text-xs font-semibold text-slate-700 transition-colors hover:bg-slate-200/80"
            >
              <UserIcon className="h-3.5 w-3.5" aria-hidden="true" />
              <span>{isSelf ? 'Hồ sơ của bạn' : 'Hồ sơ'}</span>
            </Link>

            {!isSelf && (
              <button
                type="button"
                onClick={handleStartChat}
                disabled={isStartingChat}
                className="flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-orange-600 px-2.5 py-2 text-xs font-semibold text-white transition-colors hover:bg-orange-700 disabled:opacity-60"
              >
                {isStartingChat ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                ) : (
                  <MessageCircle className="h-3.5 w-3.5" aria-hidden="true" />
                )}
                <span>Nhắn tin</span>
              </button>
            )}
          </div>

          {chatError && (
            <p role="alert" className="mt-2 text-xs text-rose-600">
              {chatError}
            </p>
          )}
        </div>
      )}
    </div>
  );
};
