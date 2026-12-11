import api from './axiosInstance';
import type { ApiResponse, PageResponse } from '../types/api.types';
import type {
  PublicProfile,
  MyProfile,
  UpdateProfilePayload,
  UserSearchItem,
} from '../types/account.types';
import type { MarketPostStatus, MarketPostSummary } from '../types/listing.types';

const EMPTY_PAGE = <T,>(size: number): PageResponse<T> => ({
  items: [],
  page: 0,
  size,
  totalItems: 0,
  totalPages: 0,
  hasNext: false,
  hasPrevious: false,
});

/**
 * Account API — maps to BE AccountController (/api/v1/users)
 */
export const accountApi = {
  /** Lấy hồ sơ công khai của bất kỳ ai (GET /api/v1/users/{userId}) */
  getPublicProfile: async (userId: string): Promise<PublicProfile> => {
    const res = await api.get<ApiResponse<PublicProfile>>(`/users/${userId}`);
    if (!res.data.data) throw new Error('Không tìm thấy người dùng');
    return res.data.data;
  },

  /** Lấy hồ sơ của bản thân (GET /api/v1/users/me) */
  getMyProfile: async (): Promise<MyProfile> => {
    const res = await api.get<ApiResponse<MyProfile>>('/users/me');
    if (!res.data.data) throw new Error('Không thể tải hồ sơ');
    return res.data.data;
  },

  /** Cập nhật hồ sơ bản thân (PATCH /api/v1/users/me) */
  updateMyProfile: async (payload: UpdateProfilePayload): Promise<MyProfile> => {
    const res = await api.patch<ApiResponse<MyProfile>>('/users/me', payload);
    if (!res.data.data) throw new Error('Cập nhật hồ sơ thất bại');
    return res.data.data;
  },

  /** Tìm kiếm người dùng theo tên không dấu và trường (GET /api/v1/users/search) */
  searchUsers: async (
    params: { q?: string; schoolId?: string; page?: number; size?: number },
    signal?: AbortSignal,
  ): Promise<PageResponse<UserSearchItem>> => {
    const size = params.size ?? 8;
    const res = await api.get<ApiResponse<PageResponse<UserSearchItem>>>('/users/search', {
      params: {
        q: params.q?.trim() || undefined,
        schoolId: params.schoolId || undefined,
        page: params.page ?? 0,
        size,
      },
      signal,
    });
    return res.data.data ?? EMPTY_PAGE<UserSearchItem>(size);
  },

  /** Lấy danh sách tin đăng của người bán theo trạng thái (GET /api/v1/listings/users/{sellerId}) */
  getSellerListings: async (
    sellerId: string,
    page = 0,
    size = 12,
    status: MarketPostStatus = 'ACTIVE',
  ): Promise<PageResponse<MarketPostSummary>> => {
    const res = await api.get<ApiResponse<PageResponse<MarketPostSummary>>>(
      `/listings/users/${sellerId}`,
      { params: { status, page, size } },
    );
    return res.data.data ?? EMPTY_PAGE<MarketPostSummary>(size);
  },
};
