package com.chosinhvien.backend.media.storage;

import com.chosinhvien.backend.media.dto.request.MultipartPartRequest;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.PartUrlResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.dto.response.UploadedPart;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Port lưu trữ đối tượng (Dependency Inversion): tầng service và worker không phụ thuộc trực tiếp vào MinIO SDK.
 */
public interface UploadObjectStorage {

    Map<String, String> TEMP_OBJECT_TAGS = Map.of("status", "temp");

    // Khởi tạo phiên multipart upload mới trên bucket quarantine và trả về uploadId từ S3/MinIO
    String initiateMultipart(MediaUpload upload);

    // Sinh POST Policy (cho file <= 10 MiB) hoặc thông tin phiên multipart (cho file > 10 MiB)
    UploadCredentialsResponse credentials(MediaUpload upload, Instant expiresAt);

    // Sinh danh sách presigned PUT URL theo lô cho các part trong phiên multipart
    List<PartUrlResponse> partUrls(MediaUpload upload, List<Integer> partNumbers, Instant expiresAt);

    // Gọi HEAD/statObject kiểm tra tệp nguồn tồn tại, kích thước và versionId (trả null nếu chưa tồn tại)
    ObjectStat stat(MediaUpload upload);

    // Liệt kê các part đã upload thành công trong phiên multipart để client đối soát khi mất mạng
    List<UploadedPart> parts(MediaUpload upload);

    // Hoàn tất ghép các part thành object hoàn chỉnh trên quarantine
    void complete(MediaUpload upload, List<MultipartPartRequest> parts);

    // Hủy phiên multipart đang dang dở trên MinIO (lũy đẳng nếu đã hủy hoặc không tồn tại)
    void abort(MediaUpload upload);

    // Mở stream đọc object từ bucket/key/version chỉ định
    InputStream read(String bucket, String key, String version);

    // Đọc một đoạn byte nhỏ (Range GET) trên RAM để kiểm tra magic bytes mà không tải cả file
    byte[] readRange(String bucket, String key, String version, long offset, long length);

    // Ghi file thành phẩm đã xử lý vào bucket đích với Content-Type và Cache-Control tương ứng
    void write(String bucket, String key, Path file, String contentType, boolean publicCache);

    // Ghi file thành phẩm kèm Object Tagging (mặc định status=temp cho cơ chế S3 Lifecycle 1 ngày)
    void writeWithTags(
            String bucket, String key, Path file, String contentType, boolean publicCache, Map<String, String> tags);

    // Copy nội bộ phía S3/MinIO (0 byte chạy qua Backend) kèm thay thế tag (status=temp)
    void copyObjectWithTags(
            String srcBucket,
            String srcKey,
            String srcVersion,
            String dstBucket,
            String dstKey,
            String contentType,
            Map<String, String> tags);

    // Xóa toàn bộ tag (chuyển object từ tạm thời sang lưu vĩnh viễn khi đã bind vào bài đăng/avatar/chat)
    void clearTags(String bucket, String key);

    // Gắn lại tag (ví dụ status=temp khi xóa bài/gỡ ảnh để S3 Lifecycle tự dọn sau 24h)
    void setTags(String bucket, String key, Map<String, String> tags);

    // Cấp Presigned GET URL ngắn hạn cho trình duyệt tải trực tiếp từ S3/MinIO (hỗ trợ HTTP Range & attachment)
    String presignGetUrl(
            String bucket, String key, Duration ttl, String downloadFilename, String overrideContentType);

    // Xóa toàn bộ các phiên bản (version) của object để tránh rò rỉ noncurrent version
    void deleteAllVersions(String bucket, String key);

    // Xác minh bucket quarantine và private tồn tại và không mở public read
    void ensureBuckets();

    // Cấu hình S3/MinIO Lifecycle 1 ngày cho quarantine (xóa source + abort multipart) và tag status=temp ở bucket đích
    void ensureLifecycleRules();
}
