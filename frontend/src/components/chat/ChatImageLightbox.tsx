import { useEffect } from 'react';
import { Download, X } from 'lucide-react';

interface ChatImageLightboxProps {
  src: string;
  filename: string;
  onClose: () => void;
  onDownload?: () => void;
}

/** Lightbox toàn màn hình cho ảnh trong khung chat (đóng bằng Esc hoặc click nền). */
export default function ChatImageLightbox({
  src,
  filename,
  onClose,
  onDownload,
}: ChatImageLightboxProps) {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [onClose]);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Xem ảnh ${filename}`}
      onClick={onClose}
      className="fixed inset-0 z-[100] flex items-center justify-center bg-slate-950/85 p-4 backdrop-blur-xs"
    >
      <div className="fixed top-4 right-4 flex items-center gap-2">
        {onDownload && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onDownload();
            }}
            aria-label={`Tải xuống ${filename}`}
            className="flex h-10 w-10 cursor-pointer items-center justify-center rounded-full bg-white/15 text-white transition-colors hover:bg-white/25"
          >
            <Download className="h-5 w-5" />
          </button>
        )}
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng xem ảnh"
          className="flex h-10 w-10 cursor-pointer items-center justify-center rounded-full bg-white/15 text-white transition-colors hover:bg-white/25"
        >
          <X className="h-5 w-5" />
        </button>
      </div>

      <img
        src={src}
        alt={filename}
        onClick={(e) => e.stopPropagation()}
        className="max-h-[88vh] max-w-[92vw] rounded-xl object-contain shadow-2xl"
      />
    </div>
  );
}
