import { useEffect, useRef, useState } from 'react';
import { Download, FileText, Paperclip, RefreshCw, X } from 'lucide-react';
import { useFileTransferStore, type FileStage } from '../../stores/fileTransferStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { chatFileService, isChatMediaPipelineEnabled } from '../../service/chat/ChatFileService';
import { peerRuntime } from '../../service/chat/PeerRuntime';
import { chatAttachmentApi, MAX_FILE_BYTES, type ChatAttachment } from '../../api/chatAttachmentApi';
import { validateMediaFile } from '../../types/media.types';
import CircularUploadProgress from '../media/CircularUploadProgress';
import ChatImageLightbox from './ChatImageLightbox';

const labels: Record<FileStage, string> = {
  HASHING: 'Đang chuẩn bị',
  UPLOADING: 'Đang tải lên',
  SCANNING: 'Đang tối ưu hóa',
  QUEUED: 'Đã gửi tệp',
  OFFERED: 'Có file được gửi tới',
  WAITING: 'Đang chờ nhận',
  TRANSFERRING: 'Đang truyền P2P',
  COMPLETE: 'Đã truyền xong',
  CANCELLED: 'Đã hủy',
  FAILED: 'Chưa gửi được',
};
const terminal = new Set<FileStage>(['COMPLETE', 'CANCELLED', 'FAILED', 'QUEUED']);

function isImageName(name: string): boolean {
  return /\.(jpe?g|png|webp|gif)$/i.test(name);
}

function isVideoName(name: string): boolean {
  return /\.(mp4|mov|webm|m4v)$/i.test(name);
}

export function ChatFileButton({ conversationId }: { conversationId: string }) {
  const enabled = useChatRuntimeStore((state) => state.attachments);
  const input = useRef<HTMLInputElement>(null);
  const [error, setError] = useState('');
  if (!enabled) return null;
  const newPipeline = isChatMediaPipelineEnabled();
  const limitHint = newPipeline
    ? 'Chọn ảnh (10 MiB), video (100 MiB) hoặc tài liệu (20 MiB)'
    : 'Chọn file, tối đa 10 MiB';

  return (
    <div>
      <input
        ref={input}
        type="file"
        multiple
        tabIndex={-1}
        className="sr-only"
        aria-label={limitHint}
        onChange={(event) => {
          const files = Array.from(event.target.files ?? []);
          event.target.value = '';
          setError('');
          if (!files.length) return;
          for (const file of files) {
            if (newPipeline) {
              const check = validateMediaFile(file);
              if (!check.ok) {
                setError(check.message);
                continue;
              }
            } else if (file.size > MAX_FILE_BYTES) {
              setError('File không được lớn hơn 100 MiB.');
              continue;
            }
            void chatFileService.send(conversationId, file).catch(() =>
              setError('Chưa thể gửi tệp lúc này.'),
            );
          }
        }}
      />
      <button
        type="button"
        aria-label={limitHint}
        title={limitHint}
        onClick={() => input.current?.click()}
        className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-slate-200/70 hover:text-slate-800 focus-visible:outline-2 focus-visible:outline-orange-500"
      >
        <Paperclip aria-hidden="true" className="h-4 w-4" />
      </button>
      {error && (
        <p role="alert" className="text-xs text-rose-600">
          {error}
        </p>
      )}
    </div>
  );
}

/**
 * Hiển thị bong bóng ảnh / video lạc quan (Optimistic Media Bubble) ngay trong khung chat
 * kèm vòng xoay tiến trình SVG phủ trực tiếp lên ảnh/video.
 */
export function ChatOptimisticMediaBubbles({ conversationId }: { conversationId: string }) {
  const tasks = useFileTransferStore((state) => state.tasks);
  const mediaTasks = Object.values(tasks).filter(
    (task) =>
      task.conversationId === conversationId &&
      task.direction === 'upload' &&
      (task.mediaKind === 'IMAGE' || task.mediaKind === 'VIDEO'),
  );
  if (!mediaTasks.length) return null;

  return (
    <>
      {mediaTasks.map((task) => {
        const isFailed = task.stage === 'FAILED';
        const isWorking = task.stage === 'UPLOADING' || task.stage === 'SCANNING' || task.stage === 'HASHING';

        return (
          <div key={task.id} className="flex items-end justify-end gap-1.5">
            <div className="relative max-w-[240px] overflow-hidden rounded-2xl rounded-br-sm border border-orange-200/80 bg-slate-900 shadow-xs">
              {task.mediaKind === 'IMAGE' && task.previewUrl ? (
                <img
                  src={task.previewUrl}
                  alt={task.filename}
                  className="block max-h-60 w-full object-cover"
                />
              ) : task.mediaKind === 'VIDEO' && task.previewUrl ? (
                <video
                  src={task.previewUrl}
                  muted
                  playsInline
                  preload="metadata"
                  className="block max-h-60 w-full object-cover"
                />
              ) : (
                <div className="h-36 w-48 bg-slate-800" />
              )}

              {/* Phủ mờ + vòng xoay tiến trình hoặc nút Thử lại */}
              {(isWorking || isFailed) && (
                <div className="absolute inset-0 flex flex-col items-center justify-center gap-1.5 bg-slate-950/45 p-2">
                  {isWorking ? (
                    <CircularUploadProgress
                      progress={task.progress}
                      indeterminate={task.stage !== 'UPLOADING'}
                      size={44}
                      strokeWidth={3.5}
                      label={labels[task.stage]}
                    />
                  ) : (
                    <>
                      <p className="text-center text-[11px] font-medium text-white drop-shadow">
                        {task.error || 'Chưa gửi được'}
                      </p>
                      <button
                        type="button"
                        onClick={() => chatFileService.retry(task.id)}
                        className="inline-flex cursor-pointer items-center gap-1 rounded-full bg-orange-500 px-3 py-1 text-[11px] font-semibold text-white shadow hover:bg-orange-600"
                      >
                        <RefreshCw className="h-3 w-3" />
                        Thử lại
                      </button>
                    </>
                  )}
                </div>
              )}

              {/* Nút Hủy góc trên phải */}
              <button
                type="button"
                aria-label={`Hủy gửi ${task.filename}`}
                onClick={() => chatFileService.cancel(task.id)}
                className="absolute top-1.5 right-1.5 flex h-6 w-6 cursor-pointer items-center justify-center rounded-full bg-slate-950/60 text-white hover:bg-slate-950/85"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </div>
          </div>
        );
      })}
    </>
  );
}

/** Thanh tiến độ phía dưới chỉ hiển thị cho FILE tài liệu (ẩn hoàn toàn ảnh & video). */
export function ChatFileTransfers({ conversationId }: { conversationId: string }) {
  const tasks = useFileTransferStore((state) => state.tasks);
  const rows = Object.values(tasks).filter(
    (task) =>
      task.conversationId === conversationId &&
      task.mediaKind !== 'IMAGE' &&
      task.mediaKind !== 'VIDEO',
  );
  if (!rows.length) return null;

  return (
    <ul
      className="max-h-36 shrink-0 space-y-2 overflow-y-auto border-t border-slate-200/80 bg-slate-50/80 px-3 py-2"
      aria-label="Tiến độ tệp"
    >
      {rows.map((task) => (
        <li
          key={task.id}
          className="rounded-xl border border-slate-200/90 bg-white p-2.5 text-xs text-slate-800 shadow-2xs"
        >
          <div className="flex items-center gap-2">
            <FileText aria-hidden="true" className="h-4 w-4 shrink-0 text-orange-500" />
            <span className="min-w-0 flex-1 truncate font-medium" title={task.filename}>
              {task.filename}
            </span>
            <button
              type="button"
              aria-label={`${terminal.has(task.stage) ? 'Ẩn' : 'Hủy'} ${task.filename}`}
              onClick={() =>
                terminal.has(task.stage)
                  ? useFileTransferStore.getState().remove(task.id)
                  : chatFileService.cancel(task.id)
              }
              className="flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg text-slate-400 hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-orange-500"
            >
              <X aria-hidden="true" className="h-3.5 w-3.5" />
            </button>
          </div>
          <p role="status" className="mt-0.5 text-[11px] text-slate-500">
            {labels[task.stage]}
          </p>
          {task.stage === 'OFFERED' && (
            <button
              type="button"
              onClick={() => peerRuntime.acceptFile(task.id)}
              className="mt-1.5 min-h-8 cursor-pointer rounded-lg bg-orange-500 px-3 font-semibold text-white transition-colors hover:bg-orange-600 focus-visible:outline-2 focus-visible:outline-orange-500"
            >
              Nhận file
            </button>
          )}
          {['UPLOADING', 'TRANSFERRING'].includes(task.stage) && (
            <progress
              aria-label={labels[task.stage]}
              value={task.progress}
              max={1}
              className="mt-1.5 h-1.5 w-full accent-orange-500"
            />
          )}
          {task.error && (
            <p role="alert" className="mt-1 text-rose-600">
              {task.error}
            </p>
          )}
        </li>
      ))}
    </ul>
  );
}

/**
 * Hiển thị tệp đính kèm trong tin nhắn chat:
 * - Ảnh: hiển thị trực tiếp inline <img> (Presigned GET URL, lazy-load) + click mở Lightbox.
 * - Video: hiển thị trực tiếp inline <video controls preload="metadata"> (tải moov trước -> phát dần mdat qua HTTP Range).
 * - File: thẻ gọn kèm nút tải thẳng qua Presigned GET URL (Content-Disposition: attachment).
 */
export function ChatAttachmentMessage({ id, filename }: { id: string; filename: string }) {
  const containerRef = useRef<HTMLDivElement>(null);
  const cachedPreview = chatFileService.getCachedPreviewUrl(id);
  const looksLikeImage = isImageName(filename);
  const looksLikeVideo = isVideoName(filename);

  const [visible, setVisible] = useState(Boolean(cachedPreview));
  const [meta, setMeta] = useState<ChatAttachment | null>(null);
  const [mediaUrl, setMediaUrl] = useState<string | null>(cachedPreview);
  const [thumbUrl, setThumbUrl] = useState<string | null>(null);
  const [refreshedOnce, setRefreshedOnce] = useState(false);
  const [lightboxOpen, setLightboxOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const request = useRef<AbortController | undefined>(undefined);

  useEffect(() => () => request.current?.abort(), [id]);

  // Lazy-load chỉ khi bong bóng media cuộn vào vùng nhìn thấy
  useEffect(() => {
    if (visible || (!looksLikeImage && !looksLikeVideo)) return;
    const el = containerRef.current;
    if (!el || typeof IntersectionObserver === 'undefined') {
      setVisible(true);
      return;
    }
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setVisible(true);
          observer.disconnect();
        }
      },
      { rootMargin: '200px' },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [visible, looksLikeImage, looksLikeVideo]);

  // Tải metadata + Presigned GET URL cho ảnh/video khi đã visible
  useEffect(() => {
    if (!visible || (!looksLikeImage && !looksLikeVideo)) return;
    if (meta?.mediaUrl) return;

    const controller = new AbortController();
    void chatAttachmentApi
      .get(id, controller.signal)
      .then((res) => {
        setMeta(res);
        if (res.mediaUrl) setMediaUrl(res.mediaUrl);
        if (res.thumbnailUrl) setThumbUrl(res.thumbnailUrl);
      })
      .catch(() => {
        // Nếu chưa có cached preview mới báo lỗi
      });
    return () => controller.abort();
  }, [id, visible, looksLikeImage, looksLikeVideo, meta?.mediaUrl]);

  const handleRefreshPresignedUrl = async () => {
    if (refreshedOnce) return;
    setRefreshedOnce(true);
    try {
      const res = await chatAttachmentApi.getUrl(id, false);
      setMediaUrl(res.url);
      if (res.thumbnailUrl) setThumbUrl(res.thumbnailUrl);
    } catch {
      // ignore
    }
  };

  const handleDirectDownload = async () => {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    setBusy(true);
    setError('');
    try {
      const presigned = await chatAttachmentApi.getUrl(id, true, controller.signal);
      const link = document.createElement('a');
      link.href = presigned.url;
      link.download = presigned.filename || filename;
      link.rel = 'noopener noreferrer';
      document.body.appendChild(link);
      link.click();
      link.remove();
    } catch {
      // Fallback sang endpoint stream cũ nếu cần
      try {
        const result = await chatFileService.download(id, controller.signal);
        const url = URL.createObjectURL(new Blob([result.bytes], { type: 'application/octet-stream' }));
        const link = document.createElement('a');
        link.href = url;
        link.download = result.attachment.filename;
        link.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
      } catch {
        if (!controller.signal.aborted) setError('Không thể tải tệp lúc này.');
      }
    } finally {
      if (request.current === controller) setBusy(false);
    }
  };

  const resolvedIsImage = meta?.contentType?.startsWith('image/') || looksLikeImage;
  const resolvedIsVideo = meta?.contentType?.startsWith('video/') || looksLikeVideo;

  if (resolvedIsImage) {
    return (
      <div ref={containerRef} className="-mx-1.5 -mt-0.5">
        {mediaUrl ? (
          <button
            type="button"
            onClick={() => setLightboxOpen(true)}
            aria-label={`Phóng to ảnh ${filename}`}
            className="block cursor-zoom-in overflow-hidden rounded-xl focus-visible:outline-2 focus-visible:outline-white"
          >
            <img
              src={mediaUrl}
              alt={filename}
              loading="lazy"
              onError={() => void handleRefreshPresignedUrl()}
              className="block max-h-64 max-w-[240px] rounded-xl object-cover"
            />
          </button>
        ) : (
          <div className="h-40 w-52 animate-pulse rounded-xl bg-slate-200/60" />
        )}

        {lightboxOpen && mediaUrl && (
          <ChatImageLightbox
            src={mediaUrl}
            filename={filename}
            onClose={() => setLightboxOpen(false)}
            onDownload={() => void handleDirectDownload()}
          />
        )}
      </div>
    );
  }

  if (resolvedIsVideo) {
    return (
      <div ref={containerRef} className="-mx-1.5 -mt-0.5">
        {mediaUrl ? (
          <video
            src={mediaUrl}
            poster={thumbUrl ?? undefined}
            controls
            playsInline
            preload="metadata"
            onError={() => void handleRefreshPresignedUrl()}
            className="block max-h-64 max-w-[260px] rounded-xl bg-black"
          />
        ) : (
          <div className="h-40 w-56 animate-pulse rounded-xl bg-slate-800/60" />
        )}
      </div>
    );
  }

  return (
    <div>
      <p className="flex items-center gap-1.5 break-all font-medium">
        <FileText aria-hidden="true" className="h-4 w-4 shrink-0" />
        {filename}
      </p>
      <button
        type="button"
        disabled={busy}
        onClick={() => void handleDirectDownload()}
        className="mt-1.5 inline-flex min-h-8 cursor-pointer items-center gap-1.5 rounded-lg bg-black/15 px-2.5 py-1 text-xs font-semibold transition-colors hover:bg-black/25 disabled:opacity-60"
      >
        <Download aria-hidden="true" className="h-3.5 w-3.5" />
        {busy ? 'Đang tải...' : 'Tải tệp'}
      </button>
      {error && (
        <p role="alert" className="mt-1 text-[11px] text-rose-200">
          {error}
        </p>
      )}
    </div>
  );
}
