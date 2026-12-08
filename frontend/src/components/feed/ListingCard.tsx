import { useState } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle2, Flag, Send, FileText, MessageSquare, ChevronDown, ChevronUp } from 'lucide-react';
import type { MarketPostSummary, CommentItem } from '../../types/listing.types';
import { listingApi } from '../../api/listingApi';
import { UserHoverCard } from '../common/UserHoverCard';

interface ListingCardProps {
  post: MarketPostSummary;
}

export default function ListingCard({ post }: ListingCardProps) {
  const [commentText, setCommentText] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [localCommentCount, setLocalCommentCount] = useState(post.commentCount ?? 0);
  const [comments, setComments] = useState<CommentItem[]>([]);
  const [showComments, setShowComments] = useState(false);
  const [isLoadingComments, setIsLoadingComments] = useState(false);

  // Gửi bình luận nhanh
  const handleSendComment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!commentText.trim()) return;
    setIsSubmitting(true);
    try {
      const newComment = await listingApi.createComment(post.id, commentText.trim());
      setComments((prev) => [newComment, ...prev]);
      setCommentText('');
      setLocalCommentCount((prev) => prev + 1);
      setShowComments(true);
    } catch (err) {
      console.error('Lỗi gửi bình luận:', err);
    } finally {
      setIsSubmitting(false);
    }
  };

  // Mở/Đóng danh sách bình luận
  const toggleComments = async () => {
    if (!showComments && comments.length === 0) {
      setIsLoadingComments(true);
      try {
        const list = await listingApi.getComments(post.id);
        setComments(list);
      } catch (err) {
        console.warn('Lỗi tải bình luận:', err);
      } finally {
        setIsLoadingComments(false);
      }
    }
    setShowComments((prev) => !prev);
  };

  const isWanted = post.isWanted || post.price === 0;

  // Tính khoảng thời gian tương đối từ thời điểm đăng bài thực tế
  const getRelativeTime = (dateStr?: string) => {
    if (!dateStr) return 'Gần đây';
    try {
      const diff = Date.now() - new Date(dateStr).getTime();
      const minutes = Math.floor(diff / 60000);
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
      {/* ẢNH BÌA / THẺ TỆP ĐÍNH KÈM TIN ĐĂNG — click vào để xem chi tiết */}
      {post.thumbnailUrl && !isWanted && (
        <Link to={`/listings/${post.id}`} className="block">
          {/\.(pdf|docx?|xlsx?|pptx?|zip|csv|txt|json)(\?|$)/i.test(post.thumbnailUrl) ? (
            <div className="flex items-center gap-3 rounded-xl mb-4 p-4 bg-slate-50 border border-slate-200/80 hover:border-orange-300 transition-colors">
              <div className="w-11 h-11 rounded-xl bg-orange-50 text-orange-600 flex items-center justify-center flex-shrink-0">
                <FileText aria-hidden="true" className="w-5 h-5" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-xs font-bold text-slate-800 truncate">Tài liệu đính kèm</p>
                <p className="text-[11px] text-slate-500">Nhấn để xem chi tiết và tải tệp an toàn</p>
              </div>
            </div>
          ) : (
            <div className="relative rounded-xl overflow-hidden mb-4 bg-slate-100 border border-slate-100">
              {post.originalPrice && post.originalPrice > post.price && (
                <div className="absolute top-3 left-3 z-10 bg-rose-500 text-white px-2.5 py-0.5 text-xs font-bold rounded-lg shadow-xs uppercase tracking-wider select-none">
                  GIẢM {Math.round(((post.originalPrice - post.price) / post.originalPrice) * 100)}%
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


      {/* HEADER TÁC GIẢ BÀI VIẾT */}
      <div className="flex items-center justify-between mb-3 border-b border-slate-100 pb-2.5">
        <UserHoverCard
          userId={post.sellerId}
          userName={post.sellerName}
          avatarUrl={post.sellerAvatarUrl}
          schoolName={post.schoolName}
        >
          <div className="flex items-center gap-2.5 group/seller hover:opacity-90 transition-opacity">
            <div className="w-8 h-8 rounded-full bg-slate-100 border border-slate-200 overflow-hidden flex-shrink-0 flex items-center justify-center font-semibold text-xs text-slate-700 shadow-2xs group-hover/seller:ring-2 group-hover/seller:ring-orange-400/40 transition-all">
              {post.sellerAvatarUrl ? (
                <img src={post.sellerAvatarUrl} alt="" className="w-full h-full object-cover" />
              ) : (
                post.sellerName.charAt(0)
              )}
            </div>
            <div>
              <div className="flex items-center gap-1.5">
                <span className="text-xs font-bold uppercase text-slate-900 group-hover/seller:text-orange-600 transition-colors">
                  {post.sellerName}
                </span>
                <CheckCircle2 className="w-3.5 h-3.5 text-blue-500" />
              </div>
              <p className="text-[11px] text-slate-400">
                {getRelativeTime(post.createdAt)}
                {post.schoolName ? ` • ${post.schoolName}` : ''}
              </p>
            </div>
          </div>
        </UserHoverCard>


        <button
          onClick={() => alert(`Báo cáo tin: ${post.title}`)}
          title="Báo cáo tin đăng"
          className="text-slate-300 hover:text-slate-600 cursor-pointer p-1 transition-colors"
        >
          <Flag className="w-3.5 h-3.5" />
        </button>
      </div>

      {/* NỘI DUNG CHÍNH (NẾU LÀ TIN TÌM MUA) */}
      {isWanted ? (
        <div className="border border-amber-200/70 bg-amber-50/50 rounded-xl p-5 my-3 text-center">
          <FileText className="w-6 h-6 mx-auto text-amber-600 mb-2" />
          <h4 className="text-sm font-bold text-slate-900 mb-1">{post.title}</h4>
          <p className="text-xs text-slate-600 italic mb-3">"{post.description}"</p>
          <div className="flex items-center justify-center gap-2 flex-wrap">
            <span className="bg-white px-2.5 py-1 text-xs font-bold text-slate-900 rounded-lg border border-slate-200 shadow-2xs">
              {post.price > 0 ? `${post.price.toLocaleString('vi-VN')}đ` : 'Thỏa thuận'}
            </span>
            <span className="bg-amber-100 text-amber-800 px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider rounded-lg">
              CẦN MUA
            </span>
            {post.courseCode && (
              <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wider rounded-lg">
                MÃ: {post.courseCode}
              </span>
            )}
            {post.categoryName && (
              <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wider rounded-lg">
                {post.categoryName}
              </span>
            )}
          </div>
        </div>
      ) : (
        <>
          {/* TIÊU ĐỀ — click vào để xem chi tiết */}
          <Link to={`/listings/${post.id}`}>
            <h3 className="text-base font-bold text-slate-900 mb-2 leading-snug hover:text-orange-600 transition-colors">
              {post.title}
            </h3>
          </Link>

          {/* GIÁ TIỀN & CÁC THUỘC TÍNH */}
          <div className="flex items-center justify-between mb-3 flex-wrap gap-2">
            <div className="flex items-baseline gap-2">
              <span className="text-base sm:text-lg font-bold text-orange-600">
                {post.price > 0 ? `${post.price.toLocaleString('vi-VN')}đ` : 'Miễn phí / Thỏa thuận'}
              </span>
              {post.originalPrice && post.originalPrice > post.price && (
                <span className="text-xs text-slate-400 line-through">
                  {post.originalPrice.toLocaleString('vi-VN')}đ
                </span>
              )}
            </div>

            {/* DANH SÁCH THẺ THUỘC TÍNH */}
            <div className="flex items-center gap-1.5 flex-wrap">
              {post.courseCode && (
                <span className="bg-orange-50 text-orange-700 border border-orange-200/50 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wider rounded-md">
                  MÃ: {post.courseCode}
                </span>
              )}

              {post.categoryName && (
                <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wider rounded-md">
                  {post.categoryName}
                </span>
              )}

              {post.condition && (
                <span className="bg-slate-100 text-slate-700 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wider rounded-md">
                  TÌNH TRẠNG: {post.condition}
                </span>
              )}
            </div>
          </div>

          {/* MÔ TẢ NỘI DUNG */}
          <p className="text-xs sm:text-sm text-slate-600 leading-relaxed mb-4">
            {post.description}
          </p>
        </>
      )}

      {/* FORM VIẾT BÌNH LUẬN NHANH */}
      <form onSubmit={handleSendComment} className="flex items-center gap-2 mb-3">
        <div className="w-6 h-6 rounded-full bg-slate-100 border border-slate-200 flex-shrink-0" />
        <div className="flex-1 relative flex items-center">
          <input
            type="text"
            value={commentText}
            onChange={(e) => setCommentText(e.target.value)}
            placeholder="Viết bình luận..."
            className="w-full bg-slate-50 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3 py-1.5 text-xs text-slate-900 placeholder:text-slate-400 outline-none transition-all"
          />
          <button
            type="submit"
            disabled={isSubmitting || !commentText.trim()}
            className="absolute right-2 text-slate-400 hover:text-orange-600 disabled:opacity-30 cursor-pointer transition-colors"
          >
            <Send className="w-3.5 h-3.5" />
          </button>
        </div>
      </form>

      {/* DANH SÁCH BÌNH LUẬN KHI MỞ RỘNG */}
      {showComments && (
        <div className="border-t border-slate-100 pt-3 mb-3 space-y-2">
          {isLoadingComments ? (
            <p className="text-xs text-slate-400 italic">Đang tải bình luận...</p>
          ) : comments.length === 0 ? (
            <p className="text-xs text-slate-400 italic">Chưa có bình luận nào. Hãy là người đầu tiên trao đổi!</p>
          ) : (
            comments.map((cm) => (
              <div key={cm.id} className="text-xs bg-slate-50 p-2.5 rounded-xl border border-slate-100">
                <div className="flex items-center justify-between font-semibold text-[11px] text-slate-800 mb-0.5">
                  <UserHoverCard
                    userId={cm.author.id}
                    userName={cm.author.fullName}
                    avatarUrl={cm.author.avatarUrl}
                  >
                    <span className="hover:text-orange-600 transition-colors cursor-pointer">
                      {cm.author.fullName}
                    </span>
                  </UserHoverCard>
                  <span className="text-[10px] font-normal text-slate-400">
                    {new Date(cm.createdAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })}
                  </span>
                </div>
                <p className="text-slate-600 text-xs">{cm.content}</p>
              </div>
            ))
          )}
        </div>
      )}

      {/* FOOTER METADATA: XEM BÌNH LUẬN & BÁO CÁO */}
      <div className="flex items-center justify-between text-[11px] text-slate-400 border-t border-slate-100 pt-2.5">
        <button
          onClick={toggleComments}
          className="flex items-center gap-1 hover:text-slate-800 transition-colors cursor-pointer font-medium"
        >
          <MessageSquare className="w-3.5 h-3.5" />
          <span>{localCommentCount > 0 ? `XEM ${localCommentCount} BÌNH LUẬN` : 'CHƯA CÓ BÌNH LUẬN'}</span>
          {showComments ? <ChevronUp className="w-3 h-3 ml-0.5" /> : <ChevronDown className="w-3 h-3 ml-0.5" />}
        </button>
        <button
          onClick={() => alert(`Báo cáo vi phạm đối với bài viết: ${post.title}`)}
          className="hover:text-slate-800 transition-colors cursor-pointer font-medium"
        >
          BÁO CÁO
        </button>
      </div>
    </article>
  );
}
