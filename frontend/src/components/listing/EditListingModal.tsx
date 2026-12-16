import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, RefreshCw, Save } from 'lucide-react';
import { listingApi } from '../../api/listingApi';
import type { MarketPostDetail } from '../../types/listing.types';
import {
  Button,
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  Input,
  Textarea,
} from '../ui';

interface EditListingModalProps {
  isOpen: boolean;
  post: MarketPostDetail;
  onClose: () => void;
}

export default function EditListingModal({ isOpen, post, onClose }: EditListingModalProps) {
  const queryClient = useQueryClient();
  const [title, setTitle] = useState(post.title);
  const [description, setDescription] = useState(post.description);
  const [price, setPrice] = useState<number>(post.price);
  const [courseCode, setCourseCode] = useState(post.textbookDetail?.courseCode ?? '');
  const [lecturerName, setLecturerName] = useState(post.textbookDetail?.lecturerName ?? '');
  const [edition, setEdition] = useState(post.textbookDetail?.edition ?? '');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isVersionConflict, setIsVersionConflict] = useState(false);

  const updateMutation = useMutation({
    mutationFn: () =>
      listingApi.updateListing(post.id, {
        title: title.trim(),
        description: description.trim(),
        price: Math.max(0, Number(price) || 0),
        version: post.version,
        locationId: post.location?.id ?? null,
        textbookDetail: post.category?.isTextbook
          ? {
              courseCode: courseCode.trim() || undefined,
              lecturerName: lecturerName.trim() || undefined,
              edition: edition.trim() || undefined,
            }
          : undefined,
      }),
    onSuccess: (updated) => {
      queryClient.setQueryData(['listing-detail', post.id], updated);
      void queryClient.invalidateQueries({ queryKey: ['listings'] });
      void queryClient.invalidateQueries({ queryKey: ['seller-listings'] });
      onClose();
    },
    onError: (err: unknown) => {
      const raw =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? '';
      const conflict = raw.includes('BR-08') || raw.toLowerCase().includes('tải lại');
      setIsVersionConflict(conflict);
      setErrorMsg(
        conflict
          ? 'Tin đăng vừa được cập nhật ở nơi khác. Vui lòng tải lại trước khi lưu.'
          : 'Không thể cập nhật tin đăng lúc này. Vui lòng thử lại.',
      );
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !description.trim()) {
      setErrorMsg('Vui lòng nhập tiêu đề và mô tả.');
      return;
    }
    setErrorMsg(null);
    updateMutation.mutate();
  };

  return (
    <Dialog
      open={isOpen}
      onOpenChange={(open) => {
        if (!open && !updateMutation.isPending) onClose();
      }}
    >
      <DialogContent className="max-w-lg p-0">
        <DialogHeader>
          <DialogTitle>Chỉnh sửa tin đăng</DialogTitle>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="space-y-4 p-5 sm:p-6">
          {errorMsg && (
            <div
              role="alert"
              className="flex items-start justify-between gap-2 rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700"
            >
              <div className="flex items-start gap-2">
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{errorMsg}</span>
              </div>
              {isVersionConflict && (
                <button
                  type="button"
                  onClick={() => {
                    void queryClient.invalidateQueries({ queryKey: ['listing-detail', post.id] });
                    onClose();
                  }}
                  className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-rose-200 bg-white px-2.5 py-1 font-semibold text-rose-700"
                >
                  <RefreshCw className="h-3 w-3" aria-hidden="true" />
                  <span>Tải lại</span>
                </button>
              )}
            </div>
          )}

          <div className="space-y-1.5">
            <label htmlFor="edit-title" className="block text-sm font-semibold text-slate-700">
              Tiêu đề <span className="text-rose-500">*</span>
            </label>
            <Input
              id="edit-title"
              type="text"
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="edit-price" className="block text-sm font-semibold text-slate-700">
              Giá bán (VNĐ)
            </label>
            <Input
              id="edit-price"
              type="number"
              min={0}
              value={price}
              onChange={(e) => setPrice(Number(e.target.value))}
            />
          </div>

          {post.category?.isTextbook && (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <div className="space-y-1.5">
                <label htmlFor="edit-course" className="block text-xs font-semibold text-slate-700">
                  Mã môn học
                </label>
                <Input
                  id="edit-course"
                  type="text"
                  value={courseCode}
                  onChange={(e) => setCourseCode(e.target.value)}
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="edit-lecturer" className="block text-xs font-semibold text-slate-700">
                  Giảng viên
                </label>
                <Input
                  id="edit-lecturer"
                  type="text"
                  value={lecturerName}
                  onChange={(e) => setLecturerName(e.target.value)}
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="edit-edition" className="block text-xs font-semibold text-slate-700">
                  Tái bản
                </label>
                <Input
                  id="edit-edition"
                  type="text"
                  value={edition}
                  onChange={(e) => setEdition(e.target.value)}
                />
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <label htmlFor="edit-desc" className="block text-sm font-semibold text-slate-700">
              Mô tả <span className="text-rose-500">*</span>
            </label>
            <Textarea
              id="edit-desc"
              required
              rows={4}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>

          <div className="flex items-center justify-end gap-2.5 border-t border-slate-100 pt-4">
            <Button variant="outline" disabled={updateMutation.isPending} onClick={onClose}>
              Hủy
            </Button>
            <Button type="submit" disabled={updateMutation.isPending}>
              {updateMutation.isPending ? (
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              ) : (
                <Save className="h-4 w-4" aria-hidden="true" />
              )}
              <span>{updateMutation.isPending ? 'Đang lưu...' : 'Lưu thay đổi'}</span>
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
