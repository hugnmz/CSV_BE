import { useState, useEffect } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import CategorySidebar from '../components/layout/CategorySidebar';
import CommunitySidebar from '../components/layout/CommunitySidebar';
import PostComposer from '../components/feed/PostComposer';
import ListingFeed from '../components/feed/ListingFeed';
import CreateListingModal from '../components/feed/CreateListingModal';
import { useAuth } from '../hooks/useAuth';
import { authApi } from '../api/authApi';
import type { MarketPostFilter } from '../types/listing.types';

export default function HomePage() {
  const { clearAuth } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);

  // Bộ lọc danh mục & từ khóa tìm kiếm
  const [filter, setFilter] = useState<MarketPostFilter>({});

  // Lắng nghe thay đổi từ khóa từ Header (qua query param 'q')
  useEffect(() => {
    const q = searchParams.get('q');
    setFilter((prev) => ({
      ...prev,
      keyword: q ? q.trim() : undefined,
    }));
  }, [searchParams]);

  const handleLogout = async () => {
    setIsLoggingOut(true);
    try {
      await authApi.logout();
    } catch (err) {
      console.warn('Lỗi khi gọi API logout:', err);
    } finally {
      clearAuth();
      setIsLoggingOut(false);
      navigate('/login', { replace: true });
    }
  };

  return (
    <div className="flex-1 max-w-7xl mx-auto w-full px-4 sm:px-6 pt-4 pb-12 flex gap-6 lg:gap-8 items-start">
      {/* CỘT TRÁI: HỒ SƠ PHÂN LOẠI (Sticky cố định full chiều cao) */}
      <div className="sticky top-16 hidden md:block h-[calc(100vh-5rem)] pb-2 flex-shrink-0">
        <CategorySidebar
          selectedCategoryId={filter.categoryId}
          onSelectCategory={(categoryId) =>
            setFilter((prev) => ({ ...prev, categoryId }))
          }
          onLogout={handleLogout}
          isLoggingOut={isLoggingOut}
        />
      </div>


      {/* CỘT GIỮA: DÒNG TIN ĐĂNG VÔ TẬN */}
      <main className="flex-1 max-w-2xl mx-auto w-full">
        {/* Ô ghi chú nhanh */}
        <PostComposer onOpenModal={() => setIsCreateModalOpen(true)} />

        {/* Danh sách tin đăng vô tận */}
        <ListingFeed filter={filter} />
      </main>

      {/* CỘT PHẢI: KẾT NỐI CỘNG ĐỒNG (Sticky khi cuộn) */}
      <div className="hidden xl:block sticky top-16 max-h-[calc(100vh-5rem)]">
        <CommunitySidebar />
      </div>

      {/* Modal đăng tin mở từ PostComposer */}
      <CreateListingModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onSuccess={() => {
          setFilter({});
          setIsCreateModalOpen(false);
        }}
      />
    </div>
  );
}
