import { useState, useMemo, useEffect } from 'react';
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
  GraduationCap
} from 'lucide-react';
import { categoryApi } from '../../api/categoryApi';
import type { CategoryItem } from '../../types/listing.types';

interface CategorySidebarProps {
  selectedCategoryId?: string;
  onSelectCategory: (categoryId?: string) => void;
  onLogout: () => void;
  isLoggingOut: boolean;
}

export default function CategorySidebar({
  selectedCategoryId,
  onSelectCategory,
  onLogout,
  isLoggingOut,
}: CategorySidebarProps) {
  // NẠP 100% DANH MỤC ĐỘNG TỪ SPRING BOOT BACKEND QUA REACT QUERY
  const {
    data: rawCategories = [],
    isLoading,
    isError,
  } = useQuery({
    queryKey: ['categories'],
    queryFn: categoryApi.getAll,
    staleTime: 5 * 60 * 1000, // Cache 5 phút vì danh mục ít khi thay đổi liên tục
  });

  // Gom nhóm danh mục Cha và Con theo cấu trúc cây (Parent - Children Tree)
  const categories: CategoryItem[] = useMemo(() => {
    if (!rawCategories || rawCategories.length === 0) return [];
    const parents = rawCategories.filter((c) => !c.parentId);
    return parents.map((parent) => ({
      ...parent,
      children: rawCategories.filter((child) => child.parentId === parent.id),
    }));
  }, [rawCategories]);

  // Quản lý trạng thái mở/đóng accordion cho từng danh mục cha
  const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});

  // Tự động mở danh mục cha đầu tiên hoặc danh mục đang được chọn khi dữ liệu load xong
  useEffect(() => {
    if (categories.length > 0) {
      setExpandedIds((prev) => {
        const next = { ...prev };
        // Mở mục cha đầu tiên nếu chưa có mục nào mở
        if (Object.keys(next).length === 0 && categories[0]) {
          next[categories[0].id] = true;
        }
        // Nếu có selectedCategoryId đang thuộc mục con nào đó, tự động mở mục cha đó ra
        if (selectedCategoryId) {
          const parentWithSelected = categories.find(
            (p) => p.id === selectedCategoryId || p.children?.some((c) => c.id === selectedCategoryId)
          );
          if (parentWithSelected) {
            next[parentWithSelected.id] = true;
          }
        }
        return next;
      });
    }
  }, [categories, selectedCategoryId]);

  const toggleExpand = (id: string) => {
    setExpandedIds((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  // Chọn icon phù hợp dựa trên mã code danh mục từ backend
  const getCategoryIcon = (code: string) => {
    const upper = code.toUpperCase();
    if (upper.includes('TEXTBOOK') || upper.includes('BOOK')) {
      return <BookOpen className="w-3.5 h-3.5" />;
    }
    if (upper.includes('ELECTRONIC') || upper.includes('LAPTOP') || upper.includes('TECH')) {
      return <Monitor className="w-3.5 h-3.5" />;
    }
    if (upper.includes('DORM') || upper.includes('HOME') || upper.includes('HOUSE')) {
      return <Home className="w-3.5 h-3.5" />;
    }
    if (upper.includes('FASHION') || upper.includes('CLOTH')) {
      return <Shirt className="w-3.5 h-3.5" />;
    }
    if (upper.includes('VEHICLE') || upper.includes('BIKE') || upper.includes('MOTOR')) {
      return <Car className="w-3.5 h-3.5" />;
    }
    if (upper.includes('TOOL') || upper.includes('LAB') || upper.includes('STATIONERY')) {
      return <Wrench className="w-3.5 h-3.5" />;
    }
    if (upper.includes('STUDY') || upper.includes('GEN')) {
      return <GraduationCap className="w-3.5 h-3.5" />;
    }
    return <Layers className="w-3.5 h-3.5" />;
  };

  return (
    <aside className="w-60 flex-shrink-0 flex flex-col justify-between border-r border-slate-200/80 pr-4 h-full font-sans select-none">
      {/* ── 1. PHẦN ĐỈNH: TIÊU ĐỀ & TẤT CẢ TÀI LIỆU (CỐ ĐỊNH) ─────────────── */}
      <div className="flex-shrink-0 mb-2">
        <div className="mb-3">
          <h2 className="text-xs font-bold uppercase tracking-wider text-slate-400">
            HỒ SƠ PHÂN LOẠI
          </h2>
          <p className="text-[11px] text-slate-400 mt-0.5">
            Mục lục tài liệu sinh viên
          </p>
        </div>

        {/* NÚT XEM TẤT CẢ TÀI LIỆU (BỎ LỌC DANH MỤC) */}
        <button
          onClick={() => onSelectCategory(undefined)}
          className={`w-full text-left py-2 px-3 text-xs font-semibold rounded-xl transition-all flex items-center gap-2.5 cursor-pointer ${
            !selectedCategoryId
              ? 'bg-orange-500 text-white shadow-xs'
              : 'text-slate-700 hover:bg-slate-100/80'
          }`}
        >
          <Folder className="w-4 h-4" />
          <span>TẤT CẢ TÀI LIỆU</span>
        </button>
      </div>

      {/* ── 2. PHẦN THÂN: DANH MỤC CÂY THƯ MỤC (CUỘN ĐỘC LẬP) ───────────── */}
      <div className="flex-1 overflow-y-auto pr-1 min-h-0 space-y-1 py-1">
        {/* TRẠNG THÁI TẢI DANH MỤC */}
        {isLoading && (
          <div className="py-6 text-center text-xs text-slate-400 italic">
            Đang tải mục lục...
          </div>
        )}

        {isError && (
          <div className="py-4 text-center text-xs text-red-600 border border-red-200 rounded-xl p-2 bg-red-50/50">
            Không tải được danh mục từ máy chủ.
          </div>
        )}

        {/* DANH SÁCH MỤC CÂY THƯ MỤC NẠP 100% TỪ BACKEND */}
        {!isLoading && !isError && categories.length === 0 && (
          <div className="py-4 text-center text-xs text-slate-400 italic">
            Chưa có danh mục nào trong hệ thống.
          </div>
        )}

        {categories.map((cat) => {
          const hasChildren = cat.children && cat.children.length > 0;
          const isExpanded = !!expandedIds[cat.id];
          const isSelected = selectedCategoryId === cat.id;

          return (
            <div key={cat.id} className="text-xs">
              {/* DÒNG DANH MỤC CHA */}
              <div
                className={`flex items-center justify-between py-2 px-2.5 rounded-xl cursor-pointer transition-colors ${
                  isSelected
                    ? 'bg-orange-50 font-semibold text-orange-600 border border-orange-200/60'
                    : 'text-slate-700 hover:bg-slate-100/70 font-medium'
                }`}
                onClick={() => {
                  onSelectCategory(cat.id);
                  if (hasChildren) toggleExpand(cat.id);
                }}
              >
                <div className="flex items-center gap-2 truncate">
                  <div className={`w-6 h-6 rounded-lg flex items-center justify-center flex-shrink-0 ${
                    isSelected ? 'bg-orange-100 text-orange-600' : 'bg-slate-100 text-slate-600'
                  }`}>
                    {getCategoryIcon(cat.code)}
                  </div>
                  <span className="truncate">{cat.name}</span>
                </div>
                {hasChildren && (
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      toggleExpand(cat.id);
                    }}
                    className="p-0.5 text-slate-400 hover:text-slate-700 cursor-pointer"
                  >
                    {isExpanded ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                  </button>
                )}
              </div>

              {/* DANH SÁCH DANH MỤC CON (SUB-CATEGORIES) */}
              {hasChildren && isExpanded && (
                <div className="ml-5 pl-2.5 border-l border-slate-200 my-1 space-y-0.5">
                  {cat.children!.map((sub) => (
                    <button
                      key={sub.id}
                      onClick={() => onSelectCategory(sub.id)}
                      className={`w-full text-left py-1.5 px-2.5 text-xs rounded-lg block transition-colors cursor-pointer truncate ${
                        selectedCategoryId === sub.id
                          ? 'font-semibold text-orange-600 bg-orange-50'
                          : 'text-slate-500 hover:text-slate-800 hover:bg-slate-100/60'
                      }`}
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

      {/* ── 3. PHẦN ĐÁY: KHUNG ĐĂNG XUẤT CỐ ĐỊNH Ở DƯỚI CÙNG ─────────────── */}
      <div className="flex-shrink-0 pt-3 pb-1 border-t border-slate-200/80 mt-2 bg-slate-50/50">
        <button
          onClick={onLogout}
          disabled={isLoggingOut}
          className="w-full py-2 px-3 border border-slate-200 hover:border-slate-300 bg-white hover:bg-slate-50 font-medium text-xs rounded-xl text-slate-700 shadow-2xs active:scale-[0.99] transition-all flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
        >
          <LogOut className="w-3.5 h-3.5 text-slate-500" />
          <span>{isLoggingOut ? 'ĐANG THOÁT...' : 'ĐĂNG XUẤT'}</span>
        </button>
      </div>
    </aside>
  );

}
