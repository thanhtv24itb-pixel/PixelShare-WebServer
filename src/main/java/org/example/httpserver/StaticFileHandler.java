package org.example.httpserver;

import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

public class StaticFileHandler {

    public static HttpResponse handle(String urlPath) {
        // SỬA Ở ĐÂY: request thật gửi lên có thể là "/index.html?cat=..." hoặc "?q=...".
        // Trước đây code tìm file tĩnh với NGUYÊN cả phần "?..." trong tên -> không thấy file -> 404.
        // Phải cắt bỏ phần query string trước khi tìm file, JS phía client sẽ tự đọc lại query từ location.search.
        int qIndex = urlPath.indexOf('?');
        if (qIndex != -1) {
            urlPath = urlPath.substring(0, qIndex);
        }

        if (urlPath.equals("/") || urlPath.isEmpty()) {
            urlPath = "/index.html";
        }

        // BẢO MẬT 1: Chống Path Traversal (Từ chối truy cập thư mục lùi)
        if (urlPath.contains("..")) {
            return getErrorPage(403, "Forbidden", "Truy cập bị từ chối. Bạn không có quyền xem thư mục này.");
        }

        try (var inputStream = StaticFileHandler.class.getResourceAsStream("/Public" + urlPath)) {
            if (inputStream != null) {
                byte[] fileBytes = inputStream.readAllBytes();
                String mimeType = getMimeType(urlPath);
                return new HttpResponse(200, mimeType, fileBytes);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Thay vì text cứng, gọi hàm xuất trang HTML đẹp mắt
        return getErrorPage(404, "Not Found", "Trang hoặc tài nguyên bạn đang tìm kiếm không tồn tại.");
    }

    // Đọc ảnh thật từ thư mục uploads trên ổ cứng
    public static HttpResponse handleUploadFolder(String urlPath) {
        try {
            // Cắt query string (nếu có) trước khi map ra file thật, tránh lặp lại lỗi 404 như trên
            int qIndex = urlPath.indexOf('?');
            if (qIndex != -1) {
                urlPath = urlPath.substring(0, qIndex);
            }

            String decodedPath = java.net.URLDecoder.decode(urlPath.replace("+", "%2B"), StandardCharsets.UTF_8);
            synchronized (PostController.class) {
                var file = PostController.imagePath(decodedPath);
                if (Files.isRegularFile(file)) {
                    HttpResponse response = new HttpResponse(200, getMimeType(decodedPath), Files.readAllBytes(file));
                    response.addHeader("X-Content-Type-Options", "nosniff");
                    return response;
                }
            }
        } catch (java.io.IOException | IllegalArgumentException e) {
            return getErrorPage(403, "Forbidden", "Truy cập tệp tin bị từ chối.");
        }
        return getErrorPage(404, "Not Found", "Không tìm thấy hình ảnh này trên máy chủ.");
    }

    private static String getMimeType(String urlPath) {
        if (urlPath == null) return "text/plain; charset=UTF-8";
        urlPath = urlPath.toLowerCase(java.util.Locale.ROOT);
        if (urlPath.endsWith(".gif")) return "image/gif";
        if (urlPath.endsWith(".webp")) return "image/webp";
        if (urlPath.endsWith(".html")) return "text/html; charset=UTF-8";
        if (urlPath.endsWith(".css")) return "text/css; charset=UTF-8";
        if (urlPath.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (urlPath.endsWith(".png")) return "image/png";
        if (urlPath.endsWith(".jpg") || urlPath.endsWith(".jpeg")) return "image/jpeg";
        return "text/plain; charset=UTF-8";
    }

    // HÀM MỚI: Tự động Render giao diện trang lỗi mà không cần tạo file HTML vật lý
    public static HttpResponse getErrorPage(int code, String status, String message) {
        String html = "<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\"><title>" + code + " " + status + "</title>"
                + "<style>body{font-family:'Segoe UI',Tahoma,sans-serif;background-color:#f6f7f8;color:#16181d;display:flex;justify-content:center;align-items:center;height:100vh;margin:0;} "
                + ".card{background:#fff;padding:40px;border-radius:12px;box-shadow:0 8px 24px rgba(0,0,0,0.1);text-align:center;max-width:500px;width:90%;} "
                + "h1{font-size:80px;color:#0f766e;margin:0;line-height:1;} h2{font-size:24px;margin:10px 0;} p{color:#6b7280;margin-bottom:24px;} "
                + ".btn{display:inline-block;padding:10px 20px;background:#0f766e;color:#fff;text-decoration:none;border-radius:999px;font-weight:600;transition:0.2s;} "
                + ".btn:hover{background:#0b5a54;transform:translateY(-2px);}</style></head>"
                + "<body><div class=\"card\"><h1>" + code + "</h1><h2>" + status + "</h2><p>" + message + "</p>"
                + "<a href=\"/\" class=\"btn\">Về trang chủ</a></div></body></html>";
        return new HttpResponse(code, "text/html; charset=UTF-8", html.getBytes(StandardCharsets.UTF_8));
    }
}
