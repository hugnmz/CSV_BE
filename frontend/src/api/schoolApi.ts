import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { CursorPageResponse } from '../types/listing.types';

export interface PeerUser {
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

export const schoolApi = {
  /**
   * Lấy danh sách đồng môn cùng trường theo Cursor
   * Endpoint: GET /api/v1/schools/my/peers
   */
  getMyPeers: async (
    cursor?: string,
    limit = 3
  ): Promise<CursorPageResponse<PeerUser>> => {
    const res = await api.get<ApiResponse<CursorPageResponse<PeerUser>>>(
      '/schools/my/peers',
      {
        params: { cursor, limit },
      }
    );
    return (
      res.data.data ?? {
        content: [],
        nextCursor: null,
        hasNext: false,
        pageSize: limit,
      }
    );
  },
};
