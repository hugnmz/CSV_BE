package com.chosinhvien.backend.media.storage;

import com.chosinhvien.backend.media.dto.request.CompleteMultipartRequest;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.PartUrlsResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.dto.response.UploadedPart;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * Port lưu trữ đối tượng (Dependency Inversion): tầng service và worker không phụ thuộc trực tiếp vào MinIO SDK.
 */
public interface UploadObjectStorage {

    // Khởi tạo phiên multipart upload mới trên bucket quarantine và trả về uploadId từ S3/MinIO
    String initiateMultipart(MediaUpload upload);

    // Sinh POST Policy (cho file <= 10 MiB) hoặc thông tin phiên multipart (cho file > 10 MiB)
    UploadCredentialsResponse credentials(MediaUpload upload, Instant expiresAt);

    // Sinh danh sách presigned PUT URL theo lô cho các part trong phiên multipart
    List<PartUrlsResponse.PartUrl> partUrls(MediaUpload upload, List<Integer> partNumbers, Instant expiresAt);

    // Gọi HEAD/statObject kiểm tra tệp nguồn tồn tại, kích thước và versionId (trả null nếu chưa tồn tại)
    ObjectStat stat(MediaUpload upload);

    // Liệt kê các part đã upload thành công trong phiên multipart để client đối soát khi mất mạng
    List<UploadedPart> parts(MediaUpload upload);

    // Hoàn tất ghép các part thành object hoàn chỉnh trên quarantine
    void complete(MediaUpload upload, List<CompleteMultipartRequest.Part> parts);

    // Hủy phiên multipart đang dang dở trên MinIO (lũy đẳng nếu đã hủy hoặc không tồn tại)
    void abort(MediaUpload upload);

    // Mở stream đọc object từ bucket/key/version chỉ định
    InputStream read(String bucket, String key, String version);

    // Ghi file thành phẩm đã xử lý vào bucket đích với Content-Type và Cache-Control tương ứng
    void write(String bucket, String key, Path file, String contentType, boolean publicCache);

    // Xóa toàn bộ các phiên bản (version) của object để tránh rò rỉ noncurrent version
    void deleteAllVersions(String bucket, String key);

    // Xác minh bucket quarantine và private tồn tại và không mở public read
    void ensureBuckets();
}
