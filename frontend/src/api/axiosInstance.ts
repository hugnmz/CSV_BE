import axios, { CanceledError } from 'axios';
import { useAuthStore } from '../stores/authStore';
import type { ApiResponse, AuthResponse } from '../types/api.types';
import { withAuthCookieLock } from './authCookieLock';

declare module 'axios' {
  interface InternalAxiosRequestConfig {
    authVersion?: number;
    authRetry?: boolean;
  }
}

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8089/api/v1',
  withCredentials: true,
  headers: { 'Content-Type': 'application/json' },
});


// kiểm tra version ở các phiên khác nhau thì cancel
function assertCurrent(version: number | undefined): void {
  if (version !== useAuthStore.getState().sessionVersion) {
    throw new CanceledError('Authentication session changed');
  }
}

api.interceptors.request.use((config) => {
  const auth = useAuthStore.getState();
  config.authVersion ??= auth.sessionVersion;
  assertCurrent(config.authVersion);
  if (auth.accessToken) config.headers.Authorization = `Bearer ${auth.accessToken}`;
  else config.headers.delete('Authorization');
  return config;
});

// gom chung refresh 1 promise
let refreshFlight: { version: number; promise: Promise<AuthResponse> } | undefined;

// ép các thao tác thay đổi http only phải xếp hàng
export function mutateAuthCookie<T>(operation: () => Promise<T>): Promise<T> {
  const version = useAuthStore.getState().sessionVersion;
  return withAuthCookieLock(async () => {
    assertCurrent(version);
    const result = await operation();
    assertCurrent(version);
    return result;
  });
}

/** Bootstrap and interceptor share the same flight, including React StrictMode remounts. */
export function refreshAuthSession(version = useAuthStore.getState().sessionVersion): Promise<AuthResponse> {
  assertCurrent(version);
  if (refreshFlight?.version === version) return refreshFlight.promise;
  const promise = mutateAuthCookie(() => api.post<ApiResponse<AuthResponse>>('/auth/refresh-token', undefined, { timeout: 15000 }))
    .then((response) => {
      assertCurrent(version);
      const data = response.data.data;
      if (!response.data.success || !data?.accessToken) throw new Error('Invalid refresh response');
      return data;
    })
    .finally(() => {
      if (refreshFlight?.promise === promise) refreshFlight = undefined;
    });
  refreshFlight = { version, promise };
  return promise;
}

export async function refreshAccessToken(version = useAuthStore.getState().sessionVersion): Promise<string> {
  try {
    const data = await refreshAuthSession(version);
    assertCurrent(version);
    useAuthStore.getState().setAccessToken(data.accessToken);
    return data.accessToken;
  } catch (error: unknown) {
    // Offline/server failure must preserve the account and its durable pending messages.
    if (version === useAuthStore.getState().sessionVersion && axios.isAxiosError(error)
        && (error.response?.status === 401 || error.response?.status === 403)) {
      useAuthStore.getState().clearAuth();
    }
    throw error;
  }
}

api.interceptors.response.use(
  (response) => {
    assertCurrent(response.config.authVersion);
    return response;
  },
  async (error: unknown) => {
    if (!axios.isAxiosError(error) || !error.config) throw error;
    const request = error.config;
    assertCurrent(request.authVersion);
    const authEndpoint = /\/auth\/(refresh-token|logout|google)(\/|$)/.test(request.url ?? '');
    if (error.response?.status !== 401 || request.authRetry || authEndpoint) throw error;
    request.authRetry = true;
    // Another concurrent request may already have refreshed this session.
    const currentToken = useAuthStore.getState().accessToken;
    if (!currentToken || request.headers.Authorization === `Bearer ${currentToken}`) {
      await refreshAccessToken(request.authVersion!);
    }
    assertCurrent(request.authVersion);
    return api(request);
  }
);

export default api;
