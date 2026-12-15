import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { PresignedDownloadUrlResponse } from '../types/media.types';
import { isObject, isUuid } from '../service/chat/chatValidation';
import { MAX_FILE_BYTES } from '../service/chat/fileProtocol';
export { MAX_FILE_BYTES } from '../service/chat/fileProtocol';

export interface ChatAttachment {
  id: string;
  conversationId: string;
  ownerId: string;
  filename: string;
  sizeBytes: number;
  sha256: string | null;
  contentType: string | null;
  state: 'PENDING_UPLOAD' | 'UPLOADING' | 'QUARANTINED' | 'SCANNING' | 'AVAILABLE' | 'REJECTED' | 'CANCELLED';
  mediaUrl?: string | null;
  thumbnailUrl?: string | null;
}

export function parseAttachment(value: unknown): ChatAttachment {
  const shaValid =
    value !== null &&
    isObject(value) &&
    (value.sha256 === null ||
      value.sha256 === undefined ||
      (typeof value.sha256 === 'string' && /^[0-9a-f]{64}$/.test(value.sha256)));

  if (
    !isObject(value) ||
    !isUuid(value.id) ||
    !isUuid(value.conversationId) ||
    !isUuid(value.ownerId) ||
    typeof value.filename !== 'string' ||
    !value.filename ||
    value.filename.length > 255 ||
    typeof value.sizeBytes !== 'number' ||
    !Number.isSafeInteger(value.sizeBytes) ||
    value.sizeBytes < 0 ||
    value.sizeBytes > MAX_FILE_BYTES ||
    !shaValid ||
    (value.contentType !== null && typeof value.contentType !== 'string') ||
    !['PENDING_UPLOAD', 'UPLOADING', 'QUARANTINED', 'SCANNING', 'AVAILABLE', 'REJECTED', 'CANCELLED'].includes(
      String(value.state),
    )
  ) {
    throw new Error('INVALID_ATTACHMENT');
  }
  return value as unknown as ChatAttachment;
}

function attachment(response: ApiResponse<unknown>): ChatAttachment {
  if (!response.success) throw new Error('ATTACHMENT_REQUEST_FAILED');
  return parseAttachment(response.data);
}

export const chatAttachmentApi = {
  async create(
    conversation: string,
    request: { id: string; filename: string; sizeBytes: number; sha256: string; contentType: string },
    signal: AbortSignal,
  ) {
    return attachment(
      (await api.post<ApiResponse<unknown>>(`/chat/conversations/${conversation}/attachments`, request, {
        signal,
        timeout: 15000,
      })).data,
    );
  },
  async get(id: string, signal: AbortSignal) {
    const result = attachment(
      (await api.get<ApiResponse<unknown>>(`/chat/attachments/${id}`, { signal, timeout: 10000 })).data,
    );
    if (result.id !== id) throw new Error('ATTACHMENT_ID_MISMATCH');
    return result;
  },
  async getUrl(id: string, forceDownload = false, signal?: AbortSignal): Promise<PresignedDownloadUrlResponse> {
    const res = await api.get<ApiResponse<PresignedDownloadUrlResponse>>(`/chat/attachments/${id}/url`, {
      params: forceDownload ? { download: true } : undefined,
      signal,
      timeout: 10000,
    });
    if (!res.data.success || !res.data.data) {
      throw new Error('ATTACHMENT_URL_FAILED');
    }
    return res.data.data;
  },
  async upload(id: string, file: File, signal: AbortSignal, progress: (fraction: number) => void) {
    const form = new FormData();
    form.append('file', file);
    return attachment(
      (
        await api.post<ApiResponse<unknown>>(`/chat/attachments/${id}/content`, form, {
          signal,
          timeout: 120000,
          headers: { 'Content-Type': undefined },
          onUploadProgress: (event) => {
            if (event.total) progress(event.loaded / event.total);
          },
        })
      ).data,
    );
  },
  async cancel(id: string, signal?: AbortSignal) {
    return attachment(
      (await api.delete<ApiResponse<unknown>>(`/chat/attachments/${id}`, { signal, timeout: 10000 })).data,
    );
  },
  async download(id: string, signal: AbortSignal): Promise<ArrayBuffer> {
    const response = await api.get<ArrayBuffer>(`/chat/attachments/${id}/content`, {
      signal,
      timeout: 120000,
      responseType: 'arraybuffer',
    });
    if (!(response.data instanceof ArrayBuffer) || response.data.byteLength > MAX_FILE_BYTES) {
      throw new Error('INVALID_FILE_SIZE');
    }
    return response.data;
  },
};

export async function sha256(bytes: ArrayBuffer): Promise<string> {
  return Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', bytes)))
    .map((value) => value.toString(16).padStart(2, '0'))
    .join('');
}
