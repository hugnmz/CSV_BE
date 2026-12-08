import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { CategoryItem } from '../types/listing.types';

export const categoryApi = {
  /**
   * Lấy toàn bộ danh mục sản phẩm từ backend
   * Endpoint: GET /api/v1/categories
   */
  getAll: async (): Promise<CategoryItem[]> => {
    const res = await api.get<ApiResponse<CategoryItem[]>>('/categories');
    return res.data.data ?? [];
  },
};
