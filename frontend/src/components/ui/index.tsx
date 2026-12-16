import { type ReactNode } from 'react';
import { CheckCircle2, Star } from 'lucide-react';
import { cn } from '../../lib/utils';

export { Button, type ButtonProps } from './button';
export { Input, Textarea, Select } from './input';
export {
  Dialog,
  DialogTrigger,
  DialogPortal,
  DialogClose,
  DialogOverlay,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
} from './dialog';
export {
  Sheet,
  SheetTrigger,
  SheetClose,
  SheetPortal,
  SheetOverlay,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
} from './sheet';
export {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuGroup,
  DropdownMenuPortal,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
} from './dropdown-menu';
export { Tabs, TabsList, TabsTrigger, TabsContent } from './tabs';

/** Avatar tròn tái sử dụng — hiện chữ cái đầu khi không có ảnh */
interface AvatarProps {
  src?: string | null;
  name: string;
  size?: 'xs' | 'sm' | 'md' | 'lg';
  className?: string;
}

const sizeMap = {
  xs: 'w-6 h-6 text-[11px]',
  sm: 'w-8 h-8 text-xs',
  md: 'w-10 h-10 text-sm',
  lg: 'w-14 h-14 text-base',
};

export function Avatar({ src, name, size = 'sm', className = '' }: AvatarProps) {
  const initials = name
    .trim()
    .split(/\s+/)
    .map((w) => w[0])
    .slice(0, 2)
    .join('')
    .toUpperCase();

  return (
    <div
      className={cn(
        sizeMap[size],
        'flex shrink-0 items-center justify-center overflow-hidden rounded-full border border-slate-200 bg-slate-100 font-semibold text-slate-600',
        className,
      )}
    >
      {src ? (
        <img src={src} alt={name} className="h-full w-full object-cover" />
      ) : (
        <span>{initials || 'SV'}</span>
      )}
    </div>
  );
}

/** Badge trạng thái tin đăng */
interface StatusBadgeProps {
  status: string;
}

const statusConfig: Record<string, { label: string; className: string }> = {
  ACTIVE: { label: 'Đang bán', className: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  SOLD: { label: 'Đã bán', className: 'bg-slate-100 text-slate-600 border-slate-200' },
  HIDDEN: { label: 'Đã ẩn', className: 'bg-amber-50 text-amber-700 border-amber-200' },
  DELETED: { label: 'Đã xóa', className: 'bg-rose-50 text-rose-700 border-rose-200' },
  DRAFT: { label: 'Nháp', className: 'bg-slate-50 text-slate-500 border-slate-200' },
};

export function StatusBadge({ status }: StatusBadgeProps) {
  const config = statusConfig[status] ?? {
    label: status,
    className: 'bg-slate-100 text-slate-600 border-slate-200',
  };
  return (
    <span
      className={cn(
        'inline-flex items-center rounded-md border px-2 py-0.5 text-xs font-medium',
        config.className,
      )}
    >
      {config.label}
    </span>
  );
}

/** Verified student badge */
export function VerifiedBadge({ className = '' }: { className?: string }) {
  return (
    <span
      title="Sinh viên đã xác thực"
      className={cn(
        'inline-flex items-center gap-1 rounded-md border border-blue-200 bg-blue-50 px-1.5 py-0.5 text-xs font-medium text-blue-700',
        className,
      )}
    >
      <CheckCircle2 className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      <span>Xác thực</span>
    </span>
  );
}

/** Điểm uy tín (5 sao) */
interface ReputationProps {
  score: number;
  showNumber?: boolean;
}

export function ReputationScore({ score, showNumber = true }: ReputationProps) {
  const stars = Math.max(0, Math.min(5, Math.round(score)));
  return (
    <span className="inline-flex items-center gap-1" aria-label={`Điểm uy tín ${score.toFixed(1)} trên 5`}>
      <span className="inline-flex items-center gap-0.5" aria-hidden="true">
        {Array.from({ length: 5 }, (_, idx) => (
          <Star
            key={idx}
            className={cn(
              'h-3.5 w-3.5',
              idx < stars ? 'fill-amber-400 text-amber-400' : 'text-slate-300',
            )}
          />
        ))}
      </span>
      {showNumber && <span className="text-xs font-medium text-slate-600">{score.toFixed(1)}</span>}
    </span>
  );
}

/** Skeleton loading block */
export function Skeleton({ className = '' }: { className?: string }) {
  return <div className={cn('animate-pulse rounded-xl bg-slate-200/80', className)} />;
}

/** Empty state */
export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center px-6 py-12 text-center">
      {icon && <div className="mb-3 text-slate-300">{icon}</div>}
      <h3 className="mb-1 text-sm font-semibold text-slate-800">{title}</h3>
      {description && <p className="mb-4 max-w-xs text-xs leading-relaxed text-slate-500">{description}</p>}
      {action}
    </div>
  );
}

/** Price display */
export function Price({ value, className = '' }: { value: number; className?: string }) {
  if (value <= 0) {
    return <span className={cn('font-medium text-slate-600', className)}>Thỏa thuận</span>;
  }
  return (
    <span className={cn('font-bold text-orange-600 tabular-nums', className)}>
      {value.toLocaleString('vi-VN')}đ
    </span>
  );
}
