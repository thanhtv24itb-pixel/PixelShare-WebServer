package org.example.httpserver;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class HttpResponse {
    private int statusCode;
    private String contentType;
    private byte[] body;
    // Bổ sung: Nơi chứa các Header linh hoạt (Location, Cookie...)
    private final List<Map.Entry<String, String>> customHeaders = new ArrayList<>();

    public HttpResponse(int statusCode, String contentType, byte[] body) {
        this.statusCode = statusCode;
        this.contentType = contentType;
        this.body = body;
    }

    // Hàm mới để thêm Header tùy ý
    public void addHeader(String key, String value) {
        customHeaders.add(Map.entry(key, value));
    }

    int statusCode() { return statusCode; }

    static HttpResponse message(int code, String text) {
        return new HttpResponse(code, "text/plain; charset=UTF-8", text.getBytes(StandardCharsets.UTF_8));
    }

    public void send(OutputStream os) throws Exception {
        send(os, false);
    }

    void send(OutputStream os, boolean secure) throws Exception {
        // SỬA Ở ĐÂY: trước đây mọi mã khác 200/302 (403, 404, 405, 500...) đều bị in nhầm là "Not Found"
        String statusText = switch (statusCode) {
            case 200 -> "OK";
            case 302 -> "Found";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 409 -> "Conflict";
            case 413 -> "Payload Too Large";
            case 500 -> "Internal Server Error";
            default -> "Unknown";
        };
        int contentLength = (body != null) ? body.length : 0;

        StringBuilder headerBuilder = new StringBuilder();
        headerBuilder.append("HTTP/1.1 ").append(statusCode).append(" ").append(statusText).append("\r\n");

        // Thêm các header mặc định
        if (contentType != null && !contentType.isEmpty()) {
            headerBuilder.append("Content-Type: ").append(contentType).append("\r\n");
        }
        headerBuilder.append("Content-Length: ").append(contentLength).append("\r\n");

        // Đổ toàn bộ custom header vào đây (Location, Set-Cookie...)
        for (Map.Entry<String, String> entry : customHeaders) {
            headerBuilder.append(entry.getKey()).append(": ").append(entry.getValue());
            if (secure && entry.getKey().equalsIgnoreCase("Set-Cookie")) headerBuilder.append("; Secure");
            headerBuilder.append("\r\n");
        }

        // Chốt lại bằng 1 dòng trống
        headerBuilder.append("\r\n");

        os.write(headerBuilder.toString().getBytes(StandardCharsets.UTF_8));
        if (body != null) {
            os.write(body);
        }
        os.flush();
    }
}
