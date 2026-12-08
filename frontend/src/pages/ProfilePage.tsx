import { useState } from 'react';
import { useParams, Link, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  ArrowLeft,
  Eye,
  MapPin,
  Calendar,
  MessageCircle,
  Package,
  BookOpen,
  CheckCircle2,
  ShoppingBag,
  Loader2,
} from 'lucide-react';
import { accountApi } from '../api/accountApi';
import { chatApi } from '../api/chatApi';
import type { MyProfile, PublicProfile } from '../types/account.types';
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

function ProfileSkeleton() {
  return (
    <div className="max-w-3xl mx-auto px-4 py-8 space-y-6">
      <Skeleton className="h-8 w-32" />
      <div className="bg-white border border-slate-200 rounded-2xl p-6 flex gap-5">
        <Skeleton className="w-20 h-20 rounded-full flex-shrink-0" />
        <div className="flex-1 space-y-3">
          <Skeleton className="h-5 w-48" />
          <Skeleton className="h-4 w-32" />
          <Skeleton className="h-4 w-24" />
        </div>
      </div>
      <div className="grid grid-cols-3 gap-3">
        {[0, 1, 2].map((i) => <Skeleton key={i} className="h-20 rounded-xl" />)}
      </div>
    </div>
  );
}


export default function ProfilePage() {
  const { userId } = useParams<{ userId: string }>();
  const navigate = useNavigate();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const { openChat } = useChatStore();
  const isOwnProfile = !!currentUser && currentUser.id === userId;
  const [isStartingChat, setIsStartingChat] = useState(false);

  const handleStartChat = async () => {
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }
    if (!userId) return;

    try {
      setIsStartingChat(true);
      const conversation = await chatApi.getOrCreateConversation({
        partnerId: userId,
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

  // Fetch profile: nếu là chính mình thì dùng /me, người khác thì dùng /{userId}
  const { data: publicProfile, isLoading: loadingPublic, isError: errorPublic } = useQuery({
    queryKey: ['profile', userId],
    queryFn: () => accountApi.getPublicProfile(userId!),
    enabled: !!userId && !isOwnProfile,
  });

  const { data: myProfile, isLoading: loadingMy } = useQuery({
    queryKey: ['my-profile'],
    queryFn: () => accountApi.getMyProfile(),
    enabled: isOwnProfile,
  });

  // Listings của người dùng
  const [listingPage, setListingPage] = useState(0);
  const { data: listingsData, isLoading: loadingListings } = useQuery({
    queryKey: ['seller-listings', userId, listingPage],
    queryFn: () => accountApi.getSellerListings(userId!, listingPage, 9),
    enabled: !!userId,
  });

  const isLoading = isOwnProfile ? loadingMy : loadingPublic;
  const profile = isOwnProfile ? myProfile : publicProfile;

  if (isLoading) return <ProfileSkeleton />;

  if (errorPublic || !profile) {
    return (
      <div className="max-w-3xl mx-auto px-4 py-20">
        <EmptyState
          icon={<Package className="w-12 h-12" />}
          title="Không tìm thấy người dùng"
          description="Hồ sơ này không tồn tại hoặc đã bị xóa."
          action={
            <Link to="/" className="text-xs font-semibold text-orange-600 hover:underline">
              Quay về trang chủ
            </Link>
          }
        />
      </div>
    );
  }

  const joinedYear = new Date(profile.joinedAt).getFullYear();
  const listings = listingsData?.content ?? [];
  const totalPages = listingsData?.totalPages ?? 1;

  return (
    <div className="flex-1 max-w-4xl mx-auto w-full px-4 sm:px-6 py-6 font-sans space-y-5">
      {/* ── BREADCRUMB / QUAY LẠI ────────────────────────────────────────── */}
      <div className="flex items-center gap-2 text-xs text-slate-500 pb-2 border-b border-slate-200/80">
        <Link
          to="/"
          className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          <span>Trang chủ</span>
        </Link>
        <span>/</span>
        <span className="text-slate-700 font-medium truncate">Hồ sơ thành viên: {profile.fullName}</span>
      </div>

        {/* ── PROFILE CARD ─────────────────────────────────────────────── */}
        <div className="bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 shadow-xs">
          <div className="flex items-start gap-4 sm:gap-5">
            {/* Avatar */}
            {!isOwnProfile ? (
              <div
                className="relative group/avatar cursor-pointer"
                onClick={handleStartChat}
                title={`Nhắn tin cho ${profile.fullName}`}
              >
                <Avatar
                  src={profile.avatarUrl}
                  name={profile.fullName}
                  size="lg"
                  className="ring-2 ring-slate-100 group-hover/avatar:ring-orange-400/50 transition-all shadow-xs"
                />
                <div className="absolute inset-0 rounded-full bg-slate-900/35 opacity-0 group-hover/avatar:opacity-100 transition-opacity flex items-center justify-center text-white">
                  <MessageCircle className="w-5 h-5 drop-shadow-sm" />
                </div>
              </div>
            ) : (
              <Avatar
                src={profile.avatarUrl}
                name={profile.fullName}
                size="lg"
                className="ring-2 ring-slate-100"
              />
            )}

            {/* Info */}
            <div className="flex-1 min-w-0">
              <div className="flex items-center gap-2 flex-wrap mb-1">
                <h1 className="text-base font-bold text-slate-900 truncate">{profile.fullName}</h1>
                {profile.verifiedStudent && <VerifiedBadge />}
              </div>

              {profile.schoolName && (
                <p className="text-xs text-slate-500 flex items-center gap-1 mb-1.5">
                  <MapPin className="w-3 h-3" />
                  {profile.schoolName}
                </p>
              )}

              <p className="text-xs text-slate-400 flex items-center gap-1 mb-3">
                <Calendar className="w-3 h-3" />
                Tham gia từ {joinedYear}
              </p>

              <ReputationScore score={profile.reputationScore} />
            </div>

            {/* Actions */}
            <div className="flex flex-col gap-2 flex-shrink-0">
              {isOwnProfile ? (
                <Link
                  to={`/users/${userId}/edit`}
                  className="px-3 py-1.5 text-xs font-semibold border border-slate-300 rounded-xl text-slate-700 hover:bg-slate-50 transition-colors"
                >
                  Chỉnh sửa
                </Link>
              ) : (
                <button
                  type="button"
                  onClick={handleStartChat}
                  disabled={isStartingChat}
                  className="px-4 py-2 text-xs font-bold bg-gradient-to-r from-orange-500 to-amber-500 hover:from-orange-600 hover:to-amber-600 text-white rounded-xl shadow-xs shadow-orange-500/25 hover:shadow-orange-500/40 active:scale-95 transition-all flex items-center gap-1.5 cursor-pointer disabled:opacity-60"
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

          {/* My profile private info */}
          {isOwnProfile && 'email' in profile && (
            <div className="mt-4 pt-4 border-t border-slate-100 grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
              <div className="flex items-center gap-2 text-slate-500">
                <span className="font-medium text-slate-700">Email:</span>
                {(profile as MyProfile).email}
              </div>
              <div className="flex items-center gap-2 text-slate-500">
                <span className="font-medium text-slate-700">Xác thực SV:</span>
                <VerificationStatusTag status={(profile as MyProfile).verificationStatus} />
              </div>
            </div>
          )}
        </div>

        {/* ── STATS ────────────────────────────────────────────────────── */}
        {'totalListings' in profile && (
          <div className="grid grid-cols-2 gap-3">
            <div className="bg-white border border-slate-200 rounded-xl p-4 text-center shadow-xs">
              <div className="flex items-center justify-center gap-1.5 text-orange-500 mb-1">
                <ShoppingBag className="w-4 h-4" />
              </div>
              <p className="text-xl font-bold text-slate-900">{(profile as PublicProfile).totalListings}</p>
              <p className="text-[11px] text-slate-400 uppercase tracking-wider">Đang bán</p>
            </div>
            <div className="bg-white border border-slate-200 rounded-xl p-4 text-center shadow-xs">
              <div className="flex items-center justify-center gap-1.5 text-emerald-500 mb-1">
                <CheckCircle2 className="w-4 h-4" />
              </div>
              <p className="text-xl font-bold text-slate-900">{(profile as PublicProfile).soldListings}</p>
              <p className="text-[11px] text-slate-400 uppercase tracking-wider">Đã bán</p>
            </div>
          </div>
        )}

        {/* ── LISTINGS ─────────────────────────────────────────────────── */}
        <div>
          <h2 className="text-xs font-bold uppercase tracking-wider text-slate-400 mb-3">
            Tin đăng ({listingsData?.totalElements ?? 0})
          </h2>

          {loadingListings ? (
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
              {[...Array(6)].map((_, i) => <Skeleton key={i} className="h-40 rounded-xl" />)}
            </div>
          ) : listings.length === 0 ? (
            <EmptyState
              icon={<BookOpen className="w-8 h-8" />}
              title="Chưa có tin đăng nào"
              description={isOwnProfile ? 'Hãy đăng tin đầu tiên của bạn!' : undefined}
            />
          ) : (
            <>
              <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
                {listings.map((post) => (
                  <Link
                    key={post.id}
                    to={`/listings/${post.id}`}
                    className="group bg-white border border-slate-200 rounded-xl overflow-hidden hover:border-slate-300 hover:shadow-sm transition-all"
                  >
                    {/* Ảnh thumbnail */}
                    <div className="aspect-square bg-slate-100 overflow-hidden relative">
                      {post.thumbnailUrl ? (
                        <img
                          src={post.thumbnailUrl}
                          alt={post.title}
                          className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                        />
                      ) : (
                        <div className="w-full h-full flex items-center justify-center text-slate-300">
                          <Package className="w-8 h-8" />
                        </div>
                      )}
                      <div className="absolute top-2 left-2">
                        <StatusBadge status={post.status} />
                      </div>
                    </div>
                    {/* Info */}
                    <div className="p-2.5">
                      <p className="text-xs font-semibold text-slate-800 truncate mb-1 group-hover:text-orange-600 transition-colors">
                        {post.title}
                      </p>
                      <Price value={post.price} className="text-xs" />
                      <p className="text-[10px] text-slate-400 flex items-center gap-1 mt-1">
                        <Eye className="w-3 h-3" /> {post.viewCount}
                      </p>
                    </div>
                  </Link>
                ))}
              </div>

              {/* Pagination */}
              {totalPages > 1 && (
                <div className="flex items-center justify-center gap-2 mt-4">
                  <button
                    onClick={() => setListingPage((p) => Math.max(0, p - 1))}
                    disabled={listingPage === 0}
                    className="px-3 py-1.5 text-xs border border-slate-200 rounded-xl disabled:opacity-40 hover:bg-slate-50 transition-colors cursor-pointer"
                  >
                    Trước
                  </button>
                  <span className="text-xs text-slate-500">
                    {listingPage + 1} / {totalPages}
                  </span>
                  <button
                    onClick={() => setListingPage((p) => Math.min(totalPages - 1, p + 1))}
                    disabled={listingPage >= totalPages - 1}
                    className="px-3 py-1.5 text-xs border border-slate-200 rounded-xl disabled:opacity-40 hover:bg-slate-50 transition-colors cursor-pointer"
                  >
                    Sau
                  </button>
                </div>
              )}
            </>
          )}
        </div>
      </div>
  );
}


// ── Verification status tag ───────────────────────────────────────────────────
function VerificationStatusTag({ status }: { status: string }) {
  const map: Record<string, { label: string; className: string }> = {
    NONE:     { label: 'Chưa xác thực', className: 'text-slate-500' },
    PENDING:  { label: 'Đang chờ duyệt', className: 'text-amber-600' },
    APPROVED: { label: 'Đã xác thực',   className: 'text-emerald-600 font-semibold' },
    REJECTED: { label: 'Bị từ chối',    className: 'text-red-600' },
  };
  const cfg = map[status] ?? { label: status, className: 'text-slate-500' };
  return <span className={`text-xs ${cfg.className}`}>{cfg.label}</span>;
}
