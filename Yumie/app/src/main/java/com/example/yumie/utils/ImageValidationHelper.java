package com.example.yumie.utils;

import java.util.Locale;

/**
 * Kiểm tra chữ ký byte (magic bytes), dung lượng và kích thước pixel hợp lệ của tệp ảnh
 * trước khi upload lên Supabase Storage để chặn tệp giả dạng phần mở rộng.
 */
public final class ImageValidationHelper {

    public static final long MAX_IMAGE_SIZE_BYTES = 5L * 1024L * 1024L;
    public static final int MAX_IMAGE_DIMENSION_PX = 8192;

    private ImageValidationHelper() {
    }

    public static String normalizeMimeType(String rawMime) {
        if (rawMime == null) {
            return null;
        }
        String lower = rawMime.trim().toLowerCase(Locale.ROOT);
        if ("image/jpg".equals(lower)) {
            return "image/jpeg";
        }
        if ("image/jpeg".equals(lower) || "image/png".equals(lower) || "image/webp".equals(lower)) {
            return lower;
        }
        return null;
    }

    public static String mapMimeToExtension(String mimeType) {
        String normalized = normalizeMimeType(mimeType);
        if ("image/jpeg".equals(normalized)) {
            return "jpg";
        }
        if ("image/png".equals(normalized)) {
            return "png";
        }
        if ("image/webp".equals(normalized)) {
            return "webp";
        }
        return null;
    }

    public static boolean isAllowedImageSize(long byteCount) {
        return byteCount > 0L && byteCount <= MAX_IMAGE_SIZE_BYTES;
    }

    public static boolean isAllowedDimensions(int width, int height) {
        return width > 0
                && height > 0
                && width <= MAX_IMAGE_DIMENSION_PX
                && height <= MAX_IMAGE_DIMENSION_PX;
    }

    /**
     * Đối chiếu chữ ký magic bytes thực tế trong dữ liệu với MIME đã khai báo.
     */
    public static boolean matchesMagicBytes(String normalizedMime, byte[] bytes) {
        String mime = normalizeMimeType(normalizedMime);
        if (mime == null || bytes == null) {
            return false;
        }
        if ("image/jpeg".equals(mime)) {
            return bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xFF
                    && (bytes[1] & 0xFF) == 0xD8
                    && (bytes[2] & 0xFF) == 0xFF;
        }
        if ("image/png".equals(mime)) {
            return bytes.length >= 8
                    && (bytes[0] & 0xFF) == 0x89
                    && (bytes[1] & 0xFF) == 0x50
                    && (bytes[2] & 0xFF) == 0x4E
                    && (bytes[3] & 0xFF) == 0x47
                    && (bytes[4] & 0xFF) == 0x0D
                    && (bytes[5] & 0xFF) == 0x0A
                    && (bytes[6] & 0xFF) == 0x1A
                    && (bytes[7] & 0xFF) == 0x0A;
        }
        if ("image/webp".equals(mime)) {
            return bytes.length >= 12
                    && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        return false;
    }
}
