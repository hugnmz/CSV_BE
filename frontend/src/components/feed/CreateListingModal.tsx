import { useEffect, useMemo, useRef, useState } from 'react';
import { AlertCircle, Check, Loader2, X } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { listingApi } from '../../api/listingApi';
import { categoryApi } from '../../api/categoryApi';
import { MediaUploadManager } from '../../service/media/MediaUploadManager';
import type { MediaUploadItem } from '../../types/media.types';
import MediaDropzoneUploader from '../media/MediaDropzoneUploader';

interface CreateListingModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
}

export default function CreateListingModal({ isOpen, onClose, onSuccess }: CreateListingModalProps) {
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [price, setPrice] = useState<number>(0);
  const [isWanted, setIsWanted] = useState(false);
  const [selectedCategoryId, setSelectedCategoryId] = useState<string>('');
  const [courseCode, setCourseCode] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [uploadItems, setUploadItems] = useState<MediaUploadItem[]>([]);

  const managerRef = useRef<MediaUploadManager | null>(null);
  const submittedRef = useRef(false);
  const errorBannerRef = useRef<HTMLDivElement>(null);

  // Nạp danh mục thực tế từ backend
  const { data: rawCategories = [] } = useQuery({
    queryKey: ['categories'],
    queryFn: categoryApi.getAll,
    enabled: isOpen,
  });

  // Khởi tạo phiên MediaUploadManager gắn với vòng đời mở/đóng modal
  useEffect(() => {
    if (!isOpen) return;
    submittedRef.current = false;
    const manager = new MediaUploadManager('LISTING');
    managerRef.current = manager;
    const unsub = manager.subscribe(setUploadItems);

    return () => {
      unsub();
      // Đóng form mà chưa đăng bài thành công -> hủy toàn bộ media chưa binding trên server
      manager.dispose(submittedRef.current);
      if (managerRef.current === manager) {
        managerRef.current = null;
      }
    };
  }, [isOpen]);

  // Hỗ trợ nhấn Escape để đóng modal thuận tiện
  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !isSubmitting) {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, isSubmitting, onClose]);

  // Chọn category object đang active
  const activeCategory = useMemo(() => {
    return rawCategories.find((c) => c.id === selectedCategoryId) || rawCategories[0];
  }, [rawCategories, selectedCategoryId]);

  if (!isOpen) return null;

  const pendingUploadCount = uploadItems.filter((item) =>
    ['PREPARING', 'UPLOADING', 'CONFIRMING', 'PROCESSING'].includes(item.stage),
  ).length;
  const failedUploadCount = uploadItems.filter((item) =>
    item.stage === 'FAILED' || item.stage === 'REJECTED',
  ).length;

  const showError = (msg: string) => {
    setErrorMsg(msg);
    requestAnimationFrame(() => errorBannerRef.current?.focus());
  };

  const handleAddFiles = (files: FileList | File[]) => {
    setErrorMsg(null);
    const errors = managerRef.current?.addFiles(files) ?? [];
    if (errors.length > 0) {
      showError(errors.join(' '));
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !description.trim()) {
      showError('Vui lòng điền đầy đủ tiêu đề và mô tả!');
      return;
    }

    const catId = selectedCategoryId || (rawCategories[0]?.id ?? 'c1000000-0000-0000-0000-000000000001');

    if (activeCategory?.isTextbook && !courseCode.trim()) {
      showError('Danh mục Giáo trình yêu cầu nhập Mã môn học (ví dụ: IT3011, MI1111)!');
      return;
    }

    // Mọi tệp đính kèm phải đạt READY trước khi tạo bài (mục 1.2 đặc tả)
    if (pendingUploadCount > 0) {
      showError(`Còn ${pendingUploadCount} tệp đang tải lên hoặc kiểm dịch. Vui lòng đợi hoàn tất trước khi đăng tin.`);
      return;
    }
    if (failedUploadCount > 0) {
      showError('Có tệp bị lỗi hoặc bị từ chối. Vui lòng thử lại hoặc xóa tệp lỗi trước khi đăng tin.');
      return;
    }

    const mediaAssetIds = uploadItems
      .filter((item) => item.stage === 'READY' && item.mediaAssetId)
      .map((item) => item.mediaAssetId as string);

    setIsSubmitting(true);
    setErrorMsg(null);
    try {
      await listingApi.createListing({
        title: title.trim(),
        description: description.trim(),
        price: isWanted ? 0 : Number(price),
        categoryId: catId,
        schoolId: 'a1000000-0000-0000-0000-000000000001',
        mediaAssetIds: mediaAssetIds.length > 0 ? mediaAssetIds : undefined,
        textbookDetail: activeCategory?.isTextbook && courseCode ? { courseCode: courseCode.trim() } : undefined,
      });

      // Đánh dấu đã đăng thành công để dispose() KHÔNG hủy session/media đã gắn vào bài
      submittedRef.current = true;
      setTitle('');
      setDescription('');
      setPrice(0);
      setCourseCode('');
      onSuccess();
      onClose();
    } catch (err: unknown) {
      // Giữ nguyên form và hiển thị thông báo lỗi rõ ràng (không âm thầm đóng form như trước)
      const serverMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (err instanceof Error ? err.message : null) ||
        'Không thể tạo tin đăng lúc này. Vui lòng kiểm tra lại thông tin và thử lại.';
      showError(serverMsg);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="create-listing-title"
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/45 backdrop-blur-xs font-sans"
    >
      <div className="relative w-full max-w-xl max-h-[92vh] overflow-y-auto bg-white rounded-3xl border border-slate-200/80 p-6 sm:p-7 shadow-xl animate-in fade-in zoom-in-95 duration-150">
        {/* Nút đóng */}
        <button
          type="button"
          onClick={onClose}
          disabled={isSubmitting}
          aria-label="Đóng hộp thoại đăng tin"
          className="absolute top-5 right-5 p-1.5 text-slate-400 hover:text-slate-700 hover:bg-slate-100 rounded-full transition-colors cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500 disabled:opacity-40"
        >
          <X aria-hidden="true" className="w-5 h-5" />
        </button>

        <h3
          id="create-listing-title"
          className="text-base font-bold uppercase tracking-wider text-slate-900 border-b border-slate-100 pb-3 mb-4"
        >
          GHI CHÉP ĐĂNG TIN MỚI
        </h3>

        {errorMsg && (
          <div
            ref={errorBannerRef}
            tabIndex={-1}
            role="alert"
            className="mb-4 p-3 bg-rose-50 border border-rose-200 text-rose-700 text-xs rounded-xl flex items-start gap-2 outline-none focus:ring-2 focus:ring-rose-400"
          >
            <AlertCircle aria-hidden="true" className="w-4 h-4 flex-shrink-0 mt-0.5" />
            <span>{errorMsg}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4 text-xs">
          {/* LOẠI TIN */}
          <div className="flex items-center gap-4 py-1">
            <label className="flex items-center gap-2 cursor-pointer font-semibold text-slate-700">
              <input
                type="radio"
                name="type"
                checked={!isWanted}
                onChange={() => setIsWanted(false)}
                className="w-4 h-4 text-orange-500 accent-orange-500 border-slate-300"
              />
              <span>Bán / Trao đổi đồ cũ</span>
            </label>
            <label className="flex items-center gap-2 cursor-pointer font-semibold text-slate-700">
              <input
                type="radio"
                name="type"
                checked={isWanted}
                onChange={() => setIsWanted(true)}
                className="w-4 h-4 text-orange-500 accent-orange-500 border-slate-300"
              />
              <span>Cần mua / Tìm đồ</span>
            </label>
          </div>

          {/* CHỌN DANH MỤC */}
          <div>
            <label htmlFor="listing-category" className="block font-semibold text-slate-700 mb-1.5 uppercase">
              Danh mục mặt hàng *
            </label>
            <select
              id="listing-category"
              value={selectedCategoryId || rawCategories[0]?.id || ''}
              onChange={(e) => setSelectedCategoryId(e.target.value)}
              className="w-full bg-slate-50/70 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15 rounded-xl px-3.5 py-2 text-xs sm:text-sm text-slate-900 outline-none transition-all cursor-pointer"
            >
              {rawCategories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name} {c.isTextbook ? '(Giáo trình)' : ''}
                </option>
              ))}
            </select>
          </div>

          {/* TIÊU ĐỀ */}
          <div>
            <label htmlFor="listing-title" className="block font-semibold text-slate-700 mb-1.5 uppercase">
              Tiêu đề tin đăng *
            </label>
            <input
              id="listing-title"
              type="text"
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="VD: Giáo trình Giải tích 1 (Bản chuẩn KHTN)..."
              className="w-full bg-slate-50/70 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15 rounded-xl px-3.5 py-2 text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-all"
            />
          </div>

          {/* GIÁ TIỀN & MÃ MÔN HỌC */}
          <div className={`grid ${activeCategory?.isTextbook ? 'grid-cols-2' : 'grid-cols-1'} gap-3`}>
            <div>
              <label htmlFor="listing-price" className="block font-semibold text-slate-700 mb-1.5 uppercase">
                {isWanted ? 'Ngân sách' : 'Giá thanh lý (VNĐ) *'}
              </label>
              <input
                id="listing-price"
                type="number"
                min={0}
                disabled={isWanted}
                value={isWanted ? 0 : price}
                onChange={(e) => setPrice(Number(e.target.value))}
                placeholder={isWanted ? 'Thỏa thuận' : '50000'}
                className="w-full bg-slate-50/70 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15 rounded-xl px-3.5 py-2 text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-all disabled:bg-slate-100 disabled:text-slate-400"
              />
            </div>
            {activeCategory?.isTextbook && (
              <div>
                <label htmlFor="listing-course" className="block font-semibold text-slate-700 mb-1.5 uppercase">
                  Mã môn học *
                </label>
                <input
                  id="listing-course"
                  type="text"
                  required
                  value={courseCode}
                  onChange={(e) => setCourseCode(e.target.value)}
                  placeholder="VD: IT3011"
                  className="w-full bg-slate-50/70 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15 rounded-xl px-3.5 py-2 text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-all"
                />
              </div>
            )}
          </div>

          {/* MÔ TẢ CHI TIẾT */}
          <div>
            <label htmlFor="listing-desc" className="block font-semibold text-slate-700 mb-1.5 uppercase">
              Mô tả chi tiết *
            </label>
            <textarea
              id="listing-desc"
              required
              rows={3}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Ghi chú thêm về sách/đồ dùng, địa điểm giao dịch trực tiếp..."
              className="w-full bg-slate-50/70 border border-slate-200 focus:bg-white focus:border-orange-500 focus:ring-2 focus:ring-orange-500/15 rounded-xl p-3 text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-all"
            />
          </div>

          {/* UPLOAD MEDIA / FILE (DIRECT TO MINIO + KIỂM DỊCH) */}
          <MediaDropzoneUploader
            items={uploadItems}
            disabled={isSubmitting}
            onAddFiles={handleAddFiles}
            onRemove={(localId) => managerRef.current?.removeItem(localId)}
            onRetry={(localId) => managerRef.current?.retryItem(localId)}
            onMove={(localId, dir) => managerRef.current?.moveItem(localId, dir)}
          />

          {/* NÚT THỰC THI */}
          <div className="flex items-center justify-end gap-3 pt-4 border-t border-slate-100">
            <button
              type="button"
              disabled={isSubmitting}
              onClick={onClose}
              className="px-4 py-2 border border-slate-200 hover:bg-slate-50 text-slate-600 rounded-xl text-xs font-semibold uppercase tracking-wider cursor-pointer transition-colors focus-visible:outline-2 focus-visible:outline-orange-500 disabled:opacity-50"
            >
              Hủy bỏ
            </button>
            <button
              type="submit"
              disabled={isSubmitting || pendingUploadCount > 0 || failedUploadCount > 0}
              className="px-5 py-2 bg-orange-500 hover:bg-orange-600 text-white text-xs font-semibold uppercase tracking-wider rounded-xl shadow-xs cursor-pointer flex items-center gap-1.5 transition-all focus-visible:outline-2 focus-visible:outline-orange-500 disabled:opacity-50 disabled:cursor-not-allowed"
            >
              {isSubmitting || pendingUploadCount > 0 ? (
                <Loader2 aria-hidden="true" className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Check aria-hidden="true" className="w-3.5 h-3.5" />
              )}
              <span>
                {isSubmitting
                  ? 'ĐANG NIÊM YẾT...'
                  : pendingUploadCount > 0
                    ? `ĐANG XỬ LÝ ${pendingUploadCount} TỆP...`
                    : 'NIÊM YẾT TIN ĐĂNG'}
              </span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
