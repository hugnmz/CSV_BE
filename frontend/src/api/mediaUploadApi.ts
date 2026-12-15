import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type {
  InitMediaUploadRequest,
  MediaUploadStatusResponse,
  MultipartStatusResponse,
  PartUrlsResponse,
  PresignedDownloadUrlResponse,
  UploadCredentialsResponse,
  UploadSessionResponse,
} from '../types/media.types';

function unwrap<T>(res: ApiResponse<T>, fallbackError: string): T {
  if (!res.success || res.data === undefined || res.data === null) {
    throw new Error(res.message || fallbackError);
  }
  return res.data;
}

/**
 * Client gọi trực tiếp các endpoint pipeline Media v1 trên Backend (/api/v1/media/*).
 */
export const mediaUploadApi = {
  // Tạo phiên soạn thảo bài đăng mới
  async createListingSession(signal?: AbortSignal): Promise<UploadSessionResponse> {
    const res = await api.post<ApiResponse<UploadSessionResponse>>('/media/upload-sessions', undefined, { signal });
    return unwrap(res.data, 'Không thể tạo phiên tải lên');
  },

  // Tạo phiên upload gắn với cuộc trò chuyện chat
  async createChatSession(conversationId: string, signal?: AbortSignal): Promise<UploadSessionResponse> {
    const res = await api.post<ApiResponse<UploadSessionResponse>>(
      `/chat/conversations/${conversationId}/upload-sessions`,
      undefined,
      { signal },
    );
    return unwrap(res.data, 'Không thể tạo phiên tải lên cho chat');
  },

  // Gia hạn heartbeat cho phiên đang mở (gọi định kỳ mỗi 60 giây)
  async heartbeatSession(sessionId: string, signal?: AbortSignal): Promise<void> {
    await api.post(`/media/upload-sessions/${sessionId}/heartbeat`, undefined, { signal });
  },

  // Hủy phiên và toàn bộ media chưa gắn (lũy đẳng)
  async cancelSession(sessionId: string): Promise<void> {
    await api.delete(`/media/upload-sessions/${sessionId}`);
  },

  // Khởi tạo upload đơn lẻ kèm nhúng sẵn POST credentials
  async initUpload(payload: InitMediaUploadRequest, signal?: AbortSignal): Promise<MediaUploadStatusResponse> {
    const res = await api.post<ApiResponse<MediaUploadStatusResponse>>('/media/init-upload', payload, { signal });
    return unwrap(res.data, 'Không thể khởi tạo tải lên');
  },

  // Khởi tạo theo lô tối đa 15 tệp trong 1 request + 1 DB tx, trả luôn POST credentials
  async initUploadsBatch(
    items: InitMediaUploadRequest[],
    signal?: AbortSignal,
  ): Promise<MediaUploadStatusResponse[]> {
    const res = await api.post<ApiResponse<MediaUploadStatusResponse[]>>(
      '/media/init-uploads',
      { items },
      { signal },
    );
    return unwrap(res.data, 'Không thể khởi tạo lô tải lên');
  },

  // Xin cấp hoặc gia hạn POST Policy / thông số multipart
  async getCredentials(uploadId: string, signal?: AbortSignal): Promise<UploadCredentialsResponse> {
    const res = await api.post<ApiResponse<UploadCredentialsResponse>>(
      `/media/${uploadId}/upload-credentials`,
      undefined,
      { signal },
    );
    return unwrap(res.data, 'Không thể cấp quyền tải lên');
  },

  // Cấp presigned PUT URL theo lô cho các part multipart
  async getPartUrls(uploadId: string, partNumbers: number[], signal?: AbortSignal): Promise<PartUrlsResponse> {
    const res = await api.post<ApiResponse<PartUrlsResponse>>(
      `/media/${uploadId}/multipart/part-urls`,
      { partNumbers },
      { signal },
    );
    return unwrap(res.data, 'Không thể cấp URL tải phân mảnh');
  },

  // Đối soát các part đã tải thành công khi resume sau mất mạng
  async getMultipartParts(uploadId: string, signal?: AbortSignal): Promise<MultipartStatusResponse> {
    const res = await api.get<ApiResponse<MultipartStatusResponse>>(`/media/${uploadId}/multipart/parts`, { signal });
    return unwrap(res.data, 'Không thể đối soát trạng thái phân mảnh');
  },

  // Hoàn tất ghép các part thành tệp trên quarantine (lũy đẳng)
  async completeMultipart(
    uploadId: string,
    parts: { partNumber: number; etag: string }[],
    signal?: AbortSignal,
  ): Promise<void> {
    await api.post(`/media/${uploadId}/multipart/complete`, { parts }, { signal });
  },

  // Hủy phiên multipart chưa binding
  async abortMultipart(uploadId: string): Promise<void> {
    await api.post(`/media/${uploadId}/multipart/abort`);
  },

  // Xác nhận object đã lên quarantine -> nhận 202 Accepted + trạng thái PROCESSING
  async confirmUpload(uploadId: string, signal?: AbortSignal): Promise<MediaUploadStatusResponse> {
    const res = await api.post<ApiResponse<MediaUploadStatusResponse>>(`/media/${uploadId}/confirm`, undefined, {
      signal,
    });
    return unwrap(res.data, 'Không thể xác nhận tệp đã tải lên');
  },

  // Lấy trạng thái kiểm dịch / chuyển mã hiện tại
  async getStatus(uploadId: string, signal?: AbortSignal): Promise<MediaUploadStatusResponse> {
    const res = await api.get<ApiResponse<MediaUploadStatusResponse>>(`/media/${uploadId}/status`, { signal });
    return unwrap(res.data, 'Không thể kiểm tra trạng thái xử lý');
  },

  // Hủy 1 media chưa binding
  async cancelUpload(uploadId: string): Promise<void> {
    await api.delete(`/media/${uploadId}`);
  },

  // Cấp Presigned GET URL (Content-Disposition: attachment) tải thẳng tệp từ S3/MinIO
  async getListingFileDownloadUrl(
    postId: string,
    assetId: string,
    signal?: AbortSignal,
  ): Promise<PresignedDownloadUrlResponse> {
    const res = await api.get<ApiResponse<PresignedDownloadUrlResponse>>(
      `/listings/${postId}/media/${assetId}/url`,
      { signal },
    );
    return unwrap(res.data, 'Không thể tạo liên kết tải tệp');
  },

  // Giữ fallback stream trực tiếp khi cần
  async downloadListingFile(postId: string, assetId: string, signal?: AbortSignal): Promise<Blob> {
    const res = await api.get<Blob>(`/listings/${postId}/media/${assetId}/content`, {
      responseType: 'blob',
      signal,
      timeout: 120_000,
    });
    return res.data;
  },
};
