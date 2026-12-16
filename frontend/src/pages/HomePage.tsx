import { useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { SlidersHorizontal, Users, X } from 'lucide-react';
import CategorySidebar, { CategoryTree } from '../components/layout/CategorySidebar';
import CommunitySidebar, { CommunityDirectory } from '../components/layout/CommunitySidebar';
import PostComposer from '../components/feed/PostComposer';
import ListingFeed from '../components/feed/ListingFeed';
import CreateListingModal from '../components/feed/CreateListingModal';
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '../components/ui';
import { useAuth } from '../hooks/useAuth';
import { authApi } from '../api/authApi';
import { categoryApi } from '../api/categoryApi';
import type { MarketPostFilter } from '../types/listing.types';

export default function HomePage() {
  const { clearAuth } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();

  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [selectedCategoryId, setSelectedCategoryId] = useState<string | undefined>(undefined);
  const [categorySheetOpen, setCategorySheetOpen] = useState(false);
  const [communitySheetOpen, setCommunitySheetOpen] = useState(false);

  const keyword = searchParams.get('q')?.trim() || undefined;

  const filter: MarketPostFilter = useMemo(
    () => ({
      categoryId: selectedCategoryId,
      keyword,
    }),
    [selectedCategoryId, keyword],
  );

  const { data: rawCategories = [] } = useQuery({
    queryKey: ['categories'],
    queryFn: categoryApi.getAll,
    staleTime: 5 * 60 * 1000,
  });

  const activeCategoryName = useMemo(() => {
    if (!selectedCategoryId) return null;
    return rawCategories.find((c) => c.id === selectedCategoryId)?.name ?? null;
  }, [rawCategories, selectedCategoryId]);

  const handleLogout = async () => {
    setIsLoggingOut(true);
    try {
      await authApi.logout();
    } catch {
      // Vẫn xóa phiên cục bộ nếu kết nối bị gián đoạn
    } finally {
      clearAuth();
      setIsLoggingOut(false);
      navigate('/login', { replace: true });
    }
  };

  const handleClearKeyword = () => {
    setSearchParams({});
  };

  return (
    <div className="mx-auto w-full max-w-7xl flex-1 px-4 py-5 sm:px-6 lg:px-8 lg:py-6">
      {/* Thanh tiện ích Mobile / Tablet (< xl) */}
      <div className="mb-4 flex flex-wrap items-center gap-2 xl:hidden">
        <button
          type="button"
          onClick={() => setCategorySheetOpen(true)}
          className="inline-flex min-h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-3.5 text-sm font-medium text-slate-700 shadow-2xs transition-colors hover:bg-slate-50 lg:hidden"
        >
          <SlidersHorizontal className="h-4 w-4 text-slate-500" aria-hidden="true" />
          <span>{activeCategoryName ?? 'Danh mục'}</span>
        </button>

        <button
          type="button"
          onClick={() => setCommunitySheetOpen(true)}
          className="inline-flex min-h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-3.5 text-sm font-medium text-slate-700 shadow-2xs transition-colors hover:bg-slate-50"
        >
          <Users className="h-4 w-4 text-slate-500" aria-hidden="true" />
          <span>Cộng đồng</span>
        </button>

        {activeCategoryName && (
          <button
            type="button"
            onClick={() => setSelectedCategoryId(undefined)}
            className="inline-flex min-h-9 items-center gap-1 rounded-full border border-orange-200 bg-orange-50 px-3 text-xs font-semibold text-orange-700 hover:bg-orange-100"
          >
            <span>{activeCategoryName}</span>
            <X className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
      </div>

      {/* Bố cục lưới 3 cột đối xứng chuẩn */}
      <div className="grid grid-cols-1 items-start gap-6 lg:grid-cols-[240px_minmax(0,1fr)] xl:grid-cols-[240px_minmax(0,1fr)_280px]">
        {/* Cột trái: Danh mục (Desktop >= lg) */}
        <div className="sticky top-20 hidden h-[calc(100vh-6rem)] lg:block">
          <CategorySidebar
            selectedCategoryId={selectedCategoryId}
            onSelectCategory={setSelectedCategoryId}
            onLogout={() => void handleLogout()}
            isLoggingOut={isLoggingOut}
          />
        </div>

        {/* Cột giữa: Feed chính */}
        <main className="min-w-0 w-full space-y-4">
          {keyword && (
            <div className="flex items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-sm">
              <p className="truncate text-slate-600">
                Kết quả cho <span className="font-semibold text-slate-900">“{keyword}”</span>
              </p>
              <button
                type="button"
                onClick={handleClearKeyword}
                className="inline-flex shrink-0 items-center gap-1 text-xs font-semibold text-orange-600 hover:underline"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Xóa lọc</span>
              </button>
            </div>
          )}

          <PostComposer onOpenModal={() => setIsCreateModalOpen(true)} />

          <ListingFeed filter={filter} />
        </main>

        {/* Cột phải: Cộng đồng (Desktop >= xl) */}
        <div className="sticky top-20 hidden max-h-[calc(100vh-6rem)] overflow-y-auto xl:block">
          <CommunitySidebar />
        </div>
      </div>

      {/* Sheet Danh mục trên Mobile / Tablet */}
      <Sheet open={categorySheetOpen} onOpenChange={setCategorySheetOpen}>
        <SheetContent side="left" className="p-0">
          <SheetHeader>
            <SheetTitle>Danh mục</SheetTitle>
          </SheetHeader>
          <div className="min-h-0 flex-1 p-4">
            <CategoryTree
              selectedCategoryId={selectedCategoryId}
              onSelectCategory={(catId) => {
                setSelectedCategoryId(catId);
                setCategorySheetOpen(false);
              }}
              onLogout={() => {
                setCategorySheetOpen(false);
                void handleLogout();
              }}
              isLoggingOut={isLoggingOut}
            />
          </div>
        </SheetContent>
      </Sheet>

      {/* Sheet Cộng đồng trên Mobile / Tablet */}
      <Sheet open={communitySheetOpen} onOpenChange={setCommunitySheetOpen}>
        <SheetContent side="right" className="p-0">
          <SheetHeader>
            <SheetTitle>Cộng đồng sinh viên</SheetTitle>
          </SheetHeader>
          <div className="min-h-0 flex-1 overflow-y-auto p-4">
            <CommunityDirectory onNavigate={() => setCommunitySheetOpen(false)} />
          </div>
        </SheetContent>
      </Sheet>

      {/* Modal đăng tin */}
      <CreateListingModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onSuccess={() => {
          setSelectedCategoryId(undefined);
          void queryClient.invalidateQueries({ queryKey: ['listings'] });
          setIsCreateModalOpen(false);
        }}
      />
    </div>
  );
}
