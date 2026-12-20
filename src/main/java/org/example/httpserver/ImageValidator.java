package org.example.httpserver;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ImageValidator {
    static void check(byte[] body, MultipartPost.Image image) {
        try {
            if (image.ext().equals("webp")) {
                ByteBuffer data = ByteBuffer.wrap(body, image.start(), image.size()).slice().order(ByteOrder.LITTLE_ENDIAN);
                if (data.limit() >= 20 && tag(data, 0, "RIFF") && data.getInt(4) == data.limit() - 8
                        && tag(data, 8, "WEBP") && validChunks(data, 12, data.limit(), false)) return;
            } else if (readImage(body, image)) {
                return;
            }
        } catch (IOException | RuntimeException ignored) {
            // Bộ đọc có thể báo lỗi khi tệp bị cắt giữa chừng.
        }
        throw new IllegalArgumentException("Ảnh bị hỏng hoặc nội dung không khớp với đuôi tệp.");
    }

    private static boolean readImage(byte[] body, MultipartPost.Image image) throws IOException {
        var bytes = new ByteArrayInputStream(body, image.start(), image.size());
        try (var in = new MemoryCacheImageInputStream(bytes)) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return false;
            ImageReader reader = readers.next();
            try {
                String format = image.ext().equals("jpg") ? "jpeg" : image.ext();
                if (!reader.getFormatName().equalsIgnoreCase(format)) return false;
                reader.setInput(in, true, true);
                // Giải mã khung đầu với lấy mẫu để giới hạn vùng nhớ cho ảnh có kích thước lớn.
                int step = 1 + Math.max(reader.getWidth(0), reader.getHeight(0)) / 2048;
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(step, step, 0, 0);
                reader.addIIOReadWarningListener((source, warning) -> {
                    if (warning.contains("EOI") || warning.contains("Premature")) throw new IllegalArgumentException();
                });
                return reader.read(0, params) != null;
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean tag(ByteBuffer b, int pos, String tag) {
        for (int i = 0; i < 4; i++) if (b.get(pos + i) != tag.charAt(i)) return false;
        return true;
    }

    // JDK mặc định không giải mã WebP. Kiểm tra khung RIFF, kích thước từng chunk
    // và tiêu đề dữ liệu ảnh VP8/VP8L, kể cả khung ANMF trong WebP động.
    private static boolean validChunks(ByteBuffer b, int pos, int end, boolean frame) {
        boolean image = false;
        while (pos < end) {
            if (end - pos < 8) return false;
            int length = b.getInt(pos + 4);
            int start = pos + 8;
            if (length < 0 || length > end - start) return false;
            if (tag(b, pos, "VP8 ")) {
                if (length <= 10 || (b.get(start) & 1) != 0 || b.get(start + 3) != (byte) 0x9d
                        || b.get(start + 4) != 1 || b.get(start + 5) != 0x2a
                        || (b.getShort(start + 6) & 0x3fff) == 0 || (b.getShort(start + 8) & 0x3fff) == 0)
                    return false;
                image = true;
            } else if (tag(b, pos, "VP8L")) {
                if (length <= 5 || b.get(start) != 0x2f || (b.get(start + 4) & 0xe0) != 0) return false;
                image = true;
            } else if (tag(b, pos, "ANMF")) {
                if (frame || length <= 16 || !validChunks(b, start + 16, start + length, true)) return false;
                image = true;
            } else if (tag(b, pos, "VP8X") && length != 10) {
                return false;
            }
            pos = start + length + (length & 1);
        }
        return pos == end && image;
    }
}
