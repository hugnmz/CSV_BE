// ─── Wrapper chung cho mọi response từ Spring Boot backend ───────────────────
export interface ApiResponse<T> {
  success: boolean;
  status: number;
  errorCode?: number | null;
  requestId: string;
  timestamp: string;
  message: string;
  path: string;
  data: T | null;
  errors: Record<string, string> | string | null;
  duration: string | null;
}

// ─── User từ /auth/me (dùng trong AuthStore, token payload) ──────────────────
export interface UserInfo {
  id: string;
  email: string;
  fullName: string;
  avatarUrl: string | null;
  reputationScore: number;
  verifiedStudent: boolean;
  status: string;
  roles: string[];
  schoolCode?: string | null;
  schoolName?: string | null;
}

// ─── Auth response sau Google OAuth callback ─────────────────────────────────
export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserInfo;
}
