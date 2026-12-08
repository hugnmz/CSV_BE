import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Save, Loader2, User as UserIcon } from 'lucide-react';
import { accountApi } from '../api/accountApi';
import { useAuthStore } from '../stores/authStore';
import { Skeleton } from '../components/ui';

export default function EditProfilePage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { user: authUser, setAuth } = useAuthStore();

  const { data: profile, isLoading } = useQuery({
    queryKey: ['my-profile'],
    queryFn: () => accountApi.getMyProfile(),
  });

  const [fullName, setFullName] = useState('');
  const [initialized, setInitialized] = useState(false);

  // Init form khi data load xong
  if (profile && !initialized) {
    setFullName(profile.fullName);
    setInitialized(true);
  }

  const { mutate: save, isPending } = useMutation({
    mutationFn: () => accountApi.updateMyProfile({ fullName }),
    onSuccess: (updated) => {
      // Cập nhật cache React Query
      queryClient.setQueryData(['my-profile'], updated);
      // Cập nhật AuthStore (tên hiển thị ở Header)
      if (authUser) {
        setAuth(useAuthStore.getState().accessToken!, {
          ...authUser,
          fullName: updated.fullName,
          avatarUrl: updated.avatarUrl,
        });
      }
      navigate(`/users/${authUser?.id}`);
    },
    onError: (err: Error) => {
      alert(err.message || 'Cập nhật thất bại. Vui lòng thử lại.');
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (fullName.trim().length < 2) return;
    save();
  };

  if (isLoading || !profile) {
    return (
      <div className="max-w-lg mx-auto px-4 py-8 space-y-4">
        <Skeleton className="h-8 w-32" />
        <Skeleton className="h-48 rounded-2xl" />
      </div>
    );
  }

  return (
    <div className="flex-1 max-w-lg mx-auto w-full px-4 sm:px-6 py-6 font-sans space-y-4">
      {/* ── BREADCRUMB / QUAY LẠI ────────────────────────────────────────── */}
      <div className="flex items-center gap-2 text-xs text-slate-500 pb-2 border-b border-slate-200/80">
        <Link
          to={`/users/${authUser?.id}`}
          className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          <span>Hồ sơ cá nhân</span>
        </Link>
        <span>/</span>
        <span className="text-slate-700 font-medium">Chỉnh sửa thông tin</span>
      </div>

      <form onSubmit={handleSubmit} className="bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 shadow-xs space-y-5">

          {/* Avatar preview (upload sau) */}
          <div className="flex flex-col items-center gap-3">
            <div className="w-20 h-20 rounded-full border-2 border-slate-200 bg-slate-100 overflow-hidden flex items-center justify-center shadow-xs">
              {profile.avatarUrl ? (
                <img src={profile.avatarUrl} alt="" className="w-full h-full object-cover" />
              ) : (
                <UserIcon className="w-8 h-8 text-slate-300" />
              )}
            </div>
            <p className="text-[11px] text-slate-400 italic">Cập nhật ảnh đại diện — sắp có</p>
          </div>

          {/* Full name */}
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">
              Tên hiển thị <span className="text-red-500">*</span>
            </label>
            <input
              type="text"
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              minLength={2}
              maxLength={100}
              required
              className="w-full border border-slate-200 focus:border-orange-400 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3.5 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-all"
              placeholder="Tên của bạn"
            />
            <p className="text-[11px] text-slate-400 mt-1">{fullName.length}/100 ký tự</p>
          </div>

          {/* Email (read-only) */}
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">Email</label>
            <input
              type="email"
              value={profile.email}
              readOnly
              className="w-full border border-slate-100 bg-slate-50 rounded-xl px-3.5 py-2.5 text-sm text-slate-400 outline-none cursor-not-allowed"
            />
            <p className="text-[11px] text-slate-400 mt-1">Email được liên kết với tài khoản Google, không thể thay đổi.</p>
          </div>

          {/* Trạng thái xác thực SV */}
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">Xác thực sinh viên</label>
            <div className="border border-slate-100 bg-slate-50 rounded-xl px-3.5 py-2.5 text-sm text-slate-400">
              {profile.verificationStatus === 'APPROVED'
                ? '✓ Đã xác thực'
                : profile.verificationStatus === 'PENDING'
                  ? '⏳ Đang chờ duyệt'
                  : 'Chưa xác thực — xác thực để tăng uy tín'}
            </div>
          </div>

          {/* Buttons */}
          <div className="flex gap-3 pt-2">
            <Link
              to={`/users/${authUser?.id}`}
              className="flex-1 py-2.5 text-center text-xs font-semibold border border-slate-200 rounded-xl text-slate-700 hover:bg-slate-50 transition-colors"
            >
              Hủy
            </Link>
            <button
              type="submit"
              disabled={isPending || fullName.trim().length < 2}
              className="flex-1 py-2.5 text-xs font-semibold bg-orange-500 text-white rounded-xl hover:bg-orange-600 disabled:opacity-60 disabled:cursor-not-allowed transition-colors flex items-center justify-center gap-2 cursor-pointer"
            >
              {isPending ? (
                <><Loader2 className="w-3.5 h-3.5 animate-spin" /> Đang lưu...</>
              ) : (
                <><Save className="w-3.5 h-3.5" /> Lưu thay đổi</>
              )}
            </button>
          </div>
        </form>
    </div>
  );
}


