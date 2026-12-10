import { useState } from 'react';
import { Outlet, useNavigate, useSearchParams } from 'react-router-dom';
import Header from './Header';
import Footer from './Footer';
import CreateListingModal from '../feed/CreateListingModal';
import { useQueryClient } from '@tanstack/react-query';
import { ChatBoxModal } from '../chat/ChatBoxModal';
import { ConversationDrawer } from '../chat/ConversationDrawer';
import { CallViewport } from '../chat/CallViewport';

export default function MainLayout() {
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const currentKeyword = searchParams.get('q') ?? '';

  const handleSearchChange = (keyword: string) => {
    if (window.location.pathname === '/') {
      if (keyword.trim()) {
        setSearchParams({ q: keyword.trim() });
      } else {
        setSearchParams({});
      }
    } else {
      navigate(`/?q=${encodeURIComponent(keyword.trim())}`);
    }
  };

  const handleCreateSuccess = () => {
    void queryClient.invalidateQueries({ queryKey: ['listings'] });
    setIsCreateModalOpen(false);
  };

  return (
    <div className="flex min-h-screen flex-col bg-slate-50 font-sans text-slate-900 selection:bg-orange-500 selection:text-white">
      <Header
        searchKeyword={currentKeyword}
        onSearchChange={handleSearchChange}
        onOpenCreateModal={() => setIsCreateModalOpen(true)}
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
