package org.example.httpserver;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

record MultipartPost(String title, String category, String description, List<Image> images) {
    private static final int MB = 1024 * 1024;
    private static final Pattern BOUNDARY = Pattern.compile(
            "(?i);\\s*boundary=(?:\"([^\"]+)\"|([^;\\s]+))\\s*(?:;|$)");
    private static final Pattern DISPOSITION = Pattern.compile(
            "(?im)^Content-Disposition:\\s*form-data;\\s*name=\"([a-z]+)\"(?:;\\s*filename=\"([^\"]*)\")?\\h*$");
    private static final Pattern TYPE = Pattern.compile("(?im)^Content-Type:\\h*([^;\\r\\n]+)");

    // Tham chiếu trực tiếp vùng byte trong body để không nhân đôi bộ nhớ của từng ảnh.
    record Image(String ext, int start, int size) {}

    static MultipartPost parse(HttpRequest request) throws HttpRequest.PayloadTooLargeException {
        byte[] body = request.body;
        String type = request.headers.getOrDefault("Content-Type", List.of("")).getFirst();
        var match = BOUNDARY.matcher(type);
        if (body == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("multipart/form-data") || !match.find())
            throw new IllegalArgumentException("Thiếu dữ liệu multipart hoặc boundary.");
        String boundary = match.group(1) != null ? match.group(1) : match.group(2);
        if (!boundary.matches("[ -~]{1,70}")) throw new IllegalArgumentException("Boundary không hợp lệ.");

        // ISO-8859-1 ánh xạ 1 byte thành 1 ký tự. Chỉ giải mã UTF-8 cho trường văn bản.
        String raw = new String(body, StandardCharsets.ISO_8859_1);
        String marker = "--" + boundary;
        if (!raw.startsWith(marker)) throw new IllegalArgumentException("Sai cấu trúc multipart.");
        int pos = marker.length();
        int total = 0;
        List<Image> images = new ArrayList<>();
        Map<String,String> fields = new HashMap<>();
        while (!raw.startsWith("--", pos)) {
            int headerEnd = raw.indexOf("\r\n\r\n", pos);
            if (!raw.startsWith("\r\n", pos) || headerEnd < pos + 2 || headerEnd - pos > 8192)
                throw new IllegalArgumentException("Phần đầu multipart không hợp lệ.");
            String header = raw.substring(pos + 2, headerEnd);
            int start = headerEnd + 4;
            int end = raw.indexOf("\r\n" + marker, start);
            while (end >= 0) {
                pos = end + 2 + marker.length();
                if (raw.startsWith("\r\n", pos) || raw.startsWith("--", pos)) break;
                end = raw.indexOf("\r\n" + marker, pos);
            }
            if (end < 0) throw new IllegalArgumentException("Dữ liệu tải lên chưa đầy đủ.");
            int size = end - start;
            var part = DISPOSITION.matcher(header);
            if (!part.find()) throw new IllegalArgumentException("Thiếu tên trường multipart.");
            String name = part.group(1);
            String filename = part.group(2);
            if ("images".equals(name)) {
                if (size > 5 * MB) throw new HttpRequest.PayloadTooLargeException("Mỗi ảnh tối đa 5 MB.");
                total += size;
                if (total > 25 * MB) throw new HttpRequest.PayloadTooLargeException("Tổng dung lượng ảnh vượt 25 MB.");
                if (size == 0 || filename == null || !filename.contains("."))
                    throw new IllegalArgumentException("Ảnh rỗng hoặc thiếu đuôi tệp.");
                String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                if (!Set.of("jpg","jpeg","png","gif","webp").contains(ext))
                    throw new IllegalArgumentException("Chỉ nhận JPG, JPEG, PNG, GIF và WEBP.");
                var mime = TYPE.matcher(header);
                String expected = "image/" + (ext.equals("jpg") ? "jpeg" : ext);
                if (mime.find() && !mime.group(1).trim().equalsIgnoreCase(expected)
                        && !mime.group(1).trim().equalsIgnoreCase("application/octet-stream"))
                    throw new IllegalArgumentException("Loại nội dung không khớp với đuôi ảnh.");
                images.add(new Image(ext, start, size));
            } else {
                if (filename != null || !Set.of("title","description","category").contains(name)
                        || fields.containsKey(name) || size > 4096)
                    throw new IllegalArgumentException("Trường dữ liệu không hợp lệ.");
                String value = new String(body, start, size, StandardCharsets.UTF_8);
                fields.put(name, value.replaceAll("[|\\p{Cntrl}]", " ").strip());
            }
        }
        if (pos + 2 != raw.length() && !(pos + 4 == raw.length() && raw.endsWith("\r\n")))
            throw new IllegalArgumentException("Sai phần kết thúc multipart.");
        String title = fields.getOrDefault("title", "");
        String category = fields.getOrDefault("category", "");
        String description = fields.getOrDefault("description", "");
        if (title.isEmpty() || category.isEmpty() || images.isEmpty())
            throw new IllegalArgumentException("Cần có tiêu đề, danh mục và ít nhất một ảnh.");
        if (title.length() > 120 || description.length() > 500)
            throw new IllegalArgumentException("Tiêu đề hoặc mô tả quá dài.");
        for (Image image : images) ImageValidator.check(body, image);
        return new MultipartPost(title, category, description, images);
    }
}
