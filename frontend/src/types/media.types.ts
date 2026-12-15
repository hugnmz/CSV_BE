// Định nghĩa kiểu dữ liệu và hằng số chính sách media khớp 100% với Backend MediaUploadProperties & MediaFilePolicy

export type UploadPurpose = 'LISTING' | 'CHAT';
export type UploadKind = 'IMAGE' | 'VIDEO' | 'FILE';
export type TransferMode = 'POST' | 'MULTIPART';

export type UploadStatus =
  | 'PENDING_UPLOAD'
  | 'PROCESSING'
  | 'READY'
  | 'REJECTED'
  | 'FAILED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'DELETING'
  | 'DELETED';

// Quy ước đơn vị MiB nhất quán với đặc tả mục 1.2 (1 MiB = 1.048.576 byte)
export const MIB = 1024 * 1024;
export const MAX_IMAGE_BYTES = 10 * MIB;
export const MAX_VIDEO_BYTES = 100 * MIB;
export const MAX_GENERAL_FILE_BYTES = 20 * MIB;
export const MAX_LISTING_MEDIA_COUNT = 15;
export const SINGLE_POST_THRESHOLD_BYTES = 10 * MIB;
export const MULTIPART_CHUNK_BYTES = 5 * MIB;

// Danh sách phần mở rộng bị cấm tuyệt đối (khớp MediaFilePolicyImpl ở Backend)
const BLOCKED_EXTENSIONS = new Set([
  'exe', 'dll', 'msi', 'com', 'bat', 'cmd', 'ps1', 'sh', 'bash', 'js', 'mjs',
  'php', 'jsp', 'html', 'htm', 'svg', 'docm', 'xlsm', 'pptm',
]);

const ALLOWED_IMAGE_MIMES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const ALLOWED_VIDEO_MIMES = new Set(['video/mp4', 'video/quicktime', 'video/webm']);
const ALLOWED_FILE_MIMES = new Set([
  'application/octet-stream',
  'application/pdf',
  'text/plain',
  'text/csv',
  'application/json',
  'application/zip',
  'application/x-zip-compressed',
  'application/msword',
  'application/vnd.ms-excel',
  'application/vnd.ms-powerpoint',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  'application/vnd.openxmlformats-officedocument.presentationml.presentation',
]);

export interface UploadSessionResponse {
  id: string;
  purpose: UploadPurpose;
  expiresAt: string;
}

export interface InitMediaUploadRequest {
  sessionId: string;
  requestId: string;
  filename: string;
  mimeType: string;
  fileSize: number;
  sourceSha256?: string | null;
  chatAttachmentId?: string | null;
}

export interface MediaUploadStatusResponse {
  uploadId: string;
  status: UploadStatus;
  mediaType: UploadKind;
  mediaAssetId: string | null;
  chatAttachmentId: string | null;
  filename: string;
  fileSize: number;
  errorCode: string | null;
  credentials?: UploadCredentialsResponse | null;
}

export interface PresignedDownloadUrlResponse {
  url: string;
  thumbnailUrl?: string | null;
  filename: string;
  contentType: string;
  expiresAt: string;
}

export interface UploadCredentialsResponse {
  uploadId: string;
  mode: TransferMode;
  url: string | null;
  method: string;
  formFields: Record<string, string>;
  partSize: number;
  maxPartCount: number;
  expiresAt: string;
}

export interface PartUrlsResponse {
  uploadId: string;
  expiresAt: string;
  urls: { partNumber: number; url: string }[];
}

export interface UploadedPart {
  partNumber: number;
  size: number;
  etag: string;
}

export interface MultipartStatusResponse {
  completed: boolean;
  parts: UploadedPart[];
}

export type LocalUploadStage =
  | 'PREPARING'
  | 'UPLOADING'
  | 'CONFIRMING'
  | 'PROCESSING'
  | 'READY'
  | 'REJECTED'
  | 'FAILED'
  | 'CANCELLED';

export interface MediaUploadItem {
  localId: string;
  requestId: string;
  file: File;
  filename: string;
  mimeType: string;
  fileSize: number;
  kind: UploadKind;
  stage: LocalUploadStage;
  progress: number; // 0..1 cho quá trình truyền byte lên MinIO
  previewUrl: string | null;
  uploadId: string | null;
  mediaAssetId: string | null;
  chatAttachmentId: string | null;
  errorMessage: string | null;
  retryable: boolean;
}

// Chuẩn hóa MIME gửi lên server (nếu trình duyệt để trống thì fallback sang application/octet-stream)
export function resolveDeclaredMime(file: File): string {
  const raw = file.type?.trim().toLowerCase();
  if (raw && (ALLOWED_IMAGE_MIMES.has(raw) || ALLOWED_VIDEO_MIMES.has(raw) || ALLOWED_FILE_MIMES.has(raw))) {
    return raw;
  }
  return 'application/octet-stream';
}

// Phân loại tệp theo MIME hợp lệ
export function detectUploadKind(mime: string): UploadKind | null {
  if (ALLOWED_IMAGE_MIMES.has(mime)) return 'IMAGE';
  if (ALLOWED_VIDEO_MIMES.has(mime)) return 'VIDEO';
  if (ALLOWED_FILE_MIMES.has(mime)) return 'FILE';
  return null;
}

// Kiểm tra hợp lệ sơ bộ phía client trước khi hash/upload để phản hồi tức thì cho người dùng
export function validateMediaFile(file: File): { ok: true; kind: UploadKind; mimeType: string } | { ok: false; message: string } {
  const name = file.name.trim();
  if (!name || name.length > 255) {
    return { ok: false, message: 'Tên tệp không hợp lệ.' };
  }

  const dotIdx = name.lastIndexOf('.');
  const ext = dotIdx >= 0 ? name.slice(dotIdx + 1).toLowerCase() : '';
  if (BLOCKED_EXTENSIONS.has(ext)) {
    return { ok: false, message: `Định dạng .${ext} không được phép tải lên vì lý do bảo mật.` };
  }

  const mimeType = resolveDeclaredMime(file);
  const kind = detectUploadKind(mimeType);
  if (!kind) {
    return { ok: false, message: 'Định dạng tệp không được hỗ trợ.' };
  }

  if (file.size <= 0) {
    return { ok: false, message: 'Tệp rỗng không thể tải lên.' };
  }

  const maxBytes = kind === 'IMAGE'
    ? MAX_IMAGE_BYTES
    : kind === 'VIDEO'
      ? MAX_VIDEO_BYTES
      : MAX_GENERAL_FILE_BYTES;

  if (file.size > maxBytes) {
    const label = kind === 'IMAGE' ? 'Ảnh' : kind === 'VIDEO' ? 'Video' : 'Tệp';
    return {
      ok: false,
      message: `${label} vượt quá giới hạn tối đa ${Math.round(maxBytes / MIB)} MiB.`,
    };
  }

  return { ok: true, kind, mimeType };
}

// Định dạng dung lượng thống nhất theo MiB / KiB cho giao diện
export function formatByteSize(bytes: number): string {
  if (bytes >= MIB) return `${(bytes / MIB).toFixed(bytes >= 10 * MIB ? 1 : 2)} MiB`;
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KiB`;
  return `${bytes} B`;
}

// Ánh xạ mã lỗi an toàn từ BE sang thông điệp tiếng Việt thân thiện
export function formatMediaError(code?: string | null): string {
  switch (code) {
    case 'FILE_TOO_LARGE':
      return 'Dung lượng tệp vượt quá giới hạn cho phép.';
    case 'UNSUPPORTED_FILE_TYPE':
    case 'ACTIVE_CONTENT_NOT_ALLOWED':
    case 'MIME_MISMATCH':
      return 'Định dạng tệp không hợp lệ hoặc bị từ chối vì lý do an toàn.';
    case 'CONTENT_REJECTED':
      return 'Tệp không vượt qua kiểm dịch an toàn.';
    case 'IMAGE_PIXELS_EXCEEDED':
    case 'CORRUPT_IMAGE':
      return 'Ảnh vượt quá 40 megapixel hoặc bị lỗi định dạng.';
    case 'VIDEO_DURATION_EXCEEDED':
      return 'Video vượt quá thời lượng tối đa 10 phút.';
    case 'VIDEO_RESOLUTION_EXCEEDED':
    case 'UNSUPPORTED_VIDEO_CODEC':
      return 'Độ phân giải hoặc codec video không được hỗ trợ.';
    case 'UPLOAD_QUOTA_EXCEEDED':
      return 'Bạn đã chạm hạn mức tải lên tạm thời. Vui lòng thử lại sau ít phút.';
    case 'UPLOAD_EXPIRED':
      return 'Phiên tải lên đã hết hạn. Vui lòng mở lại form để thử lại.';
    case 'UPLOAD_CANCELLED':
      return 'Lượt tải lên đã bị hủy.';
    case 'STORAGE_UNAVAILABLE':
      return 'Hệ thống xử lý media đang bận. Bạn có thể thử lại ngay.';
    default:
      return 'Không thể xử lý tệp lúc này. Vui lòng thử lại.';
  }
}
