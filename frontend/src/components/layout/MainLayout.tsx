import { useState } from 'react';
import { Outlet, useNavigate, useSearchParams } from 'react-router-dom';
import Header from './Header';
import Footer from './Footer';
import CreateListingModal from '../feed/CreateListingModal';
import { useQueryClient } from '@tanstack/react-query';
import { ChatBoxModal } from '../chat/ChatBoxModal';
import { ConversationDrawer } from '../chat/ConversationDrawer';
import { CallViewport } from '../chat/CallViewport';
import { useAuth } from '../../hooks/useAuth';
import { authApi } from '../../api/authApi';

export default function MainLayout() {
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { clearAuth } = useAuth();

  const currentKeyword = searchParams.get('q') ?? '';

  const handleSearchChange = (keyword: string) => {
    const trimmed = keyword.trim();
    if (window.location.pathname === '/') {
      if (trimmed) {
        setSearchParams({ q: trimmed });
      } else {
        setSearchParams({});
      }
    } else {
      navigate(trimmed ? `/?q=${encodeURIComponent(trimmed)}` : '/');
    }
  };

  const handleCreateSuccess = () => {
    void queryClient.invalidateQueries({ queryKey: ['listings'] });
    setIsCreateModalOpen(false);
  };

  const handleLogout = async () => {
    if (isLoggingOut) return;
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

  return (
    <div className="flex min-h-screen flex-col bg-slate-50 font-sans text-slate-900 selection:bg-orange-600 selection:text-white">
      <Header
        searchKeyword={currentKeyword}
        onSearchChange={handleSearchChange}
        onOpenCreateModal={() => setIsCreateModalOpen(true)}
        onLogout={() => void handleLogout()}
        isLoggingOut={isLoggingOut}
      />

      <div className="flex flex-1 flex-col">
        <Outlet />
      </div>

      <Footer />

      <CreateListingModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onSuccess={handleCreateSuccess}
      />

      <ChatBoxModal />
      <ConversationDrawer />
      <CallViewport />
    </div>
  );
}
