package com.chosinhvien.backend.common.utils;


import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.util.StringUtils;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
public class CursorUtil {
    private static final ObjectMapper objectMapper = new ObjectMapper();
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CursorData {
        private String sortValue; // Giá trị mốc (vd: ISO Timestamp "2026-09-22T20:00:00Z" hoặc "150000")
        private UUID id;          // UUID bài viết để phân biệt khi trùng giá trị mốc
    }
    @SneakyThrows
    public static String encodeCursor(Object sortValue, UUID id) {
        if (sortValue == null || id == null) return null;
        CursorData data = new CursorData(sortValue.toString(), id);
        String json = objectMapper.writeValueAsString(data);
        return Base64.getUrlEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
    @SneakyThrows
    public static CursorData decodeCursor(String cursor) {
        if (!StringUtils.hasText(cursor)) return null;
        byte[] bytes = Base64.getUrlDecoder().decode(cursor);
        String json = new String(bytes, StandardCharsets.UTF_8);
        return objectMapper.readValue(json, CursorData.class);
    }
}