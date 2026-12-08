import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type {
  MarketPostSummary,
  MarketPostDetail,
  CursorPageResponse,
  MarketPostFilter,
  CommentItem,
} from '../types/listing.types';

/**
 * Listing API — maps to BE ListingsController (/api/v1/listings)
 */
export const listingApi = {
  /**
   * Feed chính — Infinite Scroll với Cursor & Filter
   * GET /api/v1/listings
   */
  getListings: async (filter: MarketPostFilter = {}): Promise<CursorPageResponse<MarketPostSummary>> => {
    const res = await api.get<ApiResponse<CursorPageResponse<MarketPostSummary>>>('/listings', {
      params: filter,
    });
    return res.data.data ?? { content: [], nextCursor: null, hasNext: false, pageSize: 20 };
  },

  /**
   * Chi tiết tin đăng (UC-11) — tăng view count, Redis dedup
   * GET /api/v1/listings/{id}
   */
  getListingDetail: async (id: string): Promise<MarketPostDetail> => {
    const res = await api.get<ApiResponse<MarketPostDetail>>(`/listings/${id}`);
    if (!res.data.data) throw new Error('Không tìm thấy tin đăng');
    return res.data.data;
  },

  /**
   * Danh sách bình luận của tin đăng (UC-23)
   * GET /api/v1/listings/{listingId}/comments
   */
  getComments: async (listingId: string, page = 0, size = 20): Promise<CommentItem[]> => {
    const res = await api.get<ApiResponse<{ content: CommentItem[] }>>(
      `/listings/${listingId}/comments`,
      { params: { page, size } },
    );
    return res.data.data?.content ?? [];
  },

  /**
   * Đăng bình luận mới (UC-23)
   * POST /api/v1/listings/{listingId}/comments
   */
  createComment: async (listingId: string, content: string, parentId?: string): Promise<CommentItem> => {
    const res = await api.post<ApiResponse<CommentItem>>(`/listings/${listingId}/comments`, {
      content,
      parentId,
    });
    if (!res.data.data) throw new Error(res.data.message || 'Không thể gửi bình luận');
    return res.data.data;
  },

  /**
   * Tạo tin đăng mới (UC-09)
   * POST /api/v1/listings
   */
  createListing: async (data: {
    title: string;
    description: string;
    price: number;
    categoryId: string;
    schoolId: string;
    locationId?: string;
    mediaAssetIds?: string[];
    textbookDetail?: {
      courseCode?: string;
      lecturerName?: string;
      edition?: string;
    };
  }): Promise<MarketPostDetail> => {
    const res = await api.post<ApiResponse<MarketPostDetail>>('/listings', data);
    if (!res.data.data) throw new Error('Tạo tin đăng thất bại');
    return res.data.data;
  },

  /**
   * Ẩn hoặc hiện lại bài đăng (PATCH /api/v1/listings/{id}/visibility)
   * Có kiểm soát optimistic locking theo version.
   */
  updateVisibility: async (id: string, hidden: boolean, version: number): Promise<void> => {
    await api.patch<ApiResponse<void>>(`/listings/${id}/visibility`, { hidden, version });
  },

  /**
   * Xóa bài đăng vĩnh viễn (DELETE /api/v1/listings/{id})
   * Backend sẽ trả 409 LISTING_HAS_TRANSACTIONS nếu bài đã có lịch sử giao dịch.
   */
  deleteListing: async (id: string): Promise<void> => {
    await api.delete<ApiResponse<void>>(`/listings/${id}`);
  },
};