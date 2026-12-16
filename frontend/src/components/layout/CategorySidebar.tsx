import { useState, useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  ChevronDown,
  ChevronUp,
  Folder,
  BookOpen,
  Monitor,
  Wrench,
  Home,
  Shirt,
  Car,
  LogOut,
  Layers,
  GraduationCap,
  RefreshCw,
} from 'lucide-react';
import { categoryApi } from '../../api/categoryApi';
import type { CategoryItem } from '../../types/listing.types';
import { cn } from '../../lib/utils';

export interface CategoryTreeProps {
  selectedCategoryId?: string;
  onSelectCategory: (categoryId?: string) => void;
  onLogout?: () => void;
  isLoggingOut?: boolean;
  showLogout?: boolean;
  className?: string;
}

function getCategoryIcon(code: string) {
  const upper = code.toUpperCase();
  if (upper.includes('TEXTBOOK') || upper.includes('BOOK')) return <BookOpen className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('ELECTRONIC') || upper.includes('LAPTOP') || upper.includes('TECH')) return <Monitor className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('DORM') || upper.includes('HOME') || upper.includes('HOUSE')) return <Home className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('FASHION') || upper.includes('CLOTH')) return <Shirt className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('VEHICLE') || upper.includes('BIKE') || upper.includes('MOTOR')) return <Car className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('TOOL') || upper.includes('LAB') || upper.includes('STATIONERY')) return <Wrench className="h-4 w-4" aria-hidden="true" />;
  if (upper.includes('STUDY') || upper.includes('GEN')) return <GraduationCap className="h-4 w-4" aria-hidden="true" />;
  return <Layers className="h-4 w-4" aria-hidden="true" />;
}

export function CategoryTree({
  selectedCategoryId,
  onSelectCategory,
  onLogout,
  isLoggingOut = false,
  showLogout = true,
  className,
}: CategoryTreeProps) {
  const {
    data: rawCategories = [],
    isLoading,
    isError,
    refetch,
  } = useQuery({
    queryKey: ['categories'],
    queryFn: categoryApi.getAll,
    staleTime: 5 * 60 * 1000,
  });

  const categories: CategoryItem[] = useMemo(() => {
    if (!rawCategories || rawCategories.length === 0) return [];
    const parents = rawCategories.filter((c) => !c.parentId);
    return parents.map((parent) => ({
      ...parent,
      children: rawCategories.filter((child) => child.parentId === parent.id),
    }));
  }, [rawCategories]);

  // Lưu trạng thái người dùng chủ động đóng/mở; mặc định mở nhóm đầu tiên hoặc nhóm đang chọn
  const [userToggled, setUserToggled] = useState<Record<string, boolean>>({});

  const autoExpandedId = useMemo(() => {
    if (selectedCategoryId) {
      const parent = categories.find(
        (p) => p.id === selectedCategoryId || p.children?.some((c) => c.id === selectedCategoryId),
      );
      if (parent) return parent.id;
    }
    return categories[0]?.id;
  }, [categories, selectedCategoryId]);

  const isParentExpanded = (id: string) => {
    if (id in userToggled) return userToggled[id];
    return id === autoExpandedId;
  };

  const toggleExpand = (id: string) => {
    setUserToggled((prev) => ({ ...prev, [id]: !isParentExpanded(id) }));
  };

  return (
    <div className={cn('flex h-full flex-col justify-between select-none', className)}>
      <div className="min-h-0 flex-1 flex flex-col">
        <div className="mb-2.5 flex-shrink-0">
          <h2 className="px-2 text-xs font-semibold text-slate-500">Danh mục</h2>
        </div>

        <button
          type="button"
          onClick={() => onSelectCategory(undefined)}
          className={cn(
            'mb-2 flex min-h-10 w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left text-sm font-semibold transition-colors',
            !selectedCategoryId
              ? 'bg-orange-600 text-white shadow-xs'
              : 'text-slate-700 hover:bg-slate-100',
          )}
        >
          <Folder className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>Tất cả tin đăng</span>
        </button>

        <div className="min-h-0 flex-1 space-y-1 overflow-y-auto pr-1">
          {isLoading && (
            <div className="space-y-2 py-2">
              {Array.from({ length: 5 }, (_, i) => (
                <div key={i} className="h-9 animate-pulse rounded-lg bg-slate-200/70" />
              ))}
            </div>
          )}

          {isError && (
            <div className="rounded-xl border border-rose-200 bg-rose-50/70 p-3 text-center">
              <p className="text-xs font-medium text-rose-700">Không thể tải danh mục</p>
              <button
                type="button"
                onClick={() => void refetch()}
                className="mt-2 inline-flex items-center gap-1 rounded-lg bg-white px-2.5 py-1 text-xs font-semibold text-rose-700 border border-rose-200 hover:bg-rose-50"
              >
                <RefreshCw className="h-3 w-3" aria-hidden="true" />
                <span>Thử lại</span>
              </button>
            </div>
          )}

          {!isLoading && !isError && categories.length === 0 && (
            <p className="py-4 text-center text-xs text-slate-400">Chưa có danh mục nào.</p>
          )}

          {categories.map((cat) => {
            const hasChildren = Boolean(cat.children && cat.children.length > 0);
            const isExpanded = isParentExpanded(cat.id);
            const isSelected = selectedCategoryId === cat.id;

            return (
              <div key={cat.id}>
                <div
                  className={cn(
                    'flex min-h-10 items-center justify-between gap-1 rounded-lg px-2 py-1.5 transition-colors',
                    isSelected
                      ? 'bg-orange-50 text-orange-700 font-semibold'
                      : 'text-slate-700 hover:bg-slate-100 font-medium',
                  )}
                >
                  <button
                    type="button"
                    onClick={() => {
                      onSelectCategory(cat.id);
                      if (hasChildren && !isExpanded) toggleExpand(cat.id);
                    }}
                    className="flex min-w-0 flex-1 items-center gap-2.5 text-left text-sm"
                  >
                    <span
                      className={cn(
                        'flex h-7 w-7 shrink-0 items-center justify-center rounded-lg',
                        isSelected ? 'bg-orange-100 text-orange-600' : 'bg-slate-100 text-slate-600',
                      )}
                    >
                      {getCategoryIcon(cat.code)}
                    </span>
                    <span className="truncate">{cat.name}</span>
                  </button>

                  {hasChildren && (
                    <button
                      type="button"
                      onClick={() => toggleExpand(cat.id)}
                      aria-label={isExpanded ? `Thu gọn ${cat.name}` : `Mở rộng ${cat.name}`}
                      aria-expanded={isExpanded}
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-200/60 hover:text-slate-700"
                    >
                      {isExpanded ? (
                        <ChevronUp className="h-4 w-4" aria-hidden="true" />
                      ) : (
                        <ChevronDown className="h-4 w-4" aria-hidden="true" />
                      )}
                    </button>
                  )}
                </div>

                {hasChildren && isExpanded && (
                  <div className="my-1 ml-5 space-y-0.5 border-l border-slate-200 pl-2.5">
                    {cat.children!.map((sub) => (
                      <button
                        key={sub.id}
                        type="button"
                        onClick={() => onSelectCategory(sub.id)}
                        className={cn(
                          'block min-h-9 w-full truncate rounded-lg px-2.5 py-1.5 text-left text-xs transition-colors',
                          selectedCategoryId === sub.id
                            ? 'bg-orange-50 font-semibold text-orange-700'
                            : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900',
                        )}
                      >
                        {sub.name}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>

      {showLogout && onLogout && (
        <div className="mt-3 flex-shrink-0 border-t border-slate-200/80 pt-3">
          <button
            type="button"
            onClick={onLogout}
            disabled={isLoggingOut}
            className="flex min-h-10 w-full items-center justify-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm font-medium text-slate-700 transition-colors hover:bg-slate-50 hover:text-slate-900 disabled:opacity-60"
          >
            <LogOut className="h-4 w-4 text-slate-500" aria-hidden="true" />
            <span>{isLoggingOut ? 'Đang đăng xuất...' : 'Đăng xuất'}</span>
          </button>
        </div>
      )}
    </div>
  );
}

export default function CategorySidebar(props: CategoryTreeProps) {
  return (
    <aside className="h-full w-full rounded-xl border border-slate-200/80 bg-white p-3.5 shadow-2xs">
      <CategoryTree {...props} />
    </aside>
  );
}
