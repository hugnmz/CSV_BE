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

const STAGE_LABEL: Record<LocalUploadStage, string> = {
  PREPARING: 'Đang tải...',
  UPLOADING: 'Đang tải...',
  CONFIRMING: 'Đang tải...',
  PROCESSING: 'Đang tải...',
  READY: '',
  REJECTED: 'Không thể tải tệp này',
  FAILED: 'Không thể tải tệp này',
  CANCELLED: 'Đã hủy',
};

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
      <div className="flex items-center justify-between gap-2">
        <label className="block text-sm font-semibold text-slate-700">
          Ảnh, video hoặc tài liệu
        </label>
        <span
          className={`rounded-full px-2.5 py-0.5 text-xs font-medium tabular-nums ${
            isFull ? 'bg-orange-100 text-orange-700' : 'bg-slate-100 text-slate-600'
          }`}
        >
          {items.length}/{maxCount}
        </span>
      </div>

      <div
        onDragOver={(e) => {
          e.preventDefault();
          if (!disabled && !isFull) setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={handleDrop}
        className={`relative rounded-xl border-2 border-dashed p-5 text-center transition-colors ${
          isFull || disabled
            ? 'cursor-not-allowed border-slate-200 bg-slate-50 opacity-60'
            : isDragging
              ? 'border-orange-500 bg-orange-50/60'
              : 'border-slate-200 bg-slate-50/70 hover:border-orange-400 hover:bg-orange-50/30'
        }`}
      >
        <input
          ref={inputRef}
          type="file"
          multiple
          disabled={disabled || isFull}
          aria-label="Chọn ảnh, video hoặc tài liệu"
          accept="image/jpeg,image/png,image/webp,video/mp4,video/quicktime,video/webm,.pdf,.txt,.csv,.json,.zip,.doc,.docx,.xls,.xlsx,.ppt,.pptx"
          onChange={(e) => {
            if (e.target.files?.length) onAddFiles(e.target.files);
            e.target.value = '';
          }}
          className="sr-only"
        />

        <div className="flex flex-col items-center gap-2">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-slate-200 bg-white text-orange-600 shadow-2xs">
            <UploadCloud aria-hidden="true" className="h-5 w-5" />
          </div>
          <p className="text-sm font-medium text-slate-800">
            {isFull ? `Đã đạt tối đa ${maxCount} tệp` : 'Chọn hoặc kéo thả ảnh, video, tài liệu'}
          </p>
          {!isFull && (
            <button
              type="button"
              disabled={disabled}
              onClick={() => inputRef.current?.click()}
              className="mt-1 inline-flex min-h-9 items-center rounded-lg border border-slate-200 bg-white px-3.5 text-xs font-semibold text-slate-700 shadow-2xs transition-colors hover:border-orange-400 hover:text-orange-600 disabled:opacity-50"
            >
              Chọn tệp
            </button>
          )}
        </div>
      </div>

      {items.length > 0 && (
        <ul className="space-y-2" aria-label="Danh sách tệp đính kèm">
          {items.map((item, idx) => {
            const pct = Math.round(item.progress * 100);
            const isWorking =
              item.stage === 'PREPARING'
              || item.stage === 'UPLOADING'
              || item.stage === 'CONFIRMING'
              || item.stage === 'PROCESSING';
            const isFailed = item.stage === 'FAILED' || item.stage === 'REJECTED';

            return (
              <li
                key={item.localId}
                className="flex items-center gap-3 rounded-xl border border-slate-200 bg-white p-2.5 shadow-2xs"
              >
                <div className="relative flex h-14 w-14 shrink-0 items-center justify-center overflow-hidden rounded-lg border border-slate-200/70 bg-slate-100">
                  {item.kind === 'IMAGE' && item.previewUrl ? (
                    <img
                      src={item.previewUrl}
                      alt={item.filename}
                      className="h-full w-full object-cover"
                    />
                  ) : item.kind === 'VIDEO' && item.previewUrl ? (
                    <video
                      src={item.previewUrl}
                      muted
                      playsInline
                      preload="metadata"
                      className="h-full w-full object-cover"
                    />
                  ) : item.kind === 'VIDEO' ? (
                    <div className="flex h-full w-full flex-col items-center justify-center bg-indigo-50 text-indigo-600">
                      <Film aria-hidden="true" className="h-5 w-5" />
                    </div>
                  ) : (
                    <div className="flex h-full w-full flex-col items-center justify-center bg-slate-100 text-slate-600">
                      <FileText aria-hidden="true" className="h-5 w-5" />
                    </div>
                  )}

                  {isWorking && (
                    <div className="absolute inset-0 flex items-center justify-center bg-slate-900/35">
                      <CircularUploadProgress
                        progress={item.progress}
                        indeterminate={item.stage !== 'UPLOADING'}
                        size={36}
                        strokeWidth={3}
                        label="Đang tải"
                      />
                    </div>
                  )}

                  {idx === 0 && !isWorking && !isFailed && (
                    <span className="absolute inset-x-0 bottom-0 bg-slate-900/75 py-0.5 text-center text-[10px] font-semibold text-white">
                      Ảnh bìa
                    </span>
                  )}
                </div>

                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <p className="truncate text-xs font-semibold text-slate-900" title={item.filename}>
                      {item.filename}
                    </p>
                    <span className="shrink-0 text-xs text-slate-400 tabular-nums">
                      {formatByteSize(item.fileSize)}
                    </span>
                  </div>

                  {isWorking && (
                    <>
                      <div className="flex items-center gap-1.5 text-xs text-slate-500" role="status">
                        <Loader2 aria-hidden="true" className="h-3.5 w-3.5 animate-spin text-orange-600" />
                        <span>
                          {item.stage === 'UPLOADING' ? `Đang tải (${pct}%)` : STAGE_LABEL[item.stage]}
                        </span>
                      </div>
                      <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
                        <div
                          className={`h-full rounded-full bg-orange-600 transition-all duration-200 ${
                            item.stage !== 'UPLOADING' ? 'w-full animate-pulse' : ''
                          }`}
                          style={item.stage === 'UPLOADING' ? { width: `${Math.max(5, pct)}%` } : undefined}
                        />
                      </div>
                    </>
                  )}

                  {item.stage === 'READY' && (
                    <div className="flex items-center gap-1 text-xs font-medium text-emerald-600" role="status">
                      <CheckCircle2 aria-hidden="true" className="h-3.5 w-3.5 shrink-0" />
                      <span>Sẵn sàng</span>
                    </div>
                  )}

                  {isFailed && (
                    <div className="flex items-center gap-1 text-xs font-medium text-rose-600" role="alert">
                      <AlertCircle aria-hidden="true" className="h-3.5 w-3.5 shrink-0" />
                      <span>{STAGE_LABEL[item.stage]}</span>
                    </div>
                  )}
                </div>

                <div className="flex shrink-0 items-center gap-1">
                  {item.retryable && (
                    <button
                      type="button"
                      onClick={() => onRetry(item.localId)}
                      aria-label={`Thử lại ${item.filename}`}
                      title="Thử lại"
                      className="flex h-9 w-9 items-center justify-center rounded-lg text-orange-600 transition-colors hover:bg-orange-50"
                    >
                      <RefreshCw aria-hidden="true" className="h-4 w-4" />
                    </button>
                  )}

                  {items.length > 1 && (
                    <div className="flex flex-col">
                      <button
                        type="button"
                        disabled={idx === 0 || disabled}
                        onClick={() => onMove(item.localId, 'up')}
                        aria-label={`Đưa ${item.filename} lên trước`}
                        className="flex h-6 w-7 items-center justify-center rounded text-slate-400 hover:bg-slate-100 hover:text-slate-700 disabled:opacity-25"
                      >
                        <ArrowUp aria-hidden="true" className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        disabled={idx === items.length - 1 || disabled}
                        onClick={() => onMove(item.localId, 'down')}
                        aria-label={`Đưa ${item.filename} xuống sau`}
                        className="flex h-6 w-7 items-center justify-center rounded text-slate-400 hover:bg-slate-100 hover:text-slate-700 disabled:opacity-25"
                      >
                        <ArrowDown aria-hidden="true" className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  )}

                  <button
                    type="button"
                    disabled={disabled}
                    onClick={() => onRemove(item.localId)}
                    aria-label={`Xóa ${item.filename}`}
                    title="Xóa tệp"
                    className="flex h-9 w-9 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600"
                  >
                    <X aria-hidden="true" className="h-4 w-4" />
                  </button>
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {items.length === 0 && (
        <p className="flex items-center gap-1.5 text-xs text-slate-500">
          <ImageIcon aria-hidden="true" className="h-3.5 w-3.5 shrink-0" />
          <span>Ảnh đầu tiên sẽ dùng làm ảnh bìa.</span>
        </p>
      )}
    </div>
  );
}
