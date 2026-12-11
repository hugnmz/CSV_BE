import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, RefreshCw, Save, X } from 'lucide-react';
import { listingApi } from '../../api/listingApi';
import type { MarketPostDetail } from '../../types/listing.types';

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

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, onClose]);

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
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể cập nhật tin đăng.';
      setErrorMsg(msg);
      setIsVersionConflict(msg.includes('BR-08') || msg.toLowerCase().includes('tải lại'));
    },
  });

  if (!isOpen) return null;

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
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Chỉnh sửa tin đăng"
      onClick={onClose}
      className="fixed inset-0 z-50 bg-slate-900/50 backdrop-blur-xs flex items-center justify-center p-4"
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-lg bg-white rounded-2xl border border-slate-200 shadow-xl overflow-hidden"
      >
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-100">
          <h2 className="text-sm font-bold text-slate-900">Chỉnh sửa tin đăng</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng"
            className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 hover:bg-slate-100 cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-5 space-y-4 max-h-[80vh] overflow-y-auto">
          {errorMsg && (
            <div
              role="alert"
              className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs flex items-start justify-between gap-2"
            >
              <div className="flex items-start gap-2">
                <AlertCircle className="w-4 h-4 flex-shrink-0 mt-0.5" />
                <span>{errorMsg}</span>
              </div>
              {isVersionConflict && (
                <button
                  type="button"
                  onClick={() => {
                    void queryClient.invalidateQueries({ queryKey: ['listing-detail', post.id] });
                    onClose();
                  }}
                  className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-white border border-rose-200 text-rose-700 font-semibold flex-shrink-0 cursor-pointer"
                >
                  <RefreshCw className="w-3 h-3" />
                  <span>Tải lại</span>
                </button>
              )}
            </div>
          )}

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">Tiêu đề</label>
            <input
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              required
              maxLength={255}
              className="w-full border border-slate-200 focus:border-orange-400 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3.5 py-2 text-sm text-slate-900 outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">
              Giá mong muốn (VNĐ)
            </label>
            <input
              type="number"
              min={0}
              step={1000}
              value={price}
              onChange={(e) => setPrice(Number(e.target.value))}
              className="w-full border border-slate-200 focus:border-orange-400 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3.5 py-2 text-sm text-slate-900 outline-none"
            />
          </div>

          {post.category?.isTextbook && (
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5 p-3 rounded-xl bg-orange-50/50 border border-orange-200/60">
              <div>
                <label className="block text-[11px] font-semibold text-slate-600 mb-1">Mã môn</label>
                <input
                  type="text"
                  value={courseCode}
                  onChange={(e) => setCourseCode(e.target.value)}
                  placeholder="IT3011"
                  className="w-full bg-white border border-slate-200 rounded-lg px-2.5 py-1.5 text-xs outline-none focus:border-orange-400"
                />
              </div>
              <div>
                <label className="block text-[11px] font-semibold text-slate-600 mb-1">Giảng viên</label>
                <input
                  type="text"
                  value={lecturerName}
                  onChange={(e) => setLecturerName(e.target.value)}
                  className="w-full bg-white border border-slate-200 rounded-lg px-2.5 py-1.5 text-xs outline-none focus:border-orange-400"
                />
              </div>
              <div>
                <label className="block text-[11px] font-semibold text-slate-600 mb-1">Phiên bản</label>
                <input
                  type="text"
                  value={edition}
                  onChange={(e) => setEdition(e.target.value)}
                  className="w-full bg-white border border-slate-200 rounded-lg px-2.5 py-1.5 text-xs outline-none focus:border-orange-400"
                />
              </div>
            </div>
          )}

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1.5">Mô tả</label>
            <textarea
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              required
              rows={4}
              className="w-full border border-slate-200 focus:border-orange-400 focus:ring-2 focus:ring-orange-500/10 rounded-xl px-3.5 py-2 text-sm text-slate-900 outline-none resize-y"
            />
          </div>

          <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 rounded-xl border border-slate-200 text-xs font-semibold text-slate-600 hover:bg-slate-50 cursor-pointer"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={updateMutation.isPending}
              className="px-4 py-2 rounded-xl bg-orange-500 hover:bg-orange-600 text-white text-xs font-semibold flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
            >
              {updateMutation.isPending ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Save className="w-3.5 h-3.5" />
              )}
              <span>Lưu thay đổi</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
