import api from './axiosInstance';
import type { ApiResponse, PageResponse } from '../types/api.types';
import type {
  MarketPostSummary,
  MarketPostDetail,
  CursorPageResponse,
  MarketPostFilter,
  CommentItem,
  CommentDeleteResult,
  UpdateListingPayload,
} from '../types/listing.types';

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
 * Listing API — maps to BE ListingsController & CommentController (/api/v1/listings)
 */
export const listingApi = {
  /** Feed chính — Infinite Scroll với Cursor & Filter */
  getListings: async (filter: MarketPostFilter = {}): Promise<CursorPageResponse<MarketPostSummary>> => {
    const res = await api.get<ApiResponse<CursorPageResponse<MarketPostSummary>>>('/listings', {
      params: filter,
    });
    return res.data.data ?? { content: [], nextCursor: null, hasNext: false, pageSize: 20 };
  },

  /** Chi tiết tin đăng (UC-11) — tăng view count, Redis dedup */
  getListingDetail: async (id: string): Promise<MarketPostDetail> => {
    const res = await api.get<ApiResponse<MarketPostDetail>>(`/listings/${id}`);
    if (!res.data.data) throw new Error('Không tìm thấy tin đăng');
    return res.data.data;
  },

  /** Danh sách bình luận gốc (tầng 0) kèm replyCount (UC-23) */
  getComments: async (listingId: string, page = 0, size = 15): Promise<PageResponse<CommentItem>> => {
    const res = await api.get<ApiResponse<PageResponse<CommentItem>>>(
      `/listings/${listingId}/comments`,
      { params: { page, size } },
    );
    return res.data.data ?? EMPTY_PAGE<CommentItem>(size);
  },

  /** Lazy-load phản hồi trực tiếp của một bình luận cha */
  getCommentReplies: async (
    listingId: string,
    parentId: string,
    page = 0,
    size = 10,
  ): Promise<PageResponse<CommentItem>> => {
    const res = await api.get<ApiResponse<PageResponse<CommentItem>>>(
      `/listings/${listingId}/comments/${parentId}/replies`,
      { params: { page, size } },
    );
    return res.data.data ?? EMPTY_PAGE<CommentItem>(size);
  },

  /** Đăng bình luận / phản hồi mới (UC-23) */
  createComment: async (listingId: string, content: string, parentId?: string): Promise<CommentItem> => {
    const res = await api.post<ApiResponse<CommentItem>>(`/listings/${listingId}/comments`, {
      content,
      parentId: parentId ?? null,
    });
    if (!res.data.data) throw new Error(res.data.message || 'Không thể gửi bình luận');
    return res.data.data;
  },

  /** Chỉnh sửa bình luận (chính chủ) */
  updateComment: async (listingId: string, commentId: string, content: string): Promise<CommentItem> => {
    const res = await api.patch<ApiResponse<CommentItem>>(
      `/listings/${listingId}/comments/${commentId}`,
      { content },
    );
    if (!res.data.data) throw new Error(res.data.message || 'Không thể sửa bình luận');
    return res.data.data;
  },

  /** Xóa bình luận (tác giả, chủ bài hoặc Admin) */
  deleteComment: async (listingId: string, commentId: string): Promise<CommentDeleteResult> => {
    const res = await api.delete<ApiResponse<CommentDeleteResult>>(
      `/listings/${listingId}/comments/${commentId}`,
    );
    return res.data.data ?? { id: commentId, hasReplies: false };
  },

  /** Tạo tin đăng mới (UC-09) */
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

  /** Cập nhật tin đăng (UC-12) — kiểm soát Optimistic Locking bằng version */
  updateListing: async (id: string, payload: UpdateListingPayload): Promise<MarketPostDetail> => {
    const res = await api.patch<ApiResponse<MarketPostDetail>>(`/listings/${id}`, payload);
    if (!res.data.data) throw new Error(res.data.message || 'Cập nhật tin đăng thất bại');
    return res.data.data;
  },

  /** Đánh dấu tin đăng đã bán (UC-14) */
  markAsSold: async (id: string, version: number): Promise<MarketPostDetail> => {
    const res = await api.patch<ApiResponse<MarketPostDetail>>(`/listings/${id}/mark-sold`, { version });
    if (!res.data.data) throw new Error(res.data.message || 'Không thể đánh dấu đã bán');
    return res.data.data;
  },

  /** Ẩn hoặc hiện lại bài đăng (PATCH /api/v1/listings/{id}/visibility) */
  updateVisibility: async (id: string, hidden: boolean, version: number): Promise<void> => {
    await api.patch<ApiResponse<void>>(`/listings/${id}/visibility`, { hidden, version });
  },

  /** Xóa bài đăng vĩnh viễn (DELETE /api/v1/listings/{id}) */
  deleteListing: async (id: string): Promise<void> => {
    await api.delete<ApiResponse<void>>(`/listings/${id}`);
  },
};
