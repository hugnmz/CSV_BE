import { useEffect, useRef, useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ArrowLeft,
  Camera,
  CheckCircle2,
  Loader2,
  Save,
  User as UserIcon,
} from 'lucide-react';
import { accountApi } from '../api/accountApi';
import { schoolApi } from '../api/schoolApi';
import { MediaUploadManager } from '../service/media/MediaUploadManager';
import type { MediaUploadItem } from '../types/media.types';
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

  const { data: schools = [] } = useQuery({
    queryKey: ['schools'],
    queryFn: schoolApi.getAllSchools,
    staleTime: 10 * 60 * 1000,
  });

  const [fullName, setFullName] = useState('');
  const [schoolId, setSchoolId] = useState('');
  const [initialized, setInitialized] = useState(false);
  const [uploadItems, setUploadItems] = useState<MediaUploadItem[]>([]);
  const [formError, setFormError] = useState<string | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const managerRef = useRef<MediaUploadManager | null>(null);
  const savedRef = useRef(false);

  // Khởi tạo MediaUploadManager gắn với vòng đời trang (hủy session nếu rời trang chưa lưu)
  useEffect(() => {
    savedRef.current = false;
    const manager = new MediaUploadManager('LISTING');
    managerRef.current = manager;
    const unsub = manager.subscribe(setUploadItems);
    return () => {
      unsub();
      manager.dispose(savedRef.current);
      if (managerRef.current === manager) {
        managerRef.current = null;
      }
    };
  }, []);

  if (profile && !initialized) {
    setFullName(profile.fullName);
    setSchoolId(profile.schoolId ?? '');
    setInitialized(true);
  }

  const latestAvatarItem = uploadItems[uploadItems.length - 1];
  const isUploadingAvatar =
    !!latestAvatarItem &&
    ['PREPARING', 'UPLOADING', 'CONFIRMING', 'PROCESSING'].includes(latestAvatarItem.stage);
  const isAvatarFailed =
    !!latestAvatarItem &&
    (latestAvatarItem.stage === 'FAILED' || latestAvatarItem.stage === 'REJECTED');
  const readyAvatarAssetId =
    latestAvatarItem?.stage === 'READY' ? latestAvatarItem.mediaAssetId : undefined;

  const previewUrl = latestAvatarItem?.previewUrl || profile?.avatarUrl || null;

  const handleSelectAvatar = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !managerRef.current) return;

    if (!file.type.startsWith('image/')) {
      setFormError('Chỉ hỗ trợ định dạng ảnh (JPG, PNG, WebP).');
      return;
    }

    setFormError(null);
    // Hủy ảnh cũ chưa lưu nếu user chọn ảnh khác
    for (const prev of uploadItems) {
      void managerRef.current.removeItem(prev.localId);
    }
    const errors = managerRef.current.addFiles([file]);
    if (errors.length > 0) {
      setFormError(errors.join(' '));
    }
  };

  const { mutate: save, isPending } = useMutation({
    mutationFn: () =>
      accountApi.updateMyProfile({
        fullName: fullName.trim(),
        schoolId: schoolId || null,
        avatarMediaAssetId: readyAvatarAssetId ?? null,
      }),
    onSuccess: (updated) => {
      savedRef.current = true;
      queryClient.setQueryData(['my-profile'], updated);
      void queryClient.invalidateQueries({ queryKey: ['profile', updated.id] });
      void queryClient.invalidateQueries({ queryKey: ['myPeers'] });

      if (authUser) {
        setAuth(useAuthStore.getState().accessToken!, {
          ...authUser,
          fullName: updated.fullName,
          avatarUrl: updated.avatarUrl,
          schoolName: updated.schoolName,
        });
      }
      navigate(`/users/${authUser?.id}`);
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Cập nhật thất bại. Vui lòng thử lại.';
      setFormError(msg);
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (fullName.trim().length < 2 || isUploadingAvatar) return;
    if (isAvatarFailed) {
      setFormError('Ảnh đại diện gặp lỗi. Vui lòng chọn ảnh khác.');
      return;
    }
    setFormError(null);
    save();
  };

  if (isLoading || !profile) {
    return (
      <div className="max-w-lg mx-auto px-4 py-8 space-y-4">
        <Skeleton className="h-6 w-32" />
        <Skeleton className="h-64 rounded-2xl" />
      </div>
    );
  }

  return (
    <div className="flex-1 max-w-lg mx-auto w-full px-4 sm:px-6 py-6 font-sans space-y-4">
      {/* Breadcrumb */}
      <div className="flex items-center gap-2 text-xs text-slate-500 pb-2 border-b border-slate-200/80">
        <Link
          to={`/users/${authUser?.id}`}
          className="flex items-center gap-1 font-semibold text-slate-700 hover:text-orange-600 transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          <span>Hồ sơ</span>
        </Link>
        <span>/</span>
        <span className="text-slate-700 font-medium">Chỉnh sửa</span>
      </div>

      <form
        onSubmit={handleSubmit}
        className="bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 shadow-xs space-y-5"
      >
        {formError && (
          <div
            role="alert"
            className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs flex items-start gap-2"
          >
            <AlertCircle className="w-4 h-4 flex-shrink-0 mt-0.5" />
            <span>{formError}</span>
          </div>
        )}

        {/* Avatar upload qua pipeline Media hiện có */}
        <div className="flex flex-col items-center gap-2.5">
          <div className="relative">
            <div className="w-24 h-24 rounded-full border-2 border-slate-200 bg-slate-100 overflow-hidden flex items-center justify-center shadow-xs">
              {previewUrl ? (
                <img src={previewUrl} alt="Ảnh đại diện" className="w-full h-full object-cover" />
              ) : (
                <UserIcon className="w-9 h-9 text-slate-300" />
              )}
              {isUploadingAvatar && (
                <div className="absolute inset-0 rounded-full bg-slate-900/45 flex items-center justify-center text-white">
                  <Loader2 className="w-5 h-5 animate-spin" />
                </div>
              )}
            </div>

            <button
              type="button"
              disabled={isUploadingAvatar}
              onClick={() => fileInputRef.current?.click()}
              aria-label="Đổi ảnh đại diện"
              className="absolute bottom-0 right-0 p-2 rounded-full bg-orange-500 hover:bg-orange-600 text-white shadow-md transition-colors cursor-pointer disabled:opacity-50"
            >
              <Camera className="w-3.5 h-3.5" />
            </button>

            <input
              ref={fileInputRef}
              type="file"
              accept="image/jpeg,image/png,image/webp"
              onChange={handleSelectAvatar}
              className="hidden"
            />
          </div>

          {isUploadingAvatar && (
            <span className="text-xs font-medium text-orange-600">
              {latestAvatarItem?.stage === 'UPLOADING'
                ? `Đang tải ảnh (${Math.round((latestAvatarItem.progress ?? 0) * 100)}%)...`
                : 'Đang tải ảnh...'}
            </span>
          )}
          {readyAvatarAssetId && (
            <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-600">
              <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Ảnh mới sẵn sàng</span>
            </span>
          )}
          {isAvatarFailed && (
            <span className="text-xs text-rose-600">
              Không thể tải ảnh này. Vui lòng chọn ảnh khác.
            </span>
          )}
        </div>

        {/* Tên hiển thị */}
        <div>
          <label className="block text-xs font-semibold text-slate-700 mb-1.5">
            Tên hiển thị <span className="text-rose-500">*</span>
          </label>
          <input
            type="text"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            minLength={2}
            maxLength={100}
            required
            className="min-h-11 w-full rounded-lg border border-slate-200 px-3.5 py-2.5 text-base sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-colors focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15"
            placeholder="Tên của bạn"
          />
        </div>

        {/* Trường đại học */}
        <div>
          <label className="block text-xs font-semibold text-slate-700 mb-1.5">Trường</label>
          <select
            value={schoolId}
            onChange={(e) => setSchoolId(e.target.value)}
            className="min-h-11 w-full cursor-pointer rounded-lg border border-slate-200 bg-white px-3.5 py-2.5 text-base sm:text-sm text-slate-900 outline-none transition-colors focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15"
          >
            <option value="">Chưa chọn trường</option>
            {schools.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>

        {/* Email (chỉ đọc) */}
        <div>
          <label className="block text-xs font-semibold text-slate-700 mb-1.5">Email</label>
          <input
            type="email"
            value={profile.email}
            readOnly
            className="w-full border border-slate-100 bg-slate-50 rounded-xl px-3.5 py-2.5 text-sm text-slate-400 outline-none cursor-not-allowed"
          />
        </div>

        {/* Nút hành động */}
        <div className="flex gap-3 pt-2">
          <Link
            to={`/users/${authUser?.id}`}
            className="flex-1 py-2.5 text-center text-xs font-semibold border border-slate-200 rounded-xl text-slate-700 hover:bg-slate-50 transition-colors"
          >
            Hủy
          </Link>
          <button
            type="submit"
            disabled={isPending || isUploadingAvatar || fullName.trim().length < 2}
            className="flex-1 py-2.5 text-xs font-semibold bg-orange-500 text-white rounded-xl hover:bg-orange-600 disabled:opacity-50 disabled:cursor-not-allowed transition-colors flex items-center justify-center gap-2 cursor-pointer"
          >
            {isPending ? (
              <>
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
                <span>Đang lưu...</span>
              </>
            ) : (
              <>
                <Save className="w-3.5 h-3.5" />
                <span>Lưu thay đổi</span>
              </>
            )}
          </button>
        </div>
      </form>
    </div>
  );
}
