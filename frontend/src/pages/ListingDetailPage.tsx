import { useEffect, useState } from 'react';
import { useParams, Link, useNavigate, useLocation } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ArrowLeft,
  Eye,
  EyeOff,
  MapPin,
  Calendar,
  Share2,
  FileText,
  Film,
  Download,
  MessageCircle,
  BookOpen,
  GraduationCap,
  Layers,
  ChevronLeft,
  ChevronRight,
  CheckCircle2,
  Package,
  Loader2,
  Trash2,
  Pencil,
  Maximize2,
  Check,
} from 'lucide-react';
import { listingApi } from '../api/listingApi';
import { accountApi } from '../api/accountApi';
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
import CommentSection from '../components/listing/CommentSection';
import EditListingModal from '../components/listing/EditListingModal';
import MediaLightbox from '../components/listing/MediaLightbox';

export default function ListingDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const { openChat } = useChatStore();

  const [activeImageIndex, setActiveImageIndex] = useState(0);
  const [lightboxOpen, setLightboxOpen] = useState(false);
  const [editModalOpen, setEditModalOpen] = useState(false);
  const [showSoldConfirm, setShowSoldConfirm] = useState(false);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const [isStartingChat, setIsStartingChat] = useState(false);
  const [downloadingAssetId, setDownloadingAssetId] = useState<string | null>(null);
  const [ownerActionError, setOwnerActionError] = useState<string | null>(null);
  const [copiedShare, setCopiedShare] = useState(false);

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

  // 2. Lấy tin khác của người bán
  const { data: sellerOtherListings } = useQuery({
    queryKey: ['seller-other-listings', post?.seller.id],
    queryFn: () => accountApi.getSellerListings(post!.seller.id, 0, 5, 'ACTIVE'),
    enabled: !!post?.seller.id,
  });

  // Cuộn tới #comments khi điều hướng từ trang chủ
  useEffect(() => {
    if (!isLoading && post && location.hash === '#comments') {
      requestAnimationFrame(() => {
        document.getElementById('comments')?.scrollIntoView({ behavior: 'smooth' });
      });
    }
  }, [isLoading, post, location.hash]);

  const [trackedPostId, setTrackedPostId] = useState(id);
  if (trackedPostId !== id) {
    setTrackedPostId(id);
    setActiveImageIndex(0);
    setLightboxOpen(false);
    setShowSoldConfirm(false);
    setShowDeleteConfirm(false);
    setOwnerActionError(null);
  }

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
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể mở cuộc trò chuyện lúc này.';
      setOwnerActionError(errorMsg);
    } finally {
      setIsStartingChat(false);
    }
  };

  // Mutation Ẩn / Hiện bài đăng
  const visibilityMutation = useMutation({
    mutationFn: ({ hidden, version }: { hidden: boolean; version: number }) =>
      listingApi.updateVisibility(id!, hidden, version),
    onSuccess: () => {
      setOwnerActionError(null);
      void queryClient.invalidateQueries({ queryKey: ['listing-detail', id] });
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
      void queryClient.invalidateQueries({ queryKey: ['seller-listings'] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể cập nhật hiển thị bài đăng.';
      setOwnerActionError(msg);
    },
  });

  // Mutation Đánh dấu đã bán
  const markSoldMutation = useMutation({
    mutationFn: (version: number) => listingApi.markAsSold(id!, version),
    onSuccess: (updated) => {
      setShowSoldConfirm(false);
      setOwnerActionError(null);
      queryClient.setQueryData(['listing-detail', id], updated);
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
      void queryClient.invalidateQueries({ queryKey: ['seller-listings'] });
      void queryClient.invalidateQueries({ queryKey: ['my-profile'] });
    },
    onError: (err: unknown) => {
      setShowSoldConfirm(false);
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể đánh dấu đã bán.';
      setOwnerActionError(msg);
    },
  });

  // Mutation Xóa vĩnh viễn bài đăng
  const deleteMutation = useMutation({
    mutationFn: () => listingApi.deleteListing(id!),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
      void queryClient.invalidateQueries({ queryKey: ['seller-listings'] });
      void queryClient.invalidateQueries({ queryKey: ['my-profile'] });
      navigate('/', { replace: true });
    },
    onError: (err: unknown) => {
      setShowDeleteConfirm(false);
      const data = (err as { response?: { data?: { errorCode?: number; message?: string } } })?.response?.data;
      if (data?.errorCode === 2005) {
        setOwnerActionError(
          'Bài đăng đã có giao dịch nên không thể xóa vĩnh viễn. Bạn có thể chọn "Ẩn tin".',
        );
      } else {
        setOwnerActionError(data?.message || 'Không thể xóa bài đăng lúc này.');
      }
    },
  });

  const handleDownloadFile = async (media: MediaAsset) => {
    if (!post || downloadingAssetId) return;
    setDownloadingAssetId(media.id);
    try {
      const presigned = await mediaUploadApi.getListingFileDownloadUrl(post.id, media.id);
      const link = document.createElement('a');
      link.href = presigned.url;
      link.download = media.originalName || presigned.filename || 'attachment';
      link.rel = 'noopener noreferrer';
      document.body.appendChild(link);
      link.click();
      link.remove();
    } catch {
      setOwnerActionError('Không thể tải tệp đính kèm lúc này.');
    } finally {
      setDownloadingAssetId(null);
    }
  };

  const handleShare = () => {
    if (navigator.share) {
      navigator.share({ title: post?.title, url: window.location.href }).catch(() => {});
    } else {
      void navigator.clipboard.writeText(window.location.href);
      setCopiedShare(true);
      setTimeout(() => setCopiedShare(false), 2000);
    }
  };

  if (isLoading) {
    return (
      <div className="mx-auto w-full max-w-7xl px-4 py-6 sm:px-6 lg:px-8 space-y-6">
        <Skeleton className="h-6 w-32" />
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          <div className="lg:col-span-7">
            <Skeleton className="w-full h-96 rounded-2xl" />
          </div>
          <div className="lg:col-span-5 space-y-4">
            <Skeleton className="h-8 w-3/4" />
            <Skeleton className="h-6 w-1/3" />
            <Skeleton className="h-24 w-full rounded-2xl" />
            <Skeleton className="h-32 w-full rounded-2xl" />
          </div>
        </div>
      </div>
    );
  }

  if (isError || !post) {
    return (
      <div className="py-20 px-4">
        <EmptyState
          icon={<Package className="w-12 h-12" />}
          title="Không tìm thấy bài đăng"
          description="Bài đăng có thể đã bị xóa hoặc không còn hiển thị."
          action={
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 px-4 py-2 bg-orange-500 text-white rounded-xl text-xs font-semibold hover:bg-orange-600 transition-colors"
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
  const isWanted = post.price === 0;
  const mediaList = post.mediaAssets && post.mediaAssets.length > 0 ? post.mediaAssets : [];
  const activeMedia = mediaList[activeImageIndex];

  const resolveMediaKind = (media: MediaAsset): 'IMAGE' | 'VIDEO' | 'FILE' => {
    if (media.mediaType) return media.mediaType;
    if (media.mimeType?.startsWith('video/')) return 'VIDEO';
    if (media.mimeType?.startsWith('image/')) return 'IMAGE';
    return 'FILE';
  };

  const imageAssets = mediaList.filter((m) => resolveMediaKind(m) === 'IMAGE');
  const activeLightboxIndex = activeMedia
    ? Math.max(0, imageAssets.findIndex((img) => img.id === activeMedia.id))
    : 0;

  const otherPosts = (sellerOtherListings?.items ?? [])
    .filter((item) => item.id !== post.id)
    .slice(0, 4);

  const canEdit = isOwnPost && post.status !== 'SOLD' && post.status !== 'DELETED';

  return (
    <div className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 font-sans text-slate-800 sm:px-6 lg:px-8 space-y-6">
      {/* Breadcrumb & Chia sẻ */}
      <div className="flex items-center justify-between pb-3 border-b border-slate-200/80">
        <div className="flex items-center gap-2 text-xs text-slate-500 truncate">
          <button
            type="button"
            onClick={() => navigate(-1)}
            className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors cursor-pointer mr-1 flex-shrink-0"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            <span>Quay lại</span>
          </button>
          <span>/</span>
          <Link to="/" className="hover:text-slate-900 transition-colors flex-shrink-0">
            Trang chủ
          </Link>
          <span>/</span>
          <span className="text-slate-700 font-medium truncate">
            {post.category?.name || 'Danh mục'}
          </span>
        </div>

        <button
          type="button"
          onClick={handleShare}
          title="Chia sẻ liên kết"
          aria-label="Chia sẻ liên kết"
          className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-medium text-slate-600 hover:text-slate-900 hover:bg-slate-100 rounded-lg transition-colors cursor-pointer flex-shrink-0"
        >
          {copiedShare ? (
            <>
              <Check className="w-3.5 h-3.5 text-emerald-600" />
              <span className="text-emerald-600">Đã sao chép</span>
            </>
          ) : (
            <>
              <Share2 className="w-3.5 h-3.5" />
              <span className="hidden sm:inline">Chia sẻ</span>
            </>
          )}
        </button>
      </div>

      {/* Banner thông báo khi chính chủ đang xem bài ẨN */}
      {isOwnPost && post.status === 'HIDDEN' && (
        <div className="flex items-center justify-between gap-3 px-4 py-3 rounded-2xl bg-amber-50 border border-amber-200 text-xs text-amber-800">
          <div className="flex items-center gap-2">
            <EyeOff className="w-4 h-4 text-amber-600 flex-shrink-0" />
            <span className="font-medium">Bài đăng này đang ẩn khỏi người khác.</span>
          </div>
          <button
            type="button"
            disabled={visibilityMutation.isPending}
            onClick={() => visibilityMutation.mutate({ hidden: false, version: post.version })}
            className="px-3 py-1.5 rounded-xl bg-amber-600 hover:bg-amber-700 text-white font-semibold flex-shrink-0 cursor-pointer disabled:opacity-50"
          >
            Hiện lại tin
          </button>
        </div>
      )}

      {/* Nội dung chính 2 cột */}
      <main className="grid grid-cols-1 items-start gap-6 lg:grid-cols-[minmax(0,1fr)_380px] lg:gap-8">
        {/* Cột trái: Media + Mô tả + Bình luận */}
        <section className="min-w-0 space-y-5">
          {/* Gallery */}
          <div className="space-y-3">
            <div className="relative bg-white border border-slate-200/80 rounded-2xl overflow-hidden shadow-xs group">
              <div className="absolute top-3.5 left-3.5 z-10 flex items-center gap-1.5">
                <StatusBadge status={post.status} />
                {isWanted && (
                  <span className="px-2 py-0.5 rounded-lg bg-amber-100 text-amber-800 text-[11px] font-bold">
                    Cần mua
                  </span>
                )}
              </div>

              {mediaList.length > 0 && (
                <div className="absolute top-3.5 right-3.5 z-10 flex items-center gap-1.5">
                  <span className="px-2.5 py-1 rounded-full bg-slate-900/65 text-white text-[11px] font-semibold">
                    {activeImageIndex + 1} / {mediaList.length}
                  </span>
                  {activeMedia && resolveMediaKind(activeMedia) === 'IMAGE' && (
                    <button
                      type="button"
                      onClick={() => setLightboxOpen(true)}
                      aria-label="Phóng to ảnh"
                      className="p-1.5 rounded-full bg-slate-900/65 hover:bg-slate-900/85 text-white transition-colors cursor-pointer"
                    >
                      <Maximize2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              )}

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
                        <p className="text-sm font-bold text-slate-900 break-all">
                          {activeMedia.originalName}
                        </p>
                        <p className="text-xs text-slate-500">
                          {activeMedia.mimeType || 'Tệp đính kèm'}
                          {activeMedia.fileSize ? ` · ${formatByteSize(activeMedia.fileSize)}` : ''}
                        </p>
                      </div>
                      <button
                        type="button"
                        disabled={downloadingAssetId === activeMedia.id}
                        onClick={() => void handleDownloadFile(activeMedia)}
                        className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-orange-500 hover:bg-orange-600 text-white text-xs font-semibold cursor-pointer disabled:opacity-50"
                      >
                        {downloadingAssetId === activeMedia.id ? (
                          <Loader2 aria-hidden="true" className="w-4 h-4 animate-spin" />
                        ) : (
                          <Download aria-hidden="true" className="w-4 h-4" />
                        )}
                        <span>{downloadingAssetId === activeMedia.id ? 'Đang tải...' : 'Tải tệp'}</span>
                      </button>
                    </div>
                  ) : (
                    <img
                      src={activeMedia.url}
                      alt={post.title}
                      onClick={() => setLightboxOpen(true)}
                      className="w-full h-full object-contain sm:object-cover cursor-zoom-in transition-all"
                    />
                  )
                ) : (
                  <div className="flex flex-col items-center justify-center text-slate-300 gap-2">
                    <BookOpen aria-hidden="true" className="w-12 h-12 stroke-[1.5]" />
                    <span className="text-xs text-slate-400">Không có hình ảnh</span>
                  </div>
                )}
              </div>

              {mediaList.length > 1 && (
                <>
                  <button
                    type="button"
                    onClick={() =>
                      setActiveImageIndex((prev) => (prev > 0 ? prev - 1 : mediaList.length - 1))
                    }
                    className="absolute left-3 top-1/2 -translate-y-1/2 p-2 rounded-full bg-white/85 hover:bg-white text-slate-700 shadow-md transition-all cursor-pointer"
                    aria-label="Media trước"
                  >
                    <ChevronLeft aria-hidden="true" className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setActiveImageIndex((prev) => (prev < mediaList.length - 1 ? prev + 1 : 0))
                    }
                    className="absolute right-3 top-1/2 -translate-y-1/2 p-2 rounded-full bg-white/85 hover:bg-white text-slate-700 shadow-md transition-all cursor-pointer"
                    aria-label="Media sau"
                  >
                    <ChevronRight aria-hidden="true" className="w-4 h-4" />
                  </button>
                </>
              )}
            </div>

            {/* Thumbnails */}
            {mediaList.length > 1 && (
              <div className="flex items-center gap-2 overflow-x-auto pb-1">
                {mediaList.map((media, idx) => {
                  const kind = resolveMediaKind(media);
                  return (
                    <button
                      key={media.id}
                      type="button"
                      onClick={() => setActiveImageIndex(idx)}
                      aria-label={`Xem tệp ${idx + 1}`}
                      className={`relative w-16 h-16 rounded-xl overflow-hidden border-2 flex-shrink-0 transition-all cursor-pointer flex items-center justify-center bg-slate-100 ${
                        activeImageIndex === idx
                          ? 'border-orange-500 shadow-xs'
                          : 'border-transparent opacity-65 hover:opacity-100'
                      }`}
                    >
                      {kind === 'IMAGE' ? (
                        <img
                          src={media.thumbnailUrl || media.url}
                          alt=""
                          loading="lazy"
                          className="w-full h-full object-cover"
                        />
                      ) : kind === 'VIDEO' ? (
                        <>
                          {media.thumbnailUrl && (
                            <img
                              src={media.thumbnailUrl}
                              alt=""
                              loading="lazy"
                              className="w-full h-full object-cover"
                            />
                          )}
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
          </div>

          {/* Mô tả chi tiết */}
          <article className="bg-white border border-slate-200/80 rounded-2xl p-5 sm:p-6 shadow-xs space-y-4">
            <h2 className="text-xs font-bold uppercase tracking-wider text-slate-400 pb-2 border-b border-slate-100">
              Mô tả
            </h2>
            <div className="text-sm text-slate-700 leading-relaxed whitespace-pre-line">
              {post.description}
            </div>

            {post.textbookDetail && (
              <div className="p-4 rounded-xl bg-orange-50/50 border border-orange-200/60 space-y-2">
                <div className="flex items-center gap-1.5 text-orange-800 text-xs font-bold">
                  <GraduationCap className="w-4 h-4 text-orange-600" />
                  <span>Thông tin giáo trình</span>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
                  {post.textbookDetail.courseCode && (
                    <div>
                      <span className="text-slate-400">Mã môn: </span>
                      <span className="font-semibold text-slate-800 uppercase">
                        {post.textbookDetail.courseCode}
                      </span>
                    </div>
                  )}
                  {post.textbookDetail.lecturerName && (
                    <div>
                      <span className="text-slate-400">Giảng viên: </span>
                      <span className="font-semibold text-slate-800">
                        {post.textbookDetail.lecturerName}
                      </span>
                    </div>
                  )}
                  {post.textbookDetail.edition && (
                    <div>
                      <span className="text-slate-400">Phiên bản: </span>
                      <span className="font-semibold text-slate-800">
                        {post.textbookDetail.edition}
                      </span>
                    </div>
                  )}
                </div>
              </div>
            )}

            <div className="pt-2 flex items-center justify-between text-[11px] text-slate-400 border-t border-slate-100">
              <span className="flex items-center gap-1">
                <Calendar className="w-3.5 h-3.5" />
                {new Date(post.createdAt).toLocaleDateString('vi-VN')}
              </span>
              <span className="flex items-center gap-1">
                <Eye className="w-3.5 h-3.5" />
                {post.viewCount} lượt xem
              </span>
            </div>
          </article>

          {/* Bình luận 3 cấp lazy-load */}
          <CommentSection
            listingId={post.id}
            sellerId={post.seller.id}
            isLocked={post.status === 'HIDDEN' || post.status === 'DELETED'}
          />
        </section>

        {/* Cột phải: Giá, Hành động & Người bán (sticky trên desktop) */}
        <aside className="min-w-0 space-y-5 lg:sticky lg:top-20">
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

            <div className="p-3.5 rounded-xl bg-slate-50 border border-slate-100 flex items-baseline justify-between">
              <span className="text-xs font-medium text-slate-500">
                {isWanted ? 'Loại tin' : 'Giá bán'}
              </span>
              {isWanted ? (
                <span className="text-base font-bold text-amber-700">Cần mua · Thỏa thuận</span>
              ) : (
                <Price value={post.price} className="text-xl sm:text-2xl font-black text-orange-600" />
              )}
            </div>

            {ownerActionError && (
              <div
                role="alert"
                className="p-2.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs flex items-start gap-2"
              >
                <AlertCircle aria-hidden="true" className="w-4 h-4 flex-shrink-0 mt-0.5" />
                <span>{ownerActionError}</span>
              </div>
            )}

            {/* Bộ hành động gọn cho chủ bài hoặc khách */}
            {isOwnPost ? (
              <div className="space-y-2.5">
                {canEdit && (
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => setEditModalOpen(true)}
                      className="py-2.5 px-3 rounded-xl bg-orange-500 hover:bg-orange-600 text-white text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors cursor-pointer"
                    >
                      <Pencil className="w-3.5 h-3.5" />
                      <span>Chỉnh sửa</span>
                    </button>

                    {post.status === 'ACTIVE' && (
                      <button
                        type="button"
                        disabled={markSoldMutation.isPending}
                        onClick={() => {
                          setShowDeleteConfirm(false);
                          setShowSoldConfirm(true);
                        }}
                        className="py-2.5 px-3 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors cursor-pointer disabled:opacity-50"
                      >
                        <CheckCircle2 className="w-3.5 h-3.5" />
                        <span>Đã bán</span>
                      </button>
                    )}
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
                      <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    ) : post.status === 'HIDDEN' ? (
                      <Eye className="w-3.5 h-3.5 text-emerald-600" />
                    ) : (
                      <EyeOff className="w-3.5 h-3.5 text-amber-600" />
                    )}
                    <span>{post.status === 'HIDDEN' ? 'Hiện lại tin' : 'Ẩn tin'}</span>
                  </button>

                  <button
                    type="button"
                    disabled={deleteMutation.isPending}
                    onClick={() => {
                      setShowSoldConfirm(false);
                      setOwnerActionError(null);
                      setShowDeleteConfirm(true);
                    }}
                    className="py-2.5 px-3 rounded-xl border border-rose-200 bg-rose-50 hover:bg-rose-100 text-rose-700 text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors cursor-pointer disabled:opacity-50"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Xóa tin</span>
                  </button>
                </div>

                {showSoldConfirm && (
                  <div className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 space-y-2">
                    <p className="text-xs font-semibold text-emerald-900">
                      Đánh dấu tin này đã bán?
                    </p>
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => setShowSoldConfirm(false)}
                        className="px-3 py-1.5 rounded-lg bg-white border border-slate-200 text-slate-600 text-[11px] font-semibold cursor-pointer"
                      >
                        Hủy
                      </button>
                      <button
                        type="button"
                        disabled={markSoldMutation.isPending}
                        onClick={() => markSoldMutation.mutate(post.version)}
                        className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-[11px] font-semibold flex items-center gap-1 cursor-pointer disabled:opacity-50"
                      >
                        {markSoldMutation.isPending && <Loader2 className="w-3 h-3 animate-spin" />}
                        <span>Xác nhận</span>
                      </button>
                    </div>
                  </div>
                )}

                {showDeleteConfirm && (
                  <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 space-y-2">
                    <p className="text-xs font-semibold text-rose-800">
                      Xóa vĩnh viễn bài đăng này?
                    </p>
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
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
                        {deleteMutation.isPending && <Loader2 className="w-3 h-3 animate-spin" />}
                        <span>Xóa</span>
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
                className="w-full py-3 px-4 bg-gradient-to-r from-orange-500 to-amber-500 hover:from-orange-600 hover:to-amber-600 text-white font-bold text-xs uppercase tracking-wider rounded-xl shadow-md shadow-orange-500/20 transition-all flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
              >
                {isStartingChat ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <MessageCircle className="w-4 h-4" />
                )}
                <span>{isStartingChat ? 'Đang kết nối...' : 'Nhắn tin'}</span>
              </button>
            )}
          </div>

          {/* Thông tin người bán */}
          <div className="bg-white border border-slate-200/80 rounded-2xl p-5 shadow-xs space-y-3">
            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400">Người đăng</h3>
            <UserHoverCard
              userId={post.seller.id}
              userName={post.seller.fullName}
              avatarUrl={post.seller.avatarUrl}
              verifiedStudent={post.seller.verifiedStudent}
              reputationScore={post.seller.reputationScore}
              className="w-full"
            >
              <Link
                to={`/users/${post.seller.id}`}
                className="flex items-center gap-3 group/seller hover:bg-slate-50 p-2 -mx-2 rounded-xl transition-colors"
              >
                <Avatar
                  src={post.seller.avatarUrl}
                  name={post.seller.fullName}
                  size="md"
                  className="group-hover/seller:ring-2 group-hover/seller:ring-orange-400/40 transition-all"
                />
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-1.5">
                    <span className="text-xs font-bold text-slate-900 truncate group-hover/seller:text-orange-600 transition-colors">
                      {post.seller.fullName}
                    </span>
                    {post.seller.verifiedStudent && <VerifiedBadge />}
                  </div>
                  <div className="mt-1">
                    <ReputationScore score={post.seller.reputationScore} />
                  </div>
                </div>
              </Link>
            </UserHoverCard>
          </div>
        </aside>
      </main>

      {/* Tin khác của người bán */}
      {otherPosts.length > 0 && (
        <section className="pt-4 border-t border-slate-200/80 space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500">
              Tin khác của {post.seller.fullName}
            </h2>
            <Link
              to={`/users/${post.seller.id}`}
              className="text-xs font-semibold text-orange-600 hover:underline"
            >
              Xem hồ sơ
            </Link>
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            {otherPosts.map((item) => (
              <Link
                key={item.id}
                to={`/listings/${item.id}`}
                className="group bg-white border border-slate-200 rounded-xl overflow-hidden hover:border-slate-300 hover:shadow-sm transition-all"
              >
                <div className="aspect-square bg-slate-100 overflow-hidden">
                  {item.thumbnailUrl ? (
                    <img
                      src={item.thumbnailUrl}
                      alt={item.title}
                      loading="lazy"
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                    />
                  ) : (
                    <div className="w-full h-full flex items-center justify-center text-slate-300">
                      <Package className="w-7 h-7" />
                    </div>
                  )}
                </div>
                <div className="p-2.5">
                  <p className="text-xs font-semibold text-slate-800 truncate group-hover:text-orange-600 transition-colors">
                    {item.title}
                  </p>
                  <Price value={item.price} className="text-xs mt-0.5" />
                </div>
              </Link>
            ))}
          </div>
        </section>
      )}

      {/* Modals */}
      {editModalOpen && (
        <EditListingModal
          key={`${post.id}-${post.version}`}
          isOpen={editModalOpen}
          post={post}
          onClose={() => setEditModalOpen(false)}
        />
      )}

      {lightboxOpen && imageAssets.length > 0 && (
        <MediaLightbox
          images={imageAssets}
          activeIndex={activeLightboxIndex}
          onChangeIndex={(nextImgIdx) => {
            const target = imageAssets[nextImgIdx];
            if (target) {
              const fullIdx = mediaList.findIndex((m) => m.id === target.id);
              if (fullIdx >= 0) setActiveImageIndex(fullIdx);
            }
          }}
          onClose={() => setLightboxOpen(false)}
        />
      )}
    </div>
  );
}
