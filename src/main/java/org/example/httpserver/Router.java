package org.example.httpserver;

public class Router {

    public static HttpResponse route(HttpRequest request) {

        // Bắt sự kiện Đăng ký và Đăng nhập
        if (request.method.equals("POST") && request.url.equals("/register")) {
            return AuthController.handleRegister(request);
        }
        if (request.method.equals("POST") && request.url.equals("/login")) {
            return AuthController.handleLogin(request);
        }
        if (request.method.equals("POST") && request.url.equals("/upload")) {
            String author = AuthController.verifiedUser(request);
            if (author == null) return HttpResponse.message(403, "Vui lòng đăng xuất rồi đăng nhập lại để đăng bài.");
            return PostController.handleCreatePost(request, author);
        }
        if (request.method.equals("DELETE") && (request.url.equals("/api/posts") || request.url.startsWith("/api/posts/"))) {
            if (request.body != null && request.body.length > 0)
                return HttpResponse.message(400, "Yêu cầu xóa không được chứa dữ liệu kèm theo.");
            String id = request.url.substring("/api/posts".length());
            if (!id.matches("/[0-9a-f]{8}")) return HttpResponse.message(400, "Mã bài viết không hợp lệ.");
            return PostController.deletePost(id.substring(1), AuthController.verifiedUser(request));
        }
        // BẢO MẬT: Trạm kiểm soát truy cập vào trang Admin
        if (request.method.equals("GET") && request.url.equals("/admin.html")) {
            if (AuthController.verifiedUser(request) == null) {
                System.out.println("-> Truy cap trai phep! Day ve trang chu.");
                // Chưa đăng nhập -> Chuyển hướng ép buộc về trang chủ ("/login.html" cũ không tồn tại)
                HttpResponse res = new HttpResponse(302, "", null);
                res.addHeader("Location", "/index.html");
                return res;
            }
            System.out.println("-> Cookie hop le. Cho phep vao Admin.");
        }

        // BẢO MẬT: Xử lý Đăng xuất (Xóa Cookie)
        if (request.method.equals("GET") && request.url.equals("/logout")) {
            HttpResponse res = new HttpResponse(302, "", null);
            res.addHeader("Location", "/index.html");
            // SỬA Ở ĐÂY: Xóa đúng Cookie mang tên "username"
            res.addHeader("Set-Cookie", "username=; Path=/; Max-Age=0");
            res.addHeader("Set-Cookie", "ownerProof=; HttpOnly; Path=/; Max-Age=0; SameSite=Strict");
            return res;
        }
        // 1. Luồng lấy danh sách bài viết (API)
        // Bỏ qua toàn bộ query. Chỉ chữ ký hợp lệ mới xác định được chủ tài khoản.
        if (request.url.equals("/api/my-posts") || request.url.startsWith("/api/my-posts?")) {
            if (request.method.equals("GET")) {
                return PostController.getMyPosts(AuthController.verifiedUser(request));
            }
            // Navbar ở các trang khác chỉ cần kiểm tra phiên, không cần tải bài cá nhân.
            if (request.method.equals("HEAD")) {
                int status = AuthController.verifiedUser(request) == null ? 401 : 200;
                HttpResponse response = new HttpResponse(status, null, null);
                response.addHeader("Cache-Control", "private, no-store");
                return response;
            }
        }
        if (request.method.equals("GET") && request.url.equals("/api/posts")) {
            return PostController.getAllPosts(AuthController.verifiedUser(request));
        }
        // 2. Luồng xin cấp quyền xem ảnh thật
        if (request.method.equals("GET") && request.url.startsWith("/uploads/")) {
            return StaticFileHandler.handleUploadFolder(request.url);
        }

        // Mặc định: Trả về file giao diện tĩnh (HTML, CSS...)
        if (request.method.equals("GET")) {
            return StaticFileHandler.handle(request.url);
        }

        return StaticFileHandler.getErrorPage(405, "Method Not Allowed", "Phương thức không được hỗ trợ cho đường dẫn này.");
    }

}
