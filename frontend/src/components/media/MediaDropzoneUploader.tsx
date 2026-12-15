import { useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowDown,
  ArrowUp,
  CheckCircle2,
  FileText,
  Film,
  Image as ImageIcon,
  Loader2,
  RefreshCw,
  ShieldCheck,
  UploadCloud,
  X,
} from 'lucide-react';
import {
  formatByteSize,
  MAX_LISTING_MEDIA_COUNT,
  type LocalUploadStage,
  type MediaUploadItem,
} from '../../types/media.types';
import CircularUploadProgress from './CircularUploadProgress';

interface MediaDropzoneUploaderProps {
  items: MediaUploadItem[];
  maxCount?: number;
  onAddFiles: (files: FileList | File[]) => void;
  onRemove: (localId: string) => void;
  onRetry: (localId: string) => void;
  onMove: (localId: string, direction: 'up' | 'down') => void;
  disabled?: boolean;
}

const STAGE_META: Record<
  LocalUploadStage,
  { label: string; tone: string }
> = {
  PREPARING: { label: 'Đang chuẩn bị & kiểm tra tệp...', tone: 'text-slate-600' },
  UPLOADING: { label: 'Đang tải lên máy chủ lưu trữ', tone: 'text-orange-600' },
  CONFIRMING: { label: 'Đang xác nhận tệp...', tone: 'text-orange-600' },
  PROCESSING: { label: 'Đang kiểm dịch & tối ưu hóa...', tone: 'text-amber-600' },
  READY: { label: 'Sẵn sàng đính kèm', tone: 'text-emerald-600' },
  REJECTED: { label: 'Bị từ chối', tone: 'text-rose-600' },
  FAILED: { label: 'Tải lên thất bại', tone: 'text-rose-600' },
  CANCELLED: { label: 'Đã hủy', tone: 'text-slate-400' },
};

/**
 * Component chọn & kéo-thả tệp chuẩn UX/WCAG 2.2 AA:
 * - Phân tách rõ tiến trình tải lên (UPLOADING) và kiểm dịch/chuyển mã (PROCESSING).
 * - Hỗ trợ đổi thứ tự bằng nút bấm (ArrowUp/ArrowDown) song song kéo thả.
 * - Hiển thị ảnh preview, badge video hoặc file card rõ ràng, hỗ trợ thử lại từng tệp lỗi.
 */
export default function MediaDropzoneUploader({
  items,
  maxCount = MAX_LISTING_MEDIA_COUNT,
  onAddFiles,
  onRemove,
  onRetry,
  onMove,
  disabled = false,
}: MediaDropzoneUploaderProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [isDragging, setIsDragging] = useState(false);

  const remaining = Math.max(0, maxCount - items.length);
  const isFull = remaining === 0;

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);
    if (disabled || isFull) return;
    if (e.dataTransfer.files?.length) {
      onAddFiles(e.dataTransfer.files);
    }
  };

  return (
    <div className="space-y-3">
      {/* Tiêu đề mục & bộ đếm số lượng */}
      <div className="flex items-center justify-between gap-2">
        <label className="block font-semibold text-slate-700 uppercase">
          Ảnh, video hoặc tài liệu đính kèm
        </label>
        <span
          className={`text-[11px] font-semibold px-2 py-0.5 rounded-full ${
            isFull ? 'bg-orange-100 text-orange-700' : 'bg-slate-100 text-slate-600'
          }`}
        >
          {items.length}/{maxCount} tệp
        </span>
      </div>

      {/* Vùng kéo thả / chọn tệp */}
      <div
        onDragOver={(e) => {
          e.preventDefault();
          if (!disabled && !isFull) setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={handleDrop}
        className={`relative rounded-2xl border-2 border-dashed p-4 text-center transition-all ${
          isFull || disabled
            ? 'border-slate-200 bg-slate-50/60 opacity-65 cursor-not-allowed'
            : isDragging
              ? 'border-orange-500 bg-orange-50/60 scale-[1.005]'
              : 'border-slate-200 bg-slate-50/70 hover:border-orange-400 hover:bg-orange-50/30'
        }`}
      >
        <input
          ref={inputRef}
          type="file"
          multiple
          disabled={disabled || isFull}
          aria-label="Chọn ảnh, video hoặc tài liệu đính kèm"
          accept="image/jpeg,image/png,image/webp,video/mp4,video/quicktime,video/webm,.pdf,.txt,.csv,.json,.zip,.doc,.docx,.xls,.xlsx,.ppt,.pptx"
          onChange={(e) => {
            if (e.target.files?.length) onAddFiles(e.target.files);
            e.target.value = '';
          }}
          className="sr-only"
        />

        <div className="flex flex-col items-center gap-2">
          <div className="w-10 h-10 rounded-xl bg-white border border-slate-200/80 shadow-2xs flex items-center justify-center text-orange-500">
            <UploadCloud aria-hidden="true" className="w-5 h-5" />
          </div>
          <div className="space-y-0.5">
            <p className="text-xs font-semibold text-slate-800">
              {isFull ? `Đã đạt tối đa ${maxCount} tệp cho bài đăng` : 'Kéo thả tệp vào đây hoặc nhấn để chọn'}
            </p>
            <p className="text-[11px] text-slate-500">
              Ảnh tối đa 10 MiB · Video tối đa 100 MiB · Tài liệu/ZIP tối đa 20 MiB
            </p>
          </div>
          {!isFull && (
            <button
              type="button"
              disabled={disabled}
              onClick={() => inputRef.current?.click()}
              className="mt-1 inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl bg-white border border-slate-200 hover:border-orange-400 hover:text-orange-600 text-slate-700 text-xs font-semibold shadow-2xs transition-colors cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500 disabled:opacity-50"
            >
              <span>Chọn tệp từ máy</span>
            </button>
          )}
        </div>
      </div>

      {/* Danh sách tệp đã chọn kèm thanh tiến trình, trạng thái kiểm dịch & nút sắp xếp thứ tự */}
      {items.length > 0 && (
        <ul className="space-y-2" aria-label="Danh sách tệp đính kèm">
          {items.map((item, idx) => {
            const meta = STAGE_META[item.stage];
            const pct = Math.round(item.progress * 100);
            const isWorking =
              item.stage === 'PREPARING'
              || item.stage === 'UPLOADING'
              || item.stage === 'CONFIRMING'
              || item.stage === 'PROCESSING';

            return (
              <li
                key={item.localId}
                className="flex items-center gap-3 p-2.5 rounded-2xl bg-white border border-slate-200/80 shadow-2xs transition-all"
              >
                {/* Ảnh/Video preview tức thì kèm vòng xoay tiến trình phủ trực tiếp */}
                <div className="relative w-14 h-14 rounded-xl overflow-hidden bg-slate-100 border border-slate-200/70 flex-shrink-0 flex items-center justify-center">
                  {item.kind === 'IMAGE' && item.previewUrl ? (
                    <img
                      src={item.previewUrl}
                      alt={item.filename}
                      className="w-full h-full object-cover"
                    />
                  ) : item.kind === 'VIDEO' && item.previewUrl ? (
                    <video
                      src={item.previewUrl}
                      muted
                      playsInline
                      preload="metadata"
                      className="w-full h-full object-cover"
                    />
                  ) : item.kind === 'VIDEO' ? (
                    <div className="flex flex-col items-center justify-center text-indigo-600 bg-indigo-50 w-full h-full">
                      <Film aria-hidden="true" className="w-5 h-5" />
                      <span className="text-[9px] font-bold uppercase mt-0.5">Video</span>
                    </div>
                  ) : (
                    <div className="flex flex-col items-center justify-center text-slate-600 bg-slate-100 w-full h-full">
                      <FileText aria-hidden="true" className="w-5 h-5" />
                      <span className="text-[9px] font-bold uppercase mt-0.5">File</span>
                    </div>
                  )}

                  {/* Phủ mờ + vòng xoay tiến trình SVG ngay trên thumbnail khi đang tải/xử lý */}
                  {isWorking && (
                    <div className="absolute inset-0 bg-slate-900/35 flex items-center justify-center">
                      <CircularUploadProgress
                        progress={item.progress}
                        indeterminate={item.stage !== 'UPLOADING'}
                        size={36}
                        strokeWidth={3}
                        label={meta.label}
                      />
                    </div>
                  )}

                  {/* Nhãn ảnh bìa cho phần tử đầu tiên */}
                  {idx === 0 && !isWorking && (
                    <span className="absolute bottom-0 inset-x-0 bg-slate-900/75 text-white text-[9px] font-bold text-center py-0.5">
                      Bìa
                    </span>
                  )}
                </div>

                {/* Thông tin tên tệp, kích thước, trạng thái & thanh progress */}
                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <p className="text-xs font-semibold text-slate-900 truncate" title={item.filename}>
                      {item.filename}
                    </p>
                    <span className="text-[11px] text-slate-400 flex-shrink-0">
                      {formatByteSize(item.fileSize)}
                    </span>
                  </div>

                  {/* Trạng thái tách biệt giữa tải lên và kiểm dịch/xử lý */}
                  <div className="flex items-center gap-1.5 text-[11px] font-medium" role="status">
                    {item.stage === 'READY' && (
                      <CheckCircle2 aria-hidden="true" className="w-3.5 h-3.5 text-emerald-500 flex-shrink-0" />
                    )}
                    {item.stage === 'PROCESSING' && (
                      <ShieldCheck aria-hidden="true" className="w-3.5 h-3.5 text-amber-500 animate-pulse flex-shrink-0" />
                    )}
                    {(item.stage === 'PREPARING' || item.stage === 'UPLOADING' || item.stage === 'CONFIRMING') && (
                      <Loader2 aria-hidden="true" className="w-3.5 h-3.5 text-orange-500 animate-spin flex-shrink-0" />
                    )}
                    {(item.stage === 'FAILED' || item.stage === 'REJECTED') && (
                      <AlertCircle aria-hidden="true" className="w-3.5 h-3.5 text-rose-500 flex-shrink-0" />
                    )}
                    <span className={meta.tone}>
                      {item.stage === 'UPLOADING' ? `${meta.label} (${pct}%)` : meta.label}
                    </span>
                  </div>

                  {/* Thanh tiến trình trực quan */}
                  {isWorking && (
                    <div className="w-full h-1.5 rounded-full bg-slate-100 overflow-hidden">
                      <div
                        className={`h-full rounded-full transition-all duration-200 ${
                          item.stage === 'PROCESSING'
                            ? 'bg-amber-400 w-full animate-pulse'
                            : 'bg-orange-500'
                        }`}
                        style={item.stage === 'UPLOADING' ? { width: `${Math.max(5, pct)}%` } : undefined}
                      />
                    </div>
                  )}

                  {/* Chi tiết lỗi an toàn nếu thất bại hoặc bị từ chối */}
                  {item.errorMessage && (
                    <p role="alert" className="text-[11px] text-rose-600 leading-snug">
                      {item.errorMessage}
                    </p>
                  )}
                </div>

                {/* Cụm nút điều khiển: Thử lại, Sắp xếp lên/xuống (WCAG 2.2 AA), Xóa/Hủy */}
                <div className="flex items-center gap-1 flex-shrink-0">
                  {item.retryable && (
                    <button
                      type="button"
                      onClick={() => onRetry(item.localId)}
                      aria-label={`Thử tải lại ${item.filename}`}
                      title="Thử lại"
                      className="p-1.5 rounded-lg text-orange-600 hover:bg-orange-50 transition-colors cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500"
                    >
                      <RefreshCw aria-hidden="true" className="w-3.5 h-3.5" />
                    </button>
                  )}

                  {items.length > 1 && (
                    <div className="flex flex-col">
                      <button
                        type="button"
                        disabled={idx === 0 || disabled}
                        onClick={() => onMove(item.localId, 'up')}
                        aria-label={`Di chuyển ${item.filename} lên trước`}
                        className="p-0.5 rounded text-slate-400 hover:text-slate-700 hover:bg-slate-100 disabled:opacity-25 cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500"
                      >
                        <ArrowUp aria-hidden="true" className="w-3 h-3" />
                      </button>
                      <button
                        type="button"
                        disabled={idx === items.length - 1 || disabled}
                        onClick={() => onMove(item.localId, 'down')}
                        aria-label={`Di chuyển ${item.filename} xuống sau`}
                        className="p-0.5 rounded text-slate-400 hover:text-slate-700 hover:bg-slate-100 disabled:opacity-25 cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500"
                      >
                        <ArrowDown aria-hidden="true" className="w-3 h-3" />
                      </button>
                    </div>
                  )}

                  <button
                    type="button"
                    disabled={disabled}
                    onClick={() => onRemove(item.localId)}
                    aria-label={`Xóa ${item.filename}`}
                    title="Xóa tệp"
                    className="p-1.5 rounded-lg text-slate-400 hover:text-rose-600 hover:bg-rose-50 transition-colors cursor-pointer focus-visible:outline-2 focus-visible:outline-orange-500"
                  >
                    <X aria-hidden="true" className="w-4 h-4" />
                  </button>
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {/* Gợi ý nhanh khi chưa có tệp */}
      {items.length === 0 && (
        <p className="flex items-center gap-1.5 text-[11px] text-slate-400">
          <ImageIcon aria-hidden="true" className="w-3.5 h-3.5 flex-shrink-0" />
          <span>Tệp đầu tiên sẽ được dùng làm ảnh bìa hiển thị ngoài bảng tin.</span>
        </p>
      )}
    </div>
  );
}
