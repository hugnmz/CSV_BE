import { useEffect } from 'react';
import { useAuthStore } from '../stores/authStore';
import api from '../api/axiosInstance';
import type { ApiResponse, UserInfo } from '../types/api.types';

export function useAuth() {
  const { accessToken, user, isAuthenticated, setAuth, clearAuth } = useAuthStore();

  useEffect(() => {
    let cancelled = false;
    const version = useAuthStore.getState().sessionVersion;
    if (accessToken && !user) {
      api.get<ApiResponse<UserInfo>>('/auth/me')
        .then((res) => {
          if (!cancelled && useAuthStore.getState().sessionVersion === version && res.data.data) {
            setAuth(useAuthStore.getState().accessToken ?? accessToken, res.data.data);
          }
        })
        .catch(() => {
          if (!cancelled && useAuthStore.getState().sessionVersion === version) clearAuth();
        });
    }
    return () => { cancelled = true; };
  }, [accessToken, user, setAuth, clearAuth]);

  return { user, isAuthenticated, clearAuth };
}
