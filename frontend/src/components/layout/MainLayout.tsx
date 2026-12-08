import { useState } from 'react';
import { Outlet, useNavigate, useSearchParams } from 'react-router-dom';
import Header from './Header';
import Footer from './Footer';
import CreateListingModal from '../feed/CreateListingModal';
import { useQueryClient } from '@tanstack/react-query';
import { ChatBoxModal } from '../chat/ChatBoxModal';
import { ConversationDrawer } from '../chat/ConversationDrawer';

export default function MainLayout() {
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const currentKeyword = searchParams.get('q') ?? '';

  const handleSearchChange = (keyword: string) => {
    // Nếu đang ở trang chủ, cập nhật query param 'q'
    if (window.location.pathname === '/') {
      if (keyword.trim()) {
        setSearchParams({ q: keyword.trim() });
      } else {
        setSearchParams({});
      }
    } else {
      // Nếu ở trang khác, điều hướng về trang chủ kèm theo param 'q'
      navigate(`/?q=${encodeURIComponent(keyword.trim())}`);
    }
  };

  const handleCreateSuccess = () => {
    // Làm mới danh sách tin đăng ở mọi nơi
    queryClient.invalidateQueries({ queryKey: ['listings'] });
    setIsCreateModalOpen(false);
  };

  return (
    <div className="min-h-screen flex flex-col bg-slate-50 font-sans text-slate-900 selection:bg-orange-500 selection:text-white">
      {/* 1. HEADER DÙNG CHUNG TOÀN HỆ THỐNG */}
      <Header
        searchKeyword={currentKeyword}
        onSearchChange={handleSearchChange}
        onOpenCreateModal={() => setIsCreateModalOpen(true)}
      />

      {/* 2. PHẦN NỘI DUNG TỪNG TRANG */}
      <div className="flex-1 flex flex-col">
        <Outlet />
      </div>

      {/* 3. FOOTER DÙNG CHUNG TOÀN HỆ THỐNG */}
      <Footer />

      {/* 4. MODAL ĐĂNG TIN TOÀN HỆ THỐNG (Mở được từ bất kỳ trang nào) */}
      <CreateListingModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onSuccess={handleCreateSuccess}
      />

      {/* 5. KHUNG CHAT & HỘP THƯ TOÀN HỆ THỐNG */}
      <ChatBoxModal />
      <ConversationDrawer />
    </div>
  );
}
