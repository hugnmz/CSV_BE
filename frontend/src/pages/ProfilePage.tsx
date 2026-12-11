import { useState } from 'react';
import { useParams, Link, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  ArrowLeft,
  Eye,
  EyeOff,
  MapPin,
  Calendar,
  MessageCircle,
  Package,
  BookOpen,
  CheckCircle2,
  ShoppingBag,
  Loader2,
  Pencil,
} from 'lucide-react';
import { accountApi } from '../api/accountApi';
import { chatApi } from '../api/chatApi';
import type { MyProfile } from '../types/account.types';
import type { MarketPostStatus } from '../types/listing.types';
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
    <div className="max-w-4xl mx-auto px-4 py-8 space-y-6">
      <Skeleton className="h-6 w-32" />
      <div className="bg-white border border-slate-200 rounded-2xl p-6 flex gap-5">
        <Skeleton className="w-20 h-20 rounded-full flex-shrink-0" />
        <div className="flex-1 space-y-3">
          <Skeleton className="h-5 w-48" />
          <Skeleton className="h-4 w-32" />
          <Skeleton className="h-4 w-24" />
        </div>
      </div>
      <div className="grid grid-cols-3 gap-3">
        {[0, 1, 2].map((i) => (
          <Skeleton key={i} className="h-20 rounded-xl" />
        ))}
      </div>
    </div>
  );
}

type ProfileTabStatus = Extract<MarketPostStatus, 'ACTIVE' | 'SOLD' | 'HIDDEN'>;

export default function ProfilePage() {
  const { userId } = useParams<{ userId: string }>();
  const navigate = useNavigate();
  const { user: currentUser, isAuthenticated } = useAuthStore();
  const { openChat } = useChatStore();
  const isOwnProfile = !!currentUser && currentUser.id === userId;

  const [activeStatus, setActiveStatus] = useState<ProfileTabStatus>('ACTIVE');
  const [listingPage, setListingPage] = useState(0);
  const [isStartingChat, setIsStartingChat] = useState(false);

  const handleStartChat = async () => {
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }
    if (!userId) return;

    try {
      setIsStartingChat(true);
      const conversation = await chatApi.getOrCreateConversation({ partnerId: userId });
      openChat(conversation);
    } finally {
      setIsStartingChat(false);
    }
  };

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

  const effectiveStatus: ProfileTabStatus =
    !isOwnProfile && activeStatus === 'HIDDEN' ? 'ACTIVE' : activeStatus;

  const { data: listingsData, isLoading: loadingListings } = useQuery({
    queryKey: ['seller-listings', userId, effectiveStatus, listingPage],
    queryFn: () => accountApi.getSellerListings(userId!, listingPage, 9, effectiveStatus),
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
          description="Hồ sơ không tồn tại hoặc đã bị gỡ."
          action={
            <Link to="/" className="text-xs font-semibold text-orange-600 hover:underline">
              Về trang chủ
            </Link>
          }
        />
      </div>
    );
  }

  const joinedYear = new Date(profile.joinedAt).getFullYear();
  const listings = listingsData?.items ?? [];
  const totalPages = listingsData?.totalPages ?? 1;
  const hiddenCount = isOwnProfile ? (profile as MyProfile).hiddenListings ?? 0 : 0;

  const tabs: { key: ProfileTabStatus; label: string; count: number }[] = isOwnProfile
    ? [
        { key: 'ACTIVE', label: 'Đang bán', count: profile.totalListings },
        { key: 'SOLD', label: 'Đã bán', count: profile.soldListings },
        { key: 'HIDDEN', label: 'Đã ẩn', count: hiddenCount },
      ]
    : [
        { key: 'ACTIVE', label: 'Đang bán', count: profile.totalListings },
        { key: 'SOLD', label: 'Đã bán', count: profile.soldListings },
      ];

  return (
    <div className="flex-1 max-w-4xl mx-auto w-full px-4 sm:px-6 py-6 font-sans space-y-5">
      {/* Breadcrumb */}
      <div className="flex items-center gap-2 text-xs text-slate-500 pb-2 border-b border-slate-200/80">
        <Link
          to="/"
          className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          <span>Trang chủ</span>
        </Link>
        <span>/</span>
        <span className="text-slate-700 font-medium truncate">{profile.fullName}</span>
      </div>

      {/* Thẻ thông tin hồ sơ */}
      <div className="bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 shadow-xs">
        <div className="flex items-start gap-4 sm:gap-5">
          <Avatar
            src={profile.avatarUrl}
            name={profile.fullName}
            size="lg"
            className="ring-2 ring-slate-100 flex-shrink-0"
          />

          <div className="flex-1 min-w-0">
            <div className="flex items-center gap-2 flex-wrap mb-1">
              <h1 className="text-base font-bold text-slate-900 truncate">{profile.fullName}</h1>
              {profile.verifiedStudent && <VerifiedBadge />}
            </div>

            {profile.schoolName && (
              <p className="text-xs text-slate-500 flex items-center gap-1 mb-1">
                <MapPin className="w-3.5 h-3.5 text-slate-400" />
                {profile.schoolName}
              </p>
            )}

            <p className="text-xs text-slate-400 flex items-center gap-1 mb-2.5">
              <Calendar className="w-3.5 h-3.5" />
              Tham gia {joinedYear}
            </p>

            <ReputationScore score={profile.reputationScore} />
          </div>

          <div className="flex-shrink-0">
            {isOwnProfile ? (
              <Link
                to={`/users/${userId}/edit`}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold border border-slate-200 rounded-xl text-slate-700 hover:bg-slate-50 transition-colors"
              >
                <Pencil className="w-3.5 h-3.5" />
                <span>Chỉnh sửa</span>
              </Link>
            ) : (
              <button
                type="button"
                onClick={handleStartChat}
                disabled={isStartingChat}
                className="px-4 py-2 text-xs font-bold bg-gradient-to-r from-orange-500 to-amber-500 hover:from-orange-600 hover:to-amber-600 text-white rounded-xl shadow-xs transition-all flex items-center gap-1.5 cursor-pointer disabled:opacity-60"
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

        {/* Thông tin riêng tư của chính chủ */}
        {isOwnProfile && 'email' in profile && (
          <div className="mt-4 pt-3.5 border-t border-slate-100 flex flex-wrap items-center gap-x-6 gap-y-1.5 text-xs text-slate-500">
            <span>
              <strong className="font-medium text-slate-700">Email:</strong>{' '}
              {(profile as MyProfile).email}
            </span>
            <span>
              <strong className="font-medium text-slate-700">Xác thực SV:</strong>{' '}
              <VerificationStatusTag status={(profile as MyProfile).verificationStatus} />
            </span>
          </div>
        )}
      </div>

      {/* Thống kê */}
      <div className={`grid gap-3 ${isOwnProfile ? 'grid-cols-3' : 'grid-cols-2'}`}>
        <div className="bg-white border border-slate-200 rounded-xl p-4 text-center shadow-xs">
          <ShoppingBag className="w-4 h-4 text-orange-500 mx-auto mb-1" />
          <p className="text-xl font-bold text-slate-900">{profile.totalListings}</p>
          <p className="text-[11px] text-slate-400 font-medium">Đang bán</p>
        </div>
        <div className="bg-white border border-slate-200 rounded-xl p-4 text-center shadow-xs">
          <CheckCircle2 className="w-4 h-4 text-emerald-500 mx-auto mb-1" />
          <p className="text-xl font-bold text-slate-900">{profile.soldListings}</p>
          <p className="text-[11px] text-slate-400 font-medium">Đã bán</p>
        </div>
        {isOwnProfile && (
          <div className="bg-white border border-slate-200 rounded-xl p-4 text-center shadow-xs">
            <EyeOff className="w-4 h-4 text-amber-500 mx-auto mb-1" />
            <p className="text-xl font-bold text-slate-900">{hiddenCount}</p>
            <p className="text-[11px] text-slate-400 font-medium">Đã ẩn</p>
          </div>
        )}
      </div>

      {/* Tab & Danh sách tin đăng */}
      <div className="space-y-4">
        <div className="flex items-center gap-1.5 border-b border-slate-200/80 pb-2">
          {tabs.map((tab) => {
            const active = effectiveStatus === tab.key;
            return (
              <button
                key={tab.key}
                type="button"
                onClick={() => {
                  setActiveStatus(tab.key);
                  setListingPage(0);
                }}
                className={`px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors cursor-pointer ${
                  active
                    ? 'bg-orange-500 text-white shadow-2xs'
                    : 'text-slate-600 hover:bg-slate-100'
                }`}
              >
                {tab.label} ({tab.count})
              </button>
            );
          })}
        </div>

        {loadingListings ? (
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            {[...Array(6)].map((_, i) => (
              <Skeleton key={i} className="h-44 rounded-xl" />
            ))}
          </div>
        ) : listings.length === 0 ? (
          <EmptyState
            icon={<BookOpen className="w-8 h-8" />}
            title="Chưa có tin đăng"
            description={
              effectiveStatus === 'HIDDEN'
                ? 'Không có tin nào đang ẩn.'
                : effectiveStatus === 'SOLD'
                  ? 'Chưa có tin đã bán.'
                  : isOwnProfile
                    ? 'Hãy đăng tin đầu tiên của bạn.'
                    : undefined
            }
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
                  <div className="aspect-square bg-slate-100 overflow-hidden relative">
                    {post.thumbnailUrl ? (
                      <img
                        src={post.thumbnailUrl}
                        alt={post.title}
                        loading="lazy"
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

            {totalPages > 1 && (
              <div className="flex items-center justify-center gap-2 mt-4">
                <button
                  type="button"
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
                  type="button"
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

function VerificationStatusTag({ status }: { status: string }) {
  const map: Record<string, { label: string; className: string }> = {
    NONE: { label: 'Chưa xác thực', className: 'text-slate-500' },
    PENDING: { label: 'Chờ duyệt', className: 'text-amber-600' },
    APPROVED: { label: 'Đã xác thực', className: 'text-emerald-600 font-semibold' },
    REJECTED: { label: 'Từ chối', className: 'text-rose-600' },
  };
  const cfg = map[status] ?? { label: status, className: 'text-slate-500' };
  return <span className={`text-xs ${cfg.className}`}>{cfg.label}</span>;
}
