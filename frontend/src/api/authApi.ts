// gom toàn bộ hàm giao tiếp HTTP với

import api, { mutateAuthCookie, refreshAuthSession } from './axiosInstance';
import type { ApiResponse, AuthResponse, UserInfo } from '../types/api.types';


/*
lấy URL chuyển hướng đăng nhập gg OAuth2 từ Backend
Endpoint: GET /api/v1/auth/google/url
 */
export const authApi = {
    getGoogleUrl: async () : Promise<string> => {
        const response = await api.get<ApiResponse<string>>('/auth/google/url');

        if(!response.data.success || !response.data.data){
            throw new Error(response.data.message || 'Không lấy được Google Authorization URL');
        }

        return response.data.data;
    },

    /**
     * 2. Gửi Authorization Code nhận từ Google để đăng nhập/đăng ký
     * Endpoint: POST /api/v1/auth/google/callback
     */
    loginWithGoogleCode: async (code:string): Promise<AuthResponse> => {
        const response = await mutateAuthCookie(() => api.post<ApiResponse<AuthResponse>>('/auth/google/callback', {code}, { timeout: 15000 }));

        if (!response.data.success || !response.data.data) {
            throw new Error(response.data.message || 'Xác thực đăng nhập Google thất bại');
        }
        return response.data.data;
    },

    /**
     * 3. Lấy thông tin chi tiết người dùng đang đăng nhập
     * Endpoint: GET /api/v1/auth/me
     */
    getCurrentUser: async (): Promise<UserInfo> => {
        const response = await api.get<ApiResponse<UserInfo>>('/auth/me');
        if (!response.data.success || !response.data.data) {
            throw new Error(response.data.message || 'Không lấy được thông tin cá nhân');
        }
        return response.data.data;
    },


    /**
     * 4. Làm mới Access Token thông qua HttpOnly Cookie (refresh_token)
     * Endpoint: POST /api/v1/auth/refresh-token
     */
    refreshToken: async (): Promise<AuthResponse> => {
        return refreshAuthSession();
    },

    /**
     * 5. Đăng xuất tài khoản (Backend xóa và thu hồi HttpOnly Cookie)
     * Endpoint: POST /api/v1/auth/logout
     */
    logout: async (): Promise<void> => {
        await mutateAuthCookie(() => api.post<ApiResponse<string>>('/auth/logout', undefined, { timeout: 15000 }));
    },
};





