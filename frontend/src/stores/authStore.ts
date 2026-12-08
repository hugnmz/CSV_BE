import { create } from 'zustand';
import type { UserInfo } from '../types/api.types';

interface AuthState {
  sessionVersion: number;
  accessToken: string | null;
  user: UserInfo | null;
  isAuthenticated: boolean;
  isInitializing: boolean;
  setAuth: (accessToken: string, user: UserInfo) => void;
  setAccessToken: (accessToken: string) => void;
  setInitializing: (isInitializing: boolean) => void;
  clearAuth: () => void;
}

/**
 * Enterprise Auth Store (In-Memory AccessToken Pattern)
 * AccessToken được giữ trong RAM; cách này không bảo vệ trước mã XSS đang chạy.
 * RefreshToken được lưu dưới dạng HTTP-Only Cookie từ Spring Boot Backend.
 */
export const useAuthStore = create<AuthState>((set) => ({
  sessionVersion: 0,
  accessToken: null,
  user: null,
  isAuthenticated: false,
  isInitializing: true,

  setAuth: (accessToken, user) =>
    set((state) => ({
      sessionVersion: state.sessionVersion + (state.user?.id === user.id && state.isAuthenticated ? 0 : 1),
      accessToken,
      user,
      isAuthenticated: true,
      isInitializing: false,
    })),

  setAccessToken: (accessToken) =>
    set((state) => ({
      accessToken,
      isAuthenticated: true,
      user: state.user,
      isInitializing: false,
    })),

  setInitializing: (isInitializing) =>
    set({ isInitializing }),

  clearAuth: () =>
    set((state) => ({
      sessionVersion: state.sessionVersion + 1,
      accessToken: null,
      user: null,
      isAuthenticated: false,
      isInitializing: false,
    })),
}));

