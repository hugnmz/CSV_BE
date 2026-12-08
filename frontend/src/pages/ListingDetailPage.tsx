import { useState } from 'react';
import { useParams, Link, useNavigate } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ArrowLeft,
  Eye,
  EyeOff,
  MapPin,
  Calendar,
  Share2,
  Flag,
  FileText,
  Film,
  Download,
  MessageCircle,
  Send,
  BookOpen,
  GraduationCap,
  Layers,
  ChevronLeft,
  ChevronRight,
  PackageCheck,
  Package,
  Loader2,
  Trash2,
} from 'lucide-react';
import { listingApi } from '../api/listingApi';
import { mediaUploadApi } from '../api/mediaUploadApi';
import { chatApi } from '../api/chatApi';
import { formatByteSize } from '../types/media.types';
import type { MediaAsset } from '../types/listing.types';
import { useAuthStore } from '../stores/authStore';
import { useChatStore } from '../stores/chatStore';
import {
  Avatar,
  VerifiedBadge,
  ReputationScore,
  Skeleton,
  EmptyState,
  Price,
  StatusBadge,
} from '../components/ui';
import { UserHoverCard } from '../components/common/UserHoverCard';

export default function ListingDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const { openChat } = useChatStore();

  const [activeImageIndex, setActiveImageIndex] = useState(0);
  const [commentContent, setCommentContent] = useState('');
  const [isStartingChat, setIsStartingChat] = useState(false);
  const [downloadingAssetId, setDownloadingAssetId] = useState<string | null>(null);
  const [ownerActionError, setOwnerActionError] = useState<string | null>(null);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);

  const handleStartChat = async () => {
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }
    if (!post) return;

    try {
      setIsStartingChat(true);
      const conversation = await chatApi.getOrCreateConversation({
        partnerId: post.seller.id,
      });
      openChat(conversation);
    } catch (err: unknown) {
      console.error('Không thể mở cuộc trò chuyện:', err);
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể mở cuộc trò chuyện lúc này. Vui lòng thử lại sau.';
      alert(errorMsg);
    } finally {
      setIsStartingChat(false);
    }
  };

  // 1. Lấy chi tiết tin đăng
  const {
    data: post,
    isLoading,
    isError,
  } = useQuery({
    queryKey: ['listing-detail', id],
    queryFn: () => listingApi.getListingDetail(id!),
    enabled: !!id,
  });

  // 2. Lấy danh sách bình luận
  const {
    data: comments = [],
    isLoading: loadingComments,
  } = useQuery({
    queryKey: ['listing-comments', id],
    queryFn: () => listingApi.getComments(id!),
    enabled: !!id,
  });

  // 3. Mutation gửi bình luận mới
  const commentMutation = useMutation({
    mutationFn: (text: string) => listingApi.createComment(id!, text),
    onSuccess: (newComment) => {
      queryClient.setQueryData<typeof comments>(['listing-comments', id], (old = []) => [
        newComment,
        ...old,
      ]);
      setCommentContent('');
    },
    onError: (err: Error) => {
      alert(err.message || 'Không thể gửi bình luận. Vui lòng đăng nhập hoặc thử lại.');
    },
  });

  // 4. Mutation Ẩn / Hiện bài đăng (giữ media 30 ngày khi ẩn)
  const visibilityMutation = useMutation({
    mutationFn: ({ hidden, version }: { hidden: boolean; version: number }) =>
      listingApi.updateVisibility(id!, hidden, version),
    onSuccess: () => {
      setOwnerActionError(null);
      void queryClient.invalidateQueries({ queryKey: ['listing-detail', id] });
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể cập nhật hiển thị bài đăng. Vui lòng tải lại trang.';
      setOwnerActionError(msg);
    },
  });

  // 5. Mutation Xóa vĩnh viễn bài đăng (chặn nếu có lịch sử giao dịch)
  const deleteMutation = useMutation({
    mutationFn: () => listingApi.deleteListing(id!),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
      navigate('/', { replace: true });
    },
    onError: (err: unknown) => {
      setShowDeleteConfirm(false);
      const data = (err as { response?: { data?: { errorCode?: number; message?: string } } })?.response?.data;
      if (data?.errorCode === 2005) {
        setOwnerActionError(
          'Bài đăng đã có lịch sử giao dịch nên không thể xóa vĩnh viễn. Bạn có thể chọn "Ẩn tin" để ngừng hiển thị.',
        );
      } else {
        setOwnerActionError(data?.message || 'Không thể xóa bài đăng lúc này. Vui lòng thử lại.');
      }
    },
  });

  const handleDownloadFile = async (media: MediaAsset) => {
    if (!post || downloadingAssetId) return;
    setDownloadingAssetId(media.id);
    try {
      const blob = await mediaUploadApi.downloadListingFile(post.id, media.id);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = media.originalName || 'attachment';
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch {
      alert('Không thể tải tệp đính kèm lúc này. Vui lòng thử lại.');
    } finally {
      setDownloadingAssetId(null);
    }
  };

  const handleSendComment = (e: React.FormEvent) => {
    e.preventDefault();
    if (!commentContent.trim()) return;
    commentMutation.mutate(commentContent.trim());
  };

  const handleShare = () => {
    if (navigator.share) {
      navigator.share({
        title: post?.title,
        url: window.location.href,
      }).catch(() => {});
    } else {
      navigator.clipboard.writeText(window.location.href);
      alert('Đã sao chép liên kết bài đăng vào bộ nhớ tạm!');
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen bg-slate-50 font-sans">
        <div className="max-w-5xl mx-auto px-4 py-8 space-y-6">
          <Skeleton className="h-6 w-32" />
          <div className="grid grid-cols-1 md:grid-cols-12 gap-6">
            <div className="md:col-span-7">
              <Skeleton className="w-full h-96 rounded-2xl" />
            </div>
            <div className="md:col-span-5 space-y-4">
              <Skeleton className="h-8 w-3/4" />
              <Skeleton className="h-6 w-1/3" />
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-32 w-full rounded-2xl" />
            </div>
          </div>
        </div>
      </div>
    );
  }

  if (isError || !post) {
    return (
      <div className="min-h-screen bg-slate-50 font-sans py-20 px-4">
        <EmptyState
          icon={<Package className="w-12 h-12" />}
          title="Không tìm thấy bài đăng"
          description="Bài đăng này có thể đã bị xóa hoặc không còn hoạt động."
          action={
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 px-4 py-2 bg-orange-500 text-white rounded-xl text-xs font-semibold hover:bg-orange-600 transition-colors shadow-xs"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              Về trang chủ
            </Link>
          }
        />
      </div>
    );
  }

  const isOwnPost = currentUser?.id === post.seller.id;
  const mediaList = post.mediaAssets && post.mediaAssets.length > 0 ? post.mediaAssets : [];
  const activeMedia = mediaList[activeImageIndex];

  const resolveMediaKind = (media: MediaAsset): 'IMAGE' | 'VIDEO' | 'FILE' => {
    if (media.mediaType) return media.mediaType;
    if (media.mimeType?.startsWith('video/')) return 'VIDEO';
    if (media.mimeType?.startsWith('image/')) return 'IMAGE';
    return 'FILE';
  };

  return (
    <div className="flex-1 max-w-5xl mx-auto w-full px-4 sm:px-6 py-6 font-sans text-slate-800">
      {/* ── BREADCRUMBS & TIỆN ÍCH TRÊN ĐẦU TRANG ──────────────────────────── */}
      <div className="flex items-center justify-between mb-5 pb-3 border-b border-slate-200/80">
        <div className="flex items-center gap-2 text-xs text-slate-500 truncate">
          <button
            onClick={() => navigate(-1)}
            className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors cursor-pointer mr-2 flex-shrink-0"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            Quay lại
          </button>
          <span>/</span>
          <Link to="/" className="hover:text-slate-900 transition-colors flex-shrink-0">Trang chủ</Link>
          <span>/</span>
          <span className="text-slate-700 font-medium truncate">{post.category?.name || 'Danh mục'}</span>
        </div>

        <div className="flex items-center gap-1.5 flex-shrink-0">
          <button
            onClick={handleShare}
            title="Chia sẻ tin"
            className="p-1.5 text-slate-500 hover:text-slate-800 hover:bg-slate-100 rounded-lg transition-colors cursor-pointer"
          >
            <Share2 className="w-4 h-4" />
          </button>
          <button
            onClick={() => alert(`Báo cáo vi phạm đối với bài viết: ${post.title}`)}
            title="Báo cáo bài đăng"
            className="p-1.5 text-slate-400 hover:text-rose-600 hover:bg-slate-100 rounded-lg transition-colors cursor-pointer"
          >
            <Flag className="w-4 h-4" />
          </button>
        </div>
      </div>

      <main>

        {/* ── NỘI DUNG CHÍNH (2 CỘT) ────────────────────────────────────── */}
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 lg:gap-8 items-start">
          
          {/* CỘT TRÁI: HÌNH ẢNH SẢN PHẨM (lg:col-span-7) */}
          <section className="lg:col-span-7 space-y-3">
            <div className="relative bg-white border border-slate-200/80 rounded-2xl overflow-hidden shadow-xs">
              {/* Badge trạng thái */}
              <div className="absolute top-3.5 left-3.5 z-10">
                <StatusBadge status={post.status} />
              </div>

              {/* Khung media chính: hỗ trợ Ảnh, Video MP4 và Tệp tài liệu tải xuống an toàn */}
              <div className="w-full h-80 sm:h-96 md:h-[420px] bg-slate-100 flex items-center justify-center overflow-hidden">
                {activeMedia ? (
                  resolveMediaKind(activeMedia) === 'VIDEO' ? (
                    <video
                      key={activeMedia.id}
                      src={activeMedia.url}
                      poster={activeMedia.thumbnailUrl ?? undefined}
                      controls
                      playsInline
                      preload="metadata"
                      className="w-full h-full bg-slate-950 object-contain"
                    />
                  ) : resolveMediaKind(activeMedia) === 'FILE' ? (
                    <div className="flex flex-col items-center justify-center text-center px-6 py-8 max-w-sm space-y-3">
                      <div className="w-16 h-16 rounded-2xl bg-white border border-slate-200 shadow-xs flex items-center justify-center text-orange-500">
                        <FileText aria-hidden="true" className="w-8 h-8" />
                      </div>
                      <div className="space-y-1">
                        <p className="text-sm font-bold text-slate-900 break-all">{activeMedia.originalName}</p>
                        <p className="text-xs text-slate-500">
                          {activeMedia.mimeType || 'Tệp đính kèm'}
                          {activeMedia.fileSize ? ` · ${formatByteSize(activeMedia.fileSize)}` : ''}
                        </p>
                      </div>
                      <button
                        type="button"
                        disabled={downloadingAssetId === activeMedia.id}
                        onClick={() => void handleDownloadFile(activeMedia)}
                        className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-orange-500 hover:bg-orange-600 text-white text-xs font-semibold shadow-xs transition-colors cursor-pointer disabled:opacity-50"
                      >
                        {downloadingAssetId === activeMedia.id ? (
                          <Loader2 aria-hidden="true" className="w-4 h-4 animate-spin" />
                        ) : (
                          <Download aria-hidden="true" className="w-4 h-4" />
                        )}
                        <span>{downloadingAssetId === activeMedia.id ? 'Đang tải tệp...' : 'Tải tệp xuống'}</span>
                      </button>
                    </div>
                  ) : (
                    <img
                      src={activeMedia.url}
                      alt={post.title}
                      className="w-full h-full object-contain sm:object-cover transition-all"
                    />
                  )
                ) : (
                  <div className="flex flex-col items-center justify-center text-slate-300 gap-2">
                    <BookOpen aria-hidden="true" className="w-12 h-12 stroke-[1.5]" />
                    <span className="text-xs text-slate-400 font-medium">Không có hình ảnh đính kèm</span>
                  </div>
                )}
              </div>

              {/* Nút lướt media nếu có nhiều hơn 1 tệp */}
              {mediaList.length > 1 && (
                <>
                  <button
                    onClick={() => setActiveImageIndex((prev) => (prev > 0 ? prev - 1 : mediaList.length - 1))}
                    className="absolute left-3 top-1/2 -translate-y-1/2 p-2 rounded-full bg-white/80 hover:bg-white text-slate-700 shadow-md transition-all cursor-pointer"
                    aria-label="Media trước"
                  >
                    <ChevronLeft aria-hidden="true" className="w-4 h-4" />
                  </button>
                  <button
                    onClick={() => setActiveImageIndex((prev) => (prev < mediaList.length - 1 ? prev + 1 : 0))}
                    className="absolute right-3 top-1/2 -translate-y-1/2 p-2 rounded-full bg-white/80 hover:bg-white text-slate-700 shadow-md transition-all cursor-pointer"
                    aria-label="Media sau"
                  >
                    <ChevronRight aria-hidden="true" className="w-4 h-4" />
                  </button>
                </>
              )}
            </div>

            {/* Dải thumbnail xem nhanh (ảnh / video / tệp) */}
            {mediaList.length > 1 && (
              <div className="flex items-center gap-2 overflow-x-auto pb-1">
                {mediaList.map((media, idx) => {
                  const kind = resolveMediaKind(media);
                  return (
                    <button
                      key={media.id}
                      onClick={() => setActiveImageIndex(idx)}
                      aria-label={`Xem tệp ${idx + 1}: ${media.originalName}`}
                      className={`relative w-16 h-16 rounded-xl overflow-hidden border-2 flex-shrink-0 transition-all cursor-pointer flex items-center justify-center bg-slate-100 ${
                        activeImageIndex === idx
                          ? 'border-orange-500 shadow-xs'
                          : 'border-transparent opacity-65 hover:opacity-100'
                      }`}
                    >
                      {kind === 'IMAGE' ? (
                        <img src={media.thumbnailUrl || media.url} alt="" loading="lazy" className="w-full h-full object-cover" />
                      ) : kind === 'VIDEO' ? (
                        <>
                          {media.thumbnailUrl ? (
                            <img src={media.thumbnailUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                          ) : null}
                          <span className="absolute inset-0 bg-slate-900/40 flex items-center justify-center text-white">
                            <Film aria-hidden="true" className="w-5 h-5" />
                          </span>
                        </>
                      ) : (
                        <FileText aria-hidden="true" className="w-6 h-6 text-slate-500" />
                      )}
                    </button>
                  );
                })}
              </div>
            )}

            {/* Khung mô tả chi tiết bài đăng */}
            <article className="bg-white border border-slate-200/80 rounded-2xl p-5 sm:p-6 shadow-xs space-y-4">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-400 pb-2 border-b border-slate-100">
                THÔNG TIN CHI TIẾT
              </h2>
              
              <div className="text-sm text-slate-700 leading-relaxed whitespace-pre-line font-normal">
                {post.description}
              </div>

              {/* Thông tin giáo trình môn học (nếu có) */}
              {post.textbookDetail && (
                <div className="mt-4 p-4 rounded-xl bg-orange-50/50 border border-orange-200/60 space-y-2">
                  <div className="flex items-center gap-1.5 text-orange-800 text-xs font-bold uppercase tracking-wider">
                    <GraduationCap className="w-4 h-4 text-orange-600" />
                    <span>HỒ SƠ GIÁO TRÌNH / TÀI LIỆU HỌC TẬP</span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs pt-1">
                    {post.textbookDetail.courseCode && (
                      <div>
                        <span className="text-slate-400">Mã môn học: </span>
                        <span className="font-semibold text-slate-800 uppercase">{post.textbookDetail.courseCode}</span>
                      </div>
                    )}
                    {post.textbookDetail.lecturerName && (
                      <div>
                        <span className="text-slate-400">Giảng viên: </span>
                        <span className="font-semibold text-slate-800">{post.textbookDetail.lecturerName}</span>
                      </div>
                    )}
                    {post.textbookDetail.edition && (
                      <div>
                        <span className="text-slate-400">Phiên bản / Năm: </span>
                        <span className="font-semibold text-slate-800">{post.textbookDetail.edition}</span>
                      </div>
                    )}
                  </div>
                </div>
              )}

              {/* Thời gian cập nhật */}
              <div className="pt-2 flex items-center justify-between text-[11px] text-slate-400 border-t border-slate-100">
                <span className="flex items-center gap-1">
                  <Calendar className="w-3.5 h-3.5" />
                  Đăng lúc: {new Date(post.createdAt).toLocaleDateString('vi-VN')}
                </span>
                <span className="flex items-center gap-1">
                  <Eye className="w-3.5 h-3.5" />
                  {post.viewCount} lượt xem
                </span>
              </div>
            </article>
          </section>

          {/* CỘT PHẢI: GIÁ, NGƯỜI BÁN, BÌNH LUẬN (lg:col-span-5) */}
          <aside className="lg:col-span-5 space-y-5">
            {/* THÔNG TIN TÓM TẮT & GIÁ */}
            <div className="bg-white border border-slate-200/80 rounded-2xl p-5 sm:p-6 shadow-xs space-y-4">
              <div>
                <div className="flex items-center gap-2 mb-2 flex-wrap">
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-slate-100 text-slate-600 text-[11px] font-medium">
                    <Layers className="w-3 h-3" />
                    {post.category?.name}
                  </span>
                  {post.location && (
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-slate-100 text-slate-600 text-[11px] font-medium">
                      <MapPin className="w-3 h-3" />
                      {post.location.name}
                    </span>
                  )}
                </div>
                <h1 className="text-lg sm:text-xl font-bold text-slate-900 leading-snug">
                  {post.title}
                </h1>
              </div>

              {/* Giá bán */}
              <div className="p-3.5 rounded-xl bg-slate-50 border border-slate-100 flex items-baseline justify-between">
                <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">Giá mong muốn</span>
                <Price value={post.price} className="text-xl sm:text-2xl font-black text-orange-600" />
              </div>

              {/* Nút hành động chính / Quản lý bài viết cho chủ tin */}
              {isOwnPost ? (
                <div className="space-y-3">
                  <div className="p-3 bg-amber-50 rounded-xl border border-amber-200/80 text-center">
                    <p className="text-xs font-semibold text-amber-800 mb-1 flex items-center justify-center gap-1">
                      <PackageCheck aria-hidden="true" className="w-4 h-4 text-amber-600" />
                      Đây là tin đăng của bạn
                    </p>
                    <p className="text-[11px] text-amber-700">
                      Tin ẩn sẽ giữ nguyên tệp trong 30 ngày trước khi tự động dọn dẹp (nếu không có giao dịch).
                    </p>
                  </div>

                  {ownerActionError && (
                    <div role="alert" className="p-2.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs flex items-start gap-2">
                      <AlertCircle aria-hidden="true" className="w-4 h-4 flex-shrink-0 mt-0.5" />
                      <span>{ownerActionError}</span>
                    </div>
                  )}

                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      disabled={visibilityMutation.isPending || post.status === 'DELETED'}
                      onClick={() =>
                        visibilityMutation.mutate({
                          hidden: post.status !== 'HIDDEN',
                          version: post.version,
                        })
                      }
                      className="py-2.5 px-3 rounded-xl border border-slate-200 bg-white hover:bg-slate-50 text-slate-700 text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors cursor-pointer disabled:opacity-50"
                    >
                      {visibilityMutation.isPending ? (
                        <Loader2 aria-hidden="true" className="w-3.5 h-3.5 animate-spin" />
                      ) : post.status === 'HIDDEN' ? (
                        <Eye aria-hidden="true" className="w-3.5 h-3.5 text-emerald-600" />
                      ) : (
                        <EyeOff aria-hidden="true" className="w-3.5 h-3.5 text-amber-600" />
                      )}
                      <span>{post.status === 'HIDDEN' ? 'Hiện lại tin' : 'Ẩn tin'}</span>
                    </button>

                    <button
                      type="button"
                      disabled={deleteMutation.isPending}
                      onClick={() => {
                        setOwnerActionError(null);
                        setShowDeleteConfirm(true);
                      }}
                      className="py-2.5 px-3 rounded-xl border border-rose-200 bg-rose-50 hover:bg-rose-100 text-rose-700 text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors cursor-pointer disabled:opacity-50"
                    >
                      <Trash2 aria-hidden="true" className="w-3.5 h-3.5" />
                      <span>Xóa vĩnh viễn</span>
                    </button>
                  </div>

                  {showDeleteConfirm && (
                    <div className="p-3.5 rounded-xl bg-rose-50/90 border border-rose-200 space-y-2.5">
                      <p className="text-xs font-bold text-rose-800">Xác nhận xóa vĩnh viễn bài đăng?</p>
                      <p className="text-[11px] text-rose-700 leading-relaxed">
                        Hành động này không thể khôi phục và sẽ dọn toàn bộ media đính kèm. Các cuộc trò chuyện đã có vẫn được giữ nguyên.
                      </p>
                      <div className="flex items-center justify-end gap-2">
                        <button
                          type="button"
                          disabled={deleteMutation.isPending}
                          onClick={() => setShowDeleteConfirm(false)}
                          className="px-3 py-1.5 rounded-lg bg-white border border-slate-200 text-slate-600 text-[11px] font-semibold cursor-pointer"
                        >
                          Hủy
                        </button>
                        <button
                          type="button"
                          disabled={deleteMutation.isPending}
                          onClick={() => deleteMutation.mutate()}
                          className="px-3 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-[11px] font-semibold flex items-center gap-1 cursor-pointer disabled:opacity-50"
                        >
                          {deleteMutation.isPending && <Loader2 aria-hidden="true" className="w-3 h-3 animate-spin" />}
                          <span>Xác nhận xóa</span>
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              ) : (
                <button
                  type="button"
                  onClick={handleStartChat}
                  disabled={isStartingChat}
                  className="w-full py-3 px-4 bg-gradient-to-r from-orange-500 to-amber-500 hover:from-orange-600 hover:to-amber-600 text-white font-bold text-xs uppercase tracking-wider rounded-xl shadow-md shadow-orange-500/20 hover:shadow-orange-500/30 transition-all flex items-center justify-center gap-2 cursor-pointer active:scale-[0.99] disabled:opacity-60"
                >
                  {isStartingChat ? (
                    <Loader2 className="w-4 h-4 animate-spin" />
                  ) : (
                    <MessageCircle className="w-4 h-4" />
                  )}
                  <span>{isStartingChat ? 'Đang kết nối...' : 'Nhắn tin với người bán'}</span>
                </button>
              )}
            </div>

            {/* CARD THÔNG TIN NGƯỜI BÁN */}
            <div className="bg-white border border-slate-200/80 rounded-2xl p-5 shadow-xs space-y-3">
              <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400">
                THÔNG TIN NGƯỜI BÁN
              </h3>

              <UserHoverCard
                userId={post.seller.id}
                userName={post.seller.fullName}
                avatarUrl={post.seller.avatarUrl}
                verifiedStudent={post.seller.verifiedStudent}
                reputationScore={post.seller.reputationScore}
                className="w-full"
              >
                <div className="flex items-center gap-3 group/seller hover:bg-slate-50 p-2 -mx-2 rounded-xl transition-colors cursor-pointer">
                  <Avatar
                    src={post.seller.avatarUrl}
                    name={post.seller.fullName}
                    size="md"
                    className="group-hover/seller:ring-2 group-hover/seller:ring-orange-400/40 transition-all"
                  />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-1.5">
                      <span className="text-xs font-bold text-slate-900 uppercase truncate group-hover/seller:text-orange-600 transition-colors">
                        {post.seller.fullName}
                      </span>
                      {post.seller.verifiedStudent && <VerifiedBadge />}
                    </div>
                    <div className="mt-1">
                      <ReputationScore score={post.seller.reputationScore} />
                    </div>
                  </div>
                </div>
              </UserHoverCard>
            </div>

            {/* KHUNG BÌNH LUẬN CÔNG KHAI */}
            <section className="bg-white border border-slate-200/80 rounded-2xl p-5 shadow-xs space-y-4">
              <div className="flex items-center justify-between pb-2 border-b border-slate-100">
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400">
                  BÌNH LUẬN CÔNG KHAI ({comments.length})
                </h3>
              </div>

              {/* Form gửi bình luận */}
              <form onSubmit={handleSendComment} className="flex gap-2">
                <input
                  type="text"
                  value={commentContent}
                  onChange={(e) => setCommentContent(e.target.value)}
                  placeholder="Đặt câu hỏi cho người bán..."
                  className="flex-1 bg-slate-50 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3 py-2 text-xs text-slate-900 placeholder:text-slate-400 outline-none transition-all"
                />
                <button
                  type="submit"
                  disabled={commentMutation.isPending || !commentContent.trim()}
                  className="px-3.5 py-2 bg-orange-500 hover:bg-orange-600 disabled:opacity-40 text-white rounded-xl text-xs font-bold transition-colors flex items-center justify-center cursor-pointer"
                >
                  <Send className="w-3.5 h-3.5" />
                </button>
              </form>

              {/* Danh sách bình luận */}
              <div className="space-y-2.5 max-h-80 overflow-y-auto pr-1">
                {loadingComments ? (
                  <p className="text-xs text-slate-400 italic">Đang tải bình luận...</p>
                ) : comments.length === 0 ? (
                  <p className="text-xs text-slate-400 italic py-2">
                    Chưa có bình luận nào. Hãy là người đầu tiên trao đổi!
                  </p>
                ) : (
                  comments.map((cm) => (
                    <div
                      key={cm.id}
                      className="text-xs bg-slate-50 border border-slate-100 p-2.5 rounded-xl space-y-1"
                    >
                      <div className="flex items-center justify-between text-[11px] font-semibold text-slate-800">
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
                          {new Date(cm.createdAt).toLocaleDateString('vi-VN')}
                        </span>
                      </div>
                      <p className="text-slate-600 text-xs font-normal">{cm.content}</p>
                    </div>
                  ))
                )}
              </div>
            </section>

          </aside>
        </div>
      </main>
    </div>
  );
}
