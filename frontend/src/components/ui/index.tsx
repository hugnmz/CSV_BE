import { type ReactNode } from 'react';

/** Avatar tròn tái sử dụng — hiện chữ cái đầu khi không có ảnh */
interface AvatarProps {
  src?: string | null;
  name: string;
  size?: 'xs' | 'sm' | 'md' | 'lg';
  className?: string;
}

const sizeMap = {
  xs: 'w-6 h-6 text-[10px]',
  sm: 'w-8 h-8 text-xs',
  md: 'w-10 h-10 text-sm',
  lg: 'w-14 h-14 text-base',
};

export function Avatar({ src, name, size = 'sm', className = '' }: AvatarProps) {
  const initials = name
    .split(' ')
    .map((w) => w[0])
    .slice(0, 2)
    .join('')
    .toUpperCase();

  return (
    <div
      className={`${sizeMap[size]} rounded-full border border-slate-200 bg-slate-100 overflow-hidden flex items-center justify-center font-semibold text-slate-600 shadow-xs flex-shrink-0 ${className}`}
    >
      {src ? (
        <img src={src} alt={name} className="w-full h-full object-cover" />
      ) : (
        <span>{initials}</span>
      )}
    </div>
  );
}

/** Badge trạng thái tin đăng */
interface StatusBadgeProps {
  status: string;
}

const statusConfig: Record<string, { label: string; className: string }> = {
  ACTIVE:  { label: 'Đang bán',  className: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  SOLD:    { label: 'Đã bán',    className: 'bg-slate-100 text-slate-500 border-slate-200' },
  HIDDEN:  { label: 'Đã ẩn',    className: 'bg-amber-50 text-amber-700 border-amber-200' },
  DELETED: { label: 'Đã xóa',   className: 'bg-red-50 text-red-600 border-red-200' },
  DRAFT:   { label: 'Nháp',     className: 'bg-slate-50 text-slate-400 border-slate-200' },
};

export function StatusBadge({ status }: StatusBadgeProps) {
  const config = statusConfig[status] ?? { label: status, className: 'bg-slate-100 text-slate-500 border-slate-200' };
  return (
    <span className={`inline-flex items-center px-2 py-0.5 text-[10px] font-bold uppercase tracking-wider rounded-md border ${config.className}`}>
      {config.label}
    </span>
  );
}

/** Verified student badge */
export function VerifiedBadge({ className = '' }: { className?: string }) {
  return (
    <span
      title="Sinh viên đã xác thực"
      className={`inline-flex items-center gap-1 px-1.5 py-0.5 bg-blue-50 border border-blue-200 text-blue-600 text-[10px] font-bold uppercase tracking-wider rounded-md ${className}`}
    >
      ✓ Xác thực
    </span>
  );
}

/** Điểm uy tín (5 sao) */
interface ReputationProps {
  score: number;
  showNumber?: boolean;
}

export function ReputationScore({ score, showNumber = true }: ReputationProps) {
  const stars = Math.round(score);
  return (
    <span className="inline-flex items-center gap-1">
      <span className="text-amber-400 text-xs">{'★'.repeat(stars)}{'☆'.repeat(5 - stars)}</span>
      {showNumber && <span className="text-[11px] text-slate-500 font-medium">{score.toFixed(1)}</span>}
    </span>
  );
}

/** Skeleton loading block */
export function Skeleton({ className = '' }: { className?: string }) {
  return <div className={`animate-pulse bg-slate-200 rounded-xl ${className}`} />;
}

/** Empty state */
export function EmptyState({ icon, title, description, action }: {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center py-16 text-center px-6">
      {icon && <div className="text-slate-300 mb-4">{icon}</div>}
      <h3 className="text-sm font-semibold text-slate-700 mb-1">{title}</h3>
      {description && <p className="text-xs text-slate-400 mb-4">{description}</p>}
      {action}
    </div>
  );
}

/** Price display */
export function Price({ value, className = '' }: { value: number; className?: string }) {
  if (value <= 0) {
    return <span className={`text-slate-500 font-medium ${className}`}>Miễn phí / Thỏa thuận</span>;
  }
  return (
    <span className={`text-orange-600 font-bold ${className}`}>
      {value.toLocaleString('vi-VN')}đ
    </span>
  );
}
