import { useEffect } from 'react';
import { ChevronLeft, ChevronRight, X } from 'lucide-react';
import type { MediaAsset } from '../../types/listing.types';

interface MediaLightboxProps {
  images: MediaAsset[];
  activeIndex: number;
  onChangeIndex: (index: number) => void;
  onClose: () => void;
}

export default function MediaLightbox({
  images,
  activeIndex,
  onChangeIndex,
  onClose,
}: MediaLightboxProps) {
  const current = images[activeIndex];

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      } else if (e.key === 'ArrowLeft' && images.length > 1) {
        onChangeIndex(activeIndex > 0 ? activeIndex - 1 : images.length - 1);
      } else if (e.key === 'ArrowRight' && images.length > 1) {
        onChangeIndex(activeIndex < images.length - 1 ? activeIndex + 1 : 0);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [activeIndex, images.length, onChangeIndex, onClose]);

  if (!current) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Xem ảnh phóng to"
      onClick={onClose}
      className="fixed inset-0 z-50 bg-slate-950/90 backdrop-blur-xs flex items-center justify-center p-4"
    >
      {/* Đếm số ảnh + Nút đóng */}
      <div className="absolute top-4 right-4 left-4 flex items-center justify-between pointer-events-none">
        <span className="px-3 py-1 rounded-full bg-white/10 text-white text-xs font-semibold">
          {activeIndex + 1} / {images.length}
        </span>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng"
          className="pointer-events-auto p-2 rounded-full bg-white/10 hover:bg-white/20 text-white transition-colors cursor-pointer"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Nút chuyển ảnh */}
      {images.length > 1 && (
        <>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onChangeIndex(activeIndex > 0 ? activeIndex - 1 : images.length - 1);
            }}
            aria-label="Ảnh trước"
            className="absolute left-4 top-1/2 -translate-y-1/2 p-2.5 rounded-full bg-white/10 hover:bg-white/20 text-white transition-colors cursor-pointer"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onChangeIndex(activeIndex < images.length - 1 ? activeIndex + 1 : 0);
            }}
            aria-label="Ảnh sau"
            className="absolute right-4 top-1/2 -translate-y-1/2 p-2.5 rounded-full bg-white/10 hover:bg-white/20 text-white transition-colors cursor-pointer"
          >
            <ChevronRight className="w-5 h-5" />
          </button>
        </>
      )}

      <img
        src={current.url}
        alt={current.originalName || 'Ảnh sản phẩm'}
        onClick={(e) => e.stopPropagation()}
        className="max-h-[85vh] max-w-[90vw] object-contain rounded-xl shadow-2xl"
      />
    </div>
  );
}
