package org.example.httpserver;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.List;

public class ClientHandler implements Runnable {
    private final Socket connection;

    // Nếu client không gửi thêm request nào trong khoảng thời gian này trên cùng 1 kết nối keep-alive
    // thì server tự đóng, tránh giữ thread/socket vô thời hạn (kiểu "slow client" treo tài nguyên).
    private static final int KEEP_ALIVE_TIMEOUT_MS = 15000;
    // Giới hạn số request tối đa xử lý trên 1 kết nối để tránh 1 client chiếm thread mãi mãi
    private static final int MAX_REQUESTS_PER_CONNECTION = 100;

    public ClientHandler(Socket connection) {
        this.connection = connection;
    }

    @Override
    public void run() {
        try (connection) {
            connection.setSoTimeout(KEEP_ALIVE_TIMEOUT_MS);
            OutputStream os = connection.getOutputStream();
            InputStream in = new java.io.BufferedInputStream(connection.getInputStream());
            // theo đúng Connection header và phiên bản HTTP của client.
            int requestCount = 0;
            boolean keepAlive = true;

            while (keepAlive && requestCount < MAX_REQUESTS_PER_CONNECTION) {
                HttpRequest request;
                try {
                    request = HttpRequest.parse(in);
                } catch (IllegalArgumentException badRequest) {
                    HttpResponse error = HttpResponse.message(400, "Yêu cầu HTTP không hợp lệ.");
                    error.addHeader("Connection", "close");
                    error.send(os);
                    break;
                } catch (SocketTimeoutException te) {
                    // Không có request mới trong thời gian chờ -> lặng lẽ đóng kết nối, không phải lỗi
                    break;
                } catch (HttpRequest.PayloadTooLargeException pe) {
                    HttpResponse tooLarge = HttpResponse.message(413, pe.getMessage());
                    tooLarge.addHeader("Connection", "close");
                    tooLarge.send(os);
                    break; // dữ liệu còn lại trên socket không đọc hết được -> phải đóng kết nối
                }

                if (request == null) break; // client đóng kết nối / không gửi gì thêm

                requestCount++;

                String connHeader = firstHeader(request.headers, "Connection");
                boolean clientWantsClose = connHeader != null && connHeader.equalsIgnoreCase("close");
                boolean isHttp10 = request.httpVersion != null && request.httpVersion.startsWith("HTTP/1.0");
                keepAlive = !clientWantsClose && !isHttp10 && requestCount < MAX_REQUESTS_PER_CONNECTION;

                HttpResponse response;
                try {
                    // -> trình duyệt chỉ thấy "kết nối bị reset" thay vì 1 trang lỗi rõ ràng.
                    response = Router.route(request);
                } catch (Exception e) {
                    e.printStackTrace();
                    response = StaticFileHandler.getErrorPage(500, "Internal Server Error",
                            "Đã xảy ra lỗi không mong muốn phía server.");
                    keepAlive = false; // trạng thái sau lỗi không chắc chắn -> đóng kết nối cho an toàn
                }

                String path = request.url.split("\\?", 2)[0];
                String protocol = connection instanceof javax.net.ssl.SSLSocket ? "HTTPS" : "HTTP";
                System.out.printf("[%s] %s %s → %d%n", protocol, request.method, path, response.statusCode());
                response.addHeader("Connection", keepAlive ? "keep-alive" : "close");
                response.send(os, connection instanceof javax.net.ssl.SSLSocket);
            }

        } catch (Exception e) {
            if (!(e instanceof java.net.SocketException)) System.out.println("Kết nối bị gián đoạn.");
        }
    }

    private static String firstHeader(java.util.Map<String, List<String>> headers, String name) {
        List<String> values = headers.get(name);
        return (values != null && !values.isEmpty()) ? values.get(0) : null;
    }
}
