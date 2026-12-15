interface CircularUploadProgressProps {
  /** Tiến trình 0..1 khi đang tải lên */
  progress: number;
  /** True khi đang xử lý ở server (confirm/remux) để hiển thị vòng xoay mềm */
  indeterminate?: boolean;
  size?: number;
  strokeWidth?: number;
  label?: string;
}

/**
 * Vòng xoay tiến trình SVG phủ trực tiếp lên ảnh/video đang upload (dùng chung cho Listing, Avatar và Chat).
 */
export default function CircularUploadProgress({
  progress,
  indeterminate = false,
  size = 44,
  strokeWidth = 3.5,
  label,
}: CircularUploadProgressProps) {
  const clamped = Math.max(0, Math.min(1, progress));
  const pct = Math.round(clamped * 100);
  const radius = (size - strokeWidth) / 2;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = indeterminate
    ? circumference * 0.72
    : circumference * (1 - Math.max(0.06, clamped));

  return (
    <div
      role="progressbar"
      aria-label={label || (indeterminate ? 'Đang xử lý media' : `Đang tải lên ${pct}%`)}
      aria-valuenow={indeterminate ? undefined : pct}
      aria-valuemin={0}
      aria-valuemax={100}
      className="relative inline-flex items-center justify-center rounded-full bg-slate-900/65 backdrop-blur-[2px] shadow-md"
      style={{ width: size, height: size }}
    >
      <svg
        width={size}
        height={size}
        viewBox={`0 0 ${size} ${size}`}
        className={indeterminate ? 'animate-spin' : '-rotate-90'}
      >
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="rgba(255,255,255,0.28)"
          strokeWidth={strokeWidth}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="#ffffff"
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          className="transition-[stroke-dashoffset] duration-150 ease-out"
        />
      </svg>
      {!indeterminate && (
        <span className="absolute text-[10px] font-bold text-white tabular-nums select-none">
          {pct}%
        </span>
      )}
    </div>
  );
}
