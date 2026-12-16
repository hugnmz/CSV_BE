import { useEffect, useMemo, useRef, useState } from 'react';
import { AlertCircle, Check, Loader2 } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { listingApi } from '../../api/listingApi';
import { categoryApi } from '../../api/categoryApi';
import { MediaUploadManager } from '../../service/media/MediaUploadManager';
import type { MediaUploadItem } from '../../types/media.types';
import MediaDropzoneUploader from '../media/MediaDropzoneUploader';
import {
  Button,
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  Input,
  Select,
  Textarea,
} from '../ui';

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

  const { data: rawCategories = [] } = useQuery({
    queryKey: ['categories'],
    queryFn: categoryApi.getAll,
    enabled: isOpen,
  });

  useEffect(() => {
    if (!isOpen) return;
    submittedRef.current = false;
    const manager = new MediaUploadManager('LISTING');
    managerRef.current = manager;
    const unsub = manager.subscribe(setUploadItems);

    return () => {
      unsub();
      manager.dispose(submittedRef.current);
      if (managerRef.current === manager) {
        managerRef.current = null;
      }
    };
  }, [isOpen]);

  const activeCategory = useMemo(() => {
    return rawCategories.find((c) => c.id === selectedCategoryId) || rawCategories[0];
  }, [rawCategories, selectedCategoryId]);

  const pendingUploadCount = uploadItems.filter((item) =>
    ['PREPARING', 'UPLOADING', 'CONFIRMING', 'PROCESSING'].includes(item.stage),
  ).length;
  const failedUploadCount = uploadItems.filter(
    (item) => item.stage === 'FAILED' || item.stage === 'REJECTED',
  ).length;

  const showError = (msg: string) => {
    setErrorMsg(msg);
    requestAnimationFrame(() => errorBannerRef.current?.focus());
  };

  const handleAddFiles = (files: FileList | File[]) => {
    setErrorMsg(null);
    const errors = managerRef.current?.addFiles(files) ?? [];
    if (errors.length > 0) {
      showError('Một số tệp không hợp lệ hoặc vượt quá giới hạn cho phép.');
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !description.trim()) {
      showError('Vui lòng nhập đầy đủ tiêu đề và mô tả.');
      return;
    }

    const catId = selectedCategoryId || (rawCategories[0]?.id ?? 'c1000000-0000-0000-0000-000000000001');

    if (activeCategory?.isTextbook && !courseCode.trim()) {
      showError('Vui lòng nhập mã môn học cho giáo trình.');
      return;
    }

    if (pendingUploadCount > 0) {
      showError('Vui lòng đợi tải tệp hoàn tất trước khi đăng tin.');
      return;
    }
    if (failedUploadCount > 0) {
      showError('Vui lòng thử lại hoặc xóa tệp lỗi trước khi đăng tin.');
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

      submittedRef.current = true;
      setTitle('');
      setDescription('');
      setPrice(0);
      setCourseCode('');
      onSuccess();
      onClose();
    } catch {
      showError('Không thể đăng tin lúc này. Vui lòng thử lại.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog
      open={isOpen}
      onOpenChange={(open) => {
        if (!open && !isSubmitting) onClose();
      }}
    >
      <DialogContent className="max-w-xl p-0">
        <DialogHeader>
          <DialogTitle>Đăng tin mới</DialogTitle>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="space-y-4 p-5 sm:p-6">
          {errorMsg && (
            <div
              ref={errorBannerRef}
              tabIndex={-1}
              role="alert"
              className="flex items-start gap-2 rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700 outline-none"
            >
              <AlertCircle aria-hidden="true" className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{errorMsg}</span>
            </div>
          )}

          {/* Loại tin */}
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setIsWanted(false)}
              className={`min-h-10 rounded-lg border px-3 text-sm font-semibold transition-colors ${
                !isWanted
                  ? 'border-orange-500 bg-orange-50 text-orange-700'
                  : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
              }`}
            >
              Cần bán / Trao đổi
            </button>
            <button
              type="button"
              onClick={() => setIsWanted(true)}
              className={`min-h-10 rounded-lg border px-3 text-sm font-semibold transition-colors ${
                isWanted
                  ? 'border-orange-500 bg-orange-50 text-orange-700'
                  : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
              }`}
            >
              Cần mua / Tìm đồ
            </button>
          </div>

          {/* Danh mục */}
          <div className="space-y-1.5">
            <label htmlFor="listing-category" className="block text-sm font-semibold text-slate-700">
              Danh mục <span className="text-rose-500">*</span>
            </label>
            <Select
              id="listing-category"
              value={selectedCategoryId || rawCategories[0]?.id || ''}
              onChange={(e) => setSelectedCategoryId(e.target.value)}
            >
              {rawCategories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name} {c.isTextbook ? '(Giáo trình)' : ''}
                </option>
              ))}
            </Select>
          </div>

          {/* Tiêu đề */}
          <div className="space-y-1.5">
            <label htmlFor="listing-title" className="block text-sm font-semibold text-slate-700">
              Tiêu đề <span className="text-rose-500">*</span>
            </label>
            <Input
              id="listing-title"
              type="text"
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="Ví dụ: Giáo trình Giải tích 1"
            />
          </div>

          {/* Giá & Mã môn học */}
          <div className={`grid grid-cols-1 gap-3 ${activeCategory?.isTextbook ? 'sm:grid-cols-2' : ''}`}>
            <div className="space-y-1.5">
              <label htmlFor="listing-price" className="block text-sm font-semibold text-slate-700">
                {isWanted ? 'Ngân sách' : 'Giá bán (VNĐ)'} {!isWanted && <span className="text-rose-500">*</span>}
              </label>
              <Input
                id="listing-price"
                type="number"
                min={0}
                disabled={isWanted}
                value={isWanted ? 0 : price}
                onChange={(e) => setPrice(Number(e.target.value))}
                placeholder={isWanted ? 'Thỏa thuận' : '50000'}
              />
            </div>

            {activeCategory?.isTextbook && (
              <div className="space-y-1.5">
                <label htmlFor="listing-course" className="block text-sm font-semibold text-slate-700">
                  Mã môn học <span className="text-rose-500">*</span>
                </label>
                <Input
                  id="listing-course"
                  type="text"
                  required
                  value={courseCode}
                  onChange={(e) => setCourseCode(e.target.value)}
                  placeholder="Ví dụ: IT3011"
                />
              </div>
            )}
          </div>

          {/* Mô tả */}
          <div className="space-y-1.5">
            <label htmlFor="listing-desc" className="block text-sm font-semibold text-slate-700">
              Mô tả <span className="text-rose-500">*</span>
            </label>
            <Textarea
              id="listing-desc"
              required
              rows={3}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Tình trạng món đồ, khu vực giao dịch thuận tiện..."
            />
          </div>

          {/* Tệp đính kèm */}
          <MediaDropzoneUploader
            items={uploadItems}
            disabled={isSubmitting}
            onAddFiles={handleAddFiles}
            onRemove={(localId) => managerRef.current?.removeItem(localId)}
            onRetry={(localId) => managerRef.current?.retryItem(localId)}
            onMove={(localId, dir) => managerRef.current?.moveItem(localId, dir)}
          />

          {/* Nút hành động */}
          <div className="flex items-center justify-end gap-2.5 border-t border-slate-100 pt-4">
            <Button variant="outline" disabled={isSubmitting} onClick={onClose}>
              Hủy
            </Button>
            <Button
              type="submit"
              disabled={isSubmitting || pendingUploadCount > 0 || failedUploadCount > 0}
            >
              {isSubmitting || pendingUploadCount > 0 ? (
                <Loader2 aria-hidden="true" className="h-4 w-4 animate-spin" />
              ) : (
                <Check aria-hidden="true" className="h-4 w-4" />
              )}
              <span>
                {isSubmitting
                  ? 'Đang đăng...'
                  : pendingUploadCount > 0
                    ? 'Đang tải tệp...'
                    : 'Đăng tin'}
              </span>
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
