import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { CheckCircle2, Send, FileText, MessageSquare } from 'lucide-react';
import type { MarketPostSummary, CommentItem } from '../../types/listing.types';
import { listingApi } from '../../api/listingApi';
import { useAuthStore } from '../../stores/authStore';
import { UserHoverCard } from '../common/UserHoverCard';
import { Avatar } from '../ui';

interface ListingCardProps {
  post: MarketPostSummary;
}

function formatRelativeTime(dateStr: string | undefined, nowMs: number): string {
  if (!dateStr) return 'Gần đây';
  const parsed = new Date(dateStr).getTime();
  if (Number.isNaN(parsed)) return 'Gần đây';
  const diff = Math.max(0, nowMs - parsed);
  const minutes = Math.floor(diff / 60_000);
  if (minutes < 1) return 'Vừa xong';
  if (minutes < 60) return `${minutes} phút trước`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} giờ trước`;
  const days = Math.floor(hours / 24);
  if (days < 30) return `${days} ngày trước`;
  return new Date(dateStr).toLocaleDateString('vi-VN');
}

export default function ListingCard({ post }: ListingCardProps) {
  const navigate = useNavigate();
  const { user: currentUser, isAuthenticated } = useAuthStore();

  const [nowMs] = useState(() => Date.now());
  const [commentText, setCommentText] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [localCommentCount, setLocalCommentCount] = useState(post.commentCount ?? 0);
  const [mySubmittedComments, setMySubmittedComments] = useState<CommentItem[]>([]);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const handleSendComment = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = commentText.trim();
    if (!trimmed) return;
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }

    setIsSubmitting(true);
    setSubmitError(null);
    try {
      const created = await listingApi.createComment(post.id, trimmed);
      setMySubmittedComments((prev) => [...prev, created]);
      setCommentText('');
      setLocalCommentCount((prev) => prev + 1);
    } catch {
      setSubmitError('Không thể gửi bình luận lúc này.');
    } finally {
      setIsSubmitting(false);
    }
  };

  const isWanted = post.isWanted || post.price === 0;
  const isDocAttachment = Boolean(
    post.thumbnailUrl && /\.(pdf|docx?|xlsx?|pptx?|zip|csv|txt|json)(\?|$)/i.test(post.thumbnailUrl),
  );
  const discountPct =
    post.originalPrice && post.originalPrice > post.price
      ? Math.round(((post.originalPrice - post.price) / post.originalPrice) * 100)
      : 0;

  return (
    <article className="rounded-xl border border-slate-200/80 bg-white p-4 shadow-2xs transition-colors hover:border-slate-300 sm:p-5">
      {/* 1. Header tác giả */}
      <div className="mb-3 flex items-center justify-between gap-2">
        <UserHoverCard
          userId={post.sellerId}
          userName={post.sellerName}
          avatarUrl={post.sellerAvatarUrl}
          schoolName={post.schoolName}
        >
          <Link
            to={`/users/${post.sellerId}`}
            className="group/seller flex min-w-0 items-center gap-2.5"
          >
            <Avatar
              src={post.sellerAvatarUrl}
              name={post.sellerName}
              size="sm"
              className="transition-shadow group-hover/seller:ring-2 group-hover/seller:ring-orange-500/30"
            />
            <div className="min-w-0">
              <div className="flex items-center gap-1.5">
                <span className="truncate text-sm font-semibold text-slate-900 transition-colors group-hover/seller:text-orange-600">
                  {post.sellerName}
                </span>
                <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-blue-600" aria-hidden="true" />
              </div>
              <p className="truncate text-xs text-slate-500">
                {formatRelativeTime(post.createdAt, nowMs)}
                {post.schoolName ? ` · ${post.schoolName}` : ''}
              </p>
            </div>
          </Link>
        </UserHoverCard>

        {isWanted && (
          <span className="shrink-0 rounded-md border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-700">
            Cần mua
          </span>
        )}
      </div>

      {/* 2. Tiêu đề, Giá & Nhãn phân loại */}
      <div className="mb-3 space-y-2">
        <Link to={`/listings/${post.id}`} className="block">
          <h3 className="text-base font-bold leading-snug text-slate-900 transition-colors hover:text-orange-600">
            {post.title}
          </h3>
        </Link>

        <div className="flex flex-wrap items-center justify-between gap-2">
          {!isWanted ? (
            <div className="flex items-baseline gap-2">
              <span className="text-base font-bold text-orange-600 tabular-nums sm:text-lg">
                {post.price.toLocaleString('vi-VN')}đ
              </span>
              {post.originalPrice && post.originalPrice > post.price && (
                <span className="text-xs text-slate-400 line-through tabular-nums">
                  {post.originalPrice.toLocaleString('vi-VN')}đ
                </span>
              )}
              {discountPct > 0 && (
                <span className="rounded-md bg-rose-50 px-1.5 py-0.5 text-xs font-semibold text-rose-600">
                  -{discountPct}%
                </span>
              )}
            </div>
          ) : (
            <span className="text-sm font-medium text-slate-600">Giá thỏa thuận</span>
          )}

          <div className="flex flex-wrap items-center gap-1.5">
            {post.courseCode && (
              <span className="rounded-md border border-orange-200/70 bg-orange-50 px-2 py-0.5 text-xs font-medium text-orange-700">
                {post.courseCode}
              </span>
            )}
            {post.categoryName && (
              <span className="rounded-md bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600">
                {post.categoryName}
              </span>
            )}
          </div>
        </div>

        {post.description && (
          <p className="line-clamp-2 text-sm leading-relaxed text-slate-600">{post.description}</p>
        )}
      </div>

      {/* 3. Ảnh bìa / Tệp đính kèm */}
      {post.thumbnailUrl && !isWanted && (
        <Link to={`/listings/${post.id}`} className="mb-3.5 block">
          {isDocAttachment ? (
            <div className="flex items-center gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3.5 transition-colors hover:border-orange-300">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-orange-50 text-orange-600">
                <FileText aria-hidden="true" className="h-5 w-5" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-semibold text-slate-800">Tài liệu đính kèm</p>
                <p className="text-xs text-slate-500">Nhấn để xem chi tiết</p>
              </div>
            </div>
          ) : (
            <div className="overflow-hidden rounded-xl border border-slate-100 bg-slate-100">
              <img
                src={post.thumbnailUrl}
                alt={post.title}
                loading="lazy"
                decoding="async"
                className="aspect-[16/10] w-full object-cover object-center transition-transform duration-300 hover:scale-[1.01]"
              />
            </div>
          )}
        </Link>
      )}

      {/* 4. Bình luận nhanh */}
      <form onSubmit={handleSendComment} className="mb-2.5 flex items-center gap-2">
        <Avatar
          src={currentUser?.avatarUrl}
          name={currentUser?.fullName ?? 'U'}
          size="sm"
          className="shrink-0"
        />
        <div className="relative flex flex-1 items-center">
          <input
            type="text"
            value={commentText}
            onChange={(e) => setCommentText(e.target.value)}
            maxLength={1000}
            placeholder="Viết bình luận..."
            aria-label="Viết bình luận"
            className="min-h-10 w-full rounded-lg border border-slate-200 bg-slate-50 py-2 pl-3 pr-10 text-base text-slate-900 placeholder:text-slate-400 transition-colors focus:border-orange-500 focus:bg-white focus:outline-none focus:ring-2 focus:ring-orange-500/15 sm:text-sm"
          />
          <button
            type="submit"
            disabled={isSubmitting || !commentText.trim()}
            aria-label="Gửi bình luận"
            className="absolute right-1.5 flex h-8 w-8 items-center justify-center rounded-md text-slate-400 transition-colors hover:text-orange-600 disabled:opacity-30"
          >
            <Send className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      </form>

      {submitError && (
        <p role="alert" className="mb-2 pl-10 text-xs text-rose-600">
          {submitError}
        </p>
      )}

      {mySubmittedComments.length > 0 && (
        <div className="mb-3 space-y-1.5 pl-10">
          {mySubmittedComments.map((cm) => (
            <div
              key={cm.id}
              className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 text-xs leading-relaxed"
            >
              <span className="mr-1.5 font-semibold text-slate-900">{cm.author.fullName}</span>
              <span className="break-words text-slate-700">{cm.content}</span>
            </div>
          ))}
        </div>
      )}

      {/* 5. Footer tương tác */}
      <div className="flex items-center justify-between border-t border-slate-100 pt-2.5 text-xs text-slate-500">
        <Link
          to={`/listings/${post.id}#comments`}
          className="inline-flex min-h-8 items-center gap-1.5 font-medium transition-colors hover:text-orange-600"
        >
          <MessageSquare className="h-4 w-4" aria-hidden="true" />
          <span>
            {localCommentCount > 0 ? `${localCommentCount} bình luận` : 'Bình luận'}
          </span>
        </Link>

        <Link
          to={`/listings/${post.id}`}
          className="inline-flex min-h-8 items-center font-semibold text-slate-600 transition-colors hover:text-orange-600"
        >
          Xem chi tiết
        </Link>
      </div>
    </article>
  );
}
