import { useEffect } from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

// Layout chung
import MainLayout from './components/layout/MainLayout';

// Pages
import LoginPage from './pages/LoginPage';
import GoogleCallbackPage from './pages/GoogleCallbackPage';
import HomePage from './pages/HomePage';
import ProfilePage from './pages/ProfilePage';
import EditProfilePage from './pages/EditProfilePage';
import ListingDetailPage from './pages/ListingDetailPage';

// Guards & auth
import ProtectedRoute from './components/ProtectedRoute';
import { useAuthStore } from './stores/authStore';
import { authApi } from './api/authApi';

import { ChatRealtimeProvider } from './components/chat/ChatRealtimeProvider';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 30_000,
    },
  },
});

export default function App() {
  const { setAuth, setInitializing } = useAuthStore();

  // Khôi phục phiên đăng nhập khi F5 (dùng HttpOnly cookie refresh_token)
  useEffect(() => {
    if (window.location.pathname === '/auth/callback') {
      setInitializing(false);
      return;
    }
    let cancelled = false;
    const version = useAuthStore.getState().sessionVersion;

    // xin lại token khi f5 vì accessToken lưu ở RAM và bị xóa khi F5
    authApi
      .refreshToken()
      .then((data) => {
        if (!cancelled && useAuthStore.getState().sessionVersion === version) {
          setAuth(data.accessToken, data.user);
        }
      })
      .catch(() => {
        if (!cancelled && useAuthStore.getState().sessionVersion === version) setInitializing(false);
      });
    return () => { cancelled = true; };
  }, [setAuth, setInitializing]);

  return (
    <QueryClientProvider client={queryClient}>
      <ChatRealtimeProvider>
        <BrowserRouter>
          <Routes>
            {/* ── 1. CÁC ROUTE XÁC THỰC RIÊNG BIỆT (Không có Header/Footer) ─ */}
            <Route path="/login" element={<LoginPage />} />
            <Route path="/auth/callback" element={<GoogleCallbackPage />} />

            {/* ── 2. CÁC TRANG CỦA ỨNG DỤNG (DÙNG CHUNG HEADER + FOOTER QUA MAINLAYOUT) ── */}
            <Route element={<MainLayout />}>
              {/* Chi tiết tin đăng (SC-13): Ai cũng xem được */}
              <Route path="/listings/:id" element={<ListingDetailPage />} />

              {/* Hồ sơ người dùng (SC-09): Ai cũng xem được */}
              <Route path="/users/:userId" element={<ProfilePage />} />

              {/* Chỉnh sửa hồ sơ cá nhân (SC-10): Yêu cầu đăng nhập */}
              <Route
                  path="/users/:userId/edit"
                  element={
                    <ProtectedRoute>
                      <EditProfilePage />
                    </ProtectedRoute>
                  }
              />

              {/* Trang chủ (SC-00b): Yêu cầu đăng nhập */}
              <Route
                  path="/"
                  element={
                    <ProtectedRoute>
                      <HomePage />
                    </ProtectedRoute>
                  }
              />

              {/* Điều hướng mặc định */}
              <Route
                  path="*"
                  element={
                    <ProtectedRoute>
                      <HomePage />
                    </ProtectedRoute>
                  }
              />
            </Route>
          </Routes>
        </BrowserRouter>
      </ChatRealtimeProvider>
    </QueryClientProvider>
  );
}
