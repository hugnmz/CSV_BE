import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { PublicProfile, MyProfile, UpdateProfilePayload } from '../types/account.types';
import type { MarketPostSummary } from '../types/listing.types';

/**
 * Account API — maps to BE AccountController (/api/v1/users)
 */
export const accountApi = {
  /**
   * Lấy hồ sơ công khai của bất kỳ ai (không cần đăng nhập)
   * GET /api/v1/users/{userId}
   */
  getPublicProfile: async (userId: string): Promise<PublicProfile> => {
    const res = await api.get<ApiResponse<PublicProfile>>(`/users/${userId}`);
    if (!res.data.data) throw new Error('Không tìm thấy người dùng');
    return res.data.data;
  },

  /**
   * Lấy hồ sơ của bản thân (cần JWT)
   * GET /api/v1/users/me
   */
  getMyProfile: async (): Promise<MyProfile> => {
    const res = await api.get<ApiResponse<MyProfile>>('/users/me');
    if (!res.data.data) throw new Error('Không thể tải hồ sơ');
    return res.data.data;
  },

  /**
   * Cập nhật hồ sơ bản thân (cần JWT)
   * PATCH /api/v1/users/me
   */
  updateMyProfile: async (payload: UpdateProfilePayload): Promise<MyProfile> => {
    const res = await api.patch<ApiResponse<MyProfile>>('/users/me', payload);
    if (!res.data.data) throw new Error('Cập nhật hồ sơ thất bại');
    return res.data.data;
  },

  /**
   * Lấy danh sách tin đăng của người bán (dùng lại endpoint ListingsController)
   * GET /api/v1/listings/users/{sellerId}
   */
  getSellerListings: async (
    sellerId: string,
    page = 0,
    size = 12,
  ): Promise<{ content: MarketPostSummary[]; totalElements: number; totalPages: number }> => {
    const res = await api.get<
      ApiResponse<{ content: MarketPostSummary[]; totalElements: number; totalPages: number }>
    >(`/listings/users/${sellerId}`, { params: { page, size } });
    return res.data.data ?? { content: [], totalElements: 0, totalPages: 0 };
  },
};
