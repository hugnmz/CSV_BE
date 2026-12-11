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

export default function ListingCard({ post }: ListingCardProps) {
  const navigate = useNavigate();
  const { user: currentUser, isAuthenticated } = useAuthStore();

  const [commentText, setCommentText] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [localCommentCount, setLocalCommentCount] = useState(post.commentCount ?? 0);
  // Chỉ lưu và hiển thị các bình luận do chính người dùng vừa nhập trên card này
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

  const getRelativeTime = (dateStr?: string) => {
    if (!dateStr) return 'Gần đây';
    try {
      const diff = Date.now() - new Date(dateStr).getTime();
      const minutes = Math.floor(diff / 60_000);
      if (minutes < 1) return 'Vừa xong';
      if (minutes < 60) return `${minutes} phút trước`;
      const hours = Math.floor(minutes / 60);
      if (hours < 24) return `${hours} giờ trước`;
      const days = Math.floor(hours / 24);
      if (days < 30) return `${days} ngày trước`;
      return new Date(dateStr).toLocaleDateString('vi-VN');
    } catch {
      return 'Gần đây';
    }
  };

  return (
    <article className="relative bg-white border border-slate-200/80 rounded-2xl p-4 sm:p-5 mb-5 shadow-xs hover:border-slate-300 hover:shadow-sm transition-all duration-200 font-sans">
      {/* Ảnh bìa / Tệp đính kèm */}
      {post.thumbnailUrl && !isWanted && (
        <Link to={`/listings/${post.id}`} className="block">
          {/\.(pdf|docx?|xlsx?|pptx?|zip|csv|txt|json)(\?|$)/i.test(post.thumbnailUrl) ? (
            <div className="flex items-center gap-3 rounded-xl mb-4 p-4 bg-slate-50 border border-slate-200/80 hover:border-orange-300 transition-colors">
              <div className="w-11 h-11 rounded-xl bg-orange-50 text-orange-600 flex items-center justify-center flex-shrink-0">
                <FileText aria-hidden="true" className="w-5 h-5" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-xs font-bold text-slate-800 truncate">Tài liệu đính kèm</p>
                <p className="text-[11px] text-slate-500">Nhấn để xem chi tiết</p>
              </div>
            </div>
          ) : (
            <div className="relative rounded-xl overflow-hidden mb-4 bg-slate-100 border border-slate-100">
              {post.originalPrice && post.originalPrice > post.price && (
                <div className="absolute top-3 left-3 z-10 bg-rose-500 text-white px-2.5 py-0.5 text-xs font-bold rounded-lg shadow-xs uppercase tracking-wider select-none">
                  -{Math.round(((post.originalPrice - post.price) / post.originalPrice) * 100)}%
                </div>
              )}
              <img
                src={post.thumbnailUrl}
                alt={post.title}
                loading="lazy"
                decoding="async"
                className="w-full h-72 sm:h-84 object-cover object-center hover:scale-[1.01] transition-transform duration-300"
              />
            </div>
          )}
        </Link>
      )}

      {/* Header tác giả */}
      <div className="flex items-center justify-between mb-3 border-b border-slate-100 pb-2.5">
        <UserHoverCard
          userId={post.sellerId}
          userName={post.sellerName}
          avatarUrl={post.sellerAvatarUrl}
          schoolName={post.schoolName}
        >
          <Link
            to={`/users/${post.sellerId}`}
            className="flex items-center gap-2.5 group/seller hover:opacity-90 transition-opacity"
          >
            <Avatar
              src={post.sellerAvatarUrl}
              name={post.sellerName}
              size="sm"
              className="group-hover/seller:ring-2 group-hover/seller:ring-orange-400/40 transition-all"
            />
            <div>
              <div className="flex items-center gap-1.5">
                <span className="text-xs font-bold text-slate-900 group-hover/seller:text-orange-600 transition-colors">
                  {post.sellerName}
                </span>
                <CheckCircle2 className="w-3.5 h-3.5 text-blue-500" />
              </div>
              <p className="text-[11px] text-slate-400">
                {getRelativeTime(post.createdAt)}
                {post.schoolName ? ` · ${post.schoolName}` : ''}
              </p>
            </div>
          </Link>
        </UserHoverCard>
      </div>

      {/* Nội dung chính */}
      {isWanted ? (
        <Link
          to={`/listings/${post.id}`}
          className="block border border-amber-200/70 bg-amber-50/50 hover:bg-amber-50/80 rounded-xl p-5 my-3 text-center transition-colors"
        >
          <FileText className="w-6 h-6 mx-auto text-amber-600 mb-2" />
          <h4 className="text-sm font-bold text-slate-900 mb-1">{post.title}</h4>
          <p className="text-xs text-slate-600 line-clamp-2 mb-3">{post.description}</p>
          <div className="flex items-center justify-center gap-2 flex-wrap">
            <span className="bg-amber-100 text-amber-800 px-2.5 py-0.5 text-[11px] font-bold rounded-lg">
              Cần mua
            </span>
            {post.courseCode && (
              <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium uppercase rounded-lg">
                {post.courseCode}
              </span>
            )}
            {post.categoryName && (
              <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium rounded-lg">
                {post.categoryName}
              </span>
            )}
          </div>
        </Link>
      ) : (
        <>
          <Link to={`/listings/${post.id}`}>
            <h3 className="text-base font-bold text-slate-900 mb-2 leading-snug hover:text-orange-600 transition-colors">
              {post.title}
            </h3>
          </Link>

          <div className="flex items-center justify-between mb-3 flex-wrap gap-2">
            <div className="flex items-baseline gap-2">
              <span className="text-base sm:text-lg font-bold text-orange-600">
                {post.price > 0 ? `${post.price.toLocaleString('vi-VN')}đ` : 'Thỏa thuận'}
              </span>
              {post.originalPrice && post.originalPrice > post.price && (
                <span className="text-xs text-slate-400 line-through">
                  {post.originalPrice.toLocaleString('vi-VN')}đ
                </span>
              )}
            </div>

            <div className="flex items-center gap-1.5 flex-wrap">
              {post.courseCode && (
                <span className="bg-orange-50 text-orange-700 border border-orange-200/50 px-2 py-0.5 text-[11px] font-medium uppercase rounded-md">
                  {post.courseCode}
                </span>
              )}
              {post.categoryName && (
                <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium rounded-md">
                  {post.categoryName}
                </span>
              )}
            </div>
          </div>

          <p className="text-xs sm:text-sm text-slate-600 leading-relaxed line-clamp-3 mb-4">
            {post.description}
          </p>
        </>
      )}

      {/* Ô bình luận nhanh tại chỗ */}
      <form onSubmit={handleSendComment} className="flex items-center gap-2 mb-2.5">
        <Avatar
          src={currentUser?.avatarUrl}
          name={currentUser?.fullName ?? 'U'}
          size="sm"
          className="flex-shrink-0"
        />
        <div className="flex-1 relative flex items-center">
          <input
            type="text"
            value={commentText}
            onChange={(e) => setCommentText(e.target.value)}
            maxLength={1000}
            placeholder="Viết bình luận..."
            className="w-full bg-slate-50 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/10 rounded-xl pl-3 pr-9 py-1.5 text-xs text-slate-900 placeholder:text-slate-400 outline-none transition-all"
          />
          <button
            type="submit"
            disabled={isSubmitting || !commentText.trim()}
            aria-label="Gửi bình luận"
            className="absolute right-2 text-slate-400 hover:text-orange-600 disabled:opacity-30 cursor-pointer transition-colors"
          >
            <Send className="w-3.5 h-3.5" />
          </button>
        </div>
      </form>

      {submitError && (
        <p role="alert" className="text-[11px] text-rose-600 mb-2 pl-9">
          {submitError}
        </p>
      )}

      {/* Chỉ hiển thị duy nhất bình luận do chính người dùng vừa nhập */}
      {mySubmittedComments.length > 0 && (
        <div className="space-y-1.5 mb-3 pl-9">
          {mySubmittedComments.map((cm) => (
            <div
              key={cm.id}
              className="rounded-xl bg-slate-50 border border-slate-100 px-3 py-2 text-xs"
            >
              <span className="font-semibold text-slate-900 mr-1.5">{cm.author.fullName}</span>
              <span className="text-slate-700 break-words">{cm.content}</span>
            </div>
          ))}
        </div>
      )}

      {/* Footer: chỉ hiển thị số lượng bình luận, bấm vào đi tới chi tiết */}
      <div className="flex items-center justify-between text-xs text-slate-500 border-t border-slate-100 pt-2.5">
        <Link
          to={`/listings/${post.id}#comments`}
          className="inline-flex items-center gap-1.5 hover:text-orange-600 transition-colors font-medium"
        >
          <MessageSquare className="w-3.5 h-3.5" />
          <span>
            {localCommentCount > 0 ? `${localCommentCount} bình luận` : 'Chưa có bình luận'}
          </span>
        </Link>

        <Link
          to={`/listings/${post.id}`}
          className="text-xs font-semibold text-slate-500 hover:text-orange-600 transition-colors"
        >
          Xem chi tiết
        </Link>
      </div>
    </article>
  );
}
