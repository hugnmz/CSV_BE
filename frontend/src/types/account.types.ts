// ─── Account / Profile types (map với BE AccountController) ──────────────────

/** Hồ sơ công khai — GET /api/v1/users/{userId} */
export interface PublicProfile {
  id: string;
  fullName: string;
  avatarUrl: string | null;
  reputationScore: number;
  verifiedStudent: boolean;
  schoolName: string | null;
  joinedAt: string;
  totalListings: number;
  soldListings: number;
}

/** Hồ sơ của bản thân — GET /api/v1/users/me */
export interface MyProfile {
  id: string;
  email: string;
  fullName: string;
  avatarUrl: string | null;
  reputationScore: number;
  verifiedStudent: boolean;
  schoolId: string | null;
  schoolName: string | null;
  joinedAt: string;
  /** NONE | PENDING | APPROVED | REJECTED */
  verificationStatus: string;
  totalListings: number;
  soldListings: number;
  hiddenListings: number;
}

/** Kết quả tìm kiếm người dùng — GET /api/v1/users/search (không chứa email) */
export interface UserSearchItem {
  id: string;
  fullName: string;
  avatarUrl: string | null;
  schoolId: string | null;
  schoolName: string | null;
  verifiedStudent: boolean;
  reputationScore: number;
}

/** PATCH /api/v1/users/me */
export interface UpdateProfilePayload {
  fullName: string;
  schoolId?: string | null;
  avatarMediaAssetId?: string | null;
}
