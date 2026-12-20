package org.example.httpserver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class PostController {
    private static final Path POSTS = Path.of("posts.txt");
    private static final Path UPLOADS = Path.of("uploads").toAbsolutePath().normalize();
    private static final String[] KEYS = {"id","title","author","category","description","image"};

    private static List<String> lines() throws IOException {
        return Files.notExists(POSTS) ? new ArrayList<>() : Files.readAllLines(POSTS);
    }

    // File tạm nằm cùng ổ đĩa. Nếu không thể thay nguyên tử, giữ nguyên posts.txt.
    private static void save(List<String> lines) throws IOException {
        Path temp = Files.createTempFile(POSTS.toAbsolutePath().getParent(), "posts-", ".tmp");
        try {
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, POSTS, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            removeTemp(temp);
        }
    }

    private static void removeTemp(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            System.err.println("Không thể dọn tệp tạm " + file.getFileName());
        }
    }

    public static HttpResponse getAllPosts(String viewer) {
        return listPosts(viewer, false);
    }

    public static HttpResponse getMyPosts(String viewer) {
        if (viewer == null) return json(401, "{\"error\":\"Vui lòng đăng nhập để xem bài viết của bạn.\"}");
        return listPosts(viewer, true);
    }

    // Cùng khóa PostController.class với lưu, xóa và đọc thống kê trong ServerGUI.
    private static synchronized HttpResponse listPosts(String viewer, boolean mineOnly) {
        StringJoiner posts = new StringJoiner(",", "[", "]");
        try {
            List<String> data = lines();
            // Bài mới luôn được ghi cuối tệp. Chỉ đảo chiều duyệt cho trang cá nhân.
            for (String line : mineOnly ? data.reversed() : data) {
                String[] fields = line.split("\\|", -1);
                if (fields.length < KEYS.length) continue;
                boolean owner = fields[2].equals(viewer);
                if (mineOnly && !owner) continue;
                StringJoiner post = new StringJoiner(",", "{", "}");
                for (int i = 0; i < KEYS.length; i++)
                    post.add("\"" + KEYS[i] + "\":\"" + escapeJson(fields[i]) + "\"");
                post.add("\"canDelete\":" + owner);
                posts.add(post.toString());
            }
            return json(200, posts.toString());
        } catch (IOException e) {
            if (mineOnly) return json(500, "{\"error\":\"Không đọc được danh sách bài viết.\"}");
            return HttpResponse.message(500, "Không đọc được danh sách bài viết.");
        }
    }

    private static HttpResponse json(int status, String body) {
        HttpResponse response = new HttpResponse(status, "application/json; charset=UTF-8",
                body.getBytes(StandardCharsets.UTF_8));
        response.addHeader("Cache-Control", "private, no-store");
        return response;
    }

    public static HttpResponse handleCreatePost(HttpRequest request, String author) {
        MultipartPost post;
        try {
            // Kiểm tra toàn bộ ảnh trước khi lấy khóa và ghi bất kỳ tệp nào.
            post = MultipartPost.parse(request);
        } catch (HttpRequest.PayloadTooLargeException e) {
            return HttpResponse.message(413, e.getMessage());
        } catch (IllegalArgumentException e) {
            return HttpResponse.message(400, e.getMessage());
        }
        return store(post, author, request.body);
    }

    private static synchronized HttpResponse store(MultipartPost post, String author, byte[] body) {
        List<Path> created = new ArrayList<>();
        boolean saved = false;
        try {
            List<String> lines = lines();
            Set<String> ids = new HashSet<>();
            for (String line : lines) ids.add(line.split("\\|", 2)[0]);
            String id;
            do {
                id = UUID.randomUUID().toString().substring(0, 8);
            } while (ids.contains(id));

            Files.createDirectories(UPLOADS);
            checkDirectory();
            StringJoiner urls = new StringJoiner(",");
            for (var image : post.images()) {
                String name = UUID.randomUUID() + "." + image.ext();
                Path path = UPLOADS.resolve(name);
                try (var stream = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                    created.add(path);
                    stream.write(body, image.start(), image.size());
                }
                urls.add("/uploads/" + name);
            }
            lines.add(String.join("|", id, post.title(), author, post.category(), post.description(), urls.toString()));
            save(lines);
            saved = true;
            HttpResponse response = new HttpResponse(302, "", null);
            response.addHeader("Location", "/index.html");
            return response;
        } catch (IOException e) {
            return HttpResponse.message(500, "Không lưu được bài viết. Hãy kiểm tra quyền ghi và dung lượng đĩa.");
        } finally {
            if (!saved) created.forEach(PostController::removeTemp);
        }
    }

    // Chỉ chấp nhận một tên tệp trực tiếp trong uploads, kể cả tên cũ có khoảng trắng.
    static Path imagePath(String url) throws IOException {
        if (!url.startsWith("/uploads/")) throw new IOException();
        String name = url.substring("/uploads/".length());
        if (!name.matches("(?i)[^/\\\\:\\p{Cntrl}]+\\.(jpg|jpeg|png|gif|webp)")) throw new IOException();
        checkDirectory();
        Path path = UPLOADS.resolve(name);
        if (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        return path;
    }

    private static void checkDirectory() throws IOException {
        if (Files.notExists(UPLOADS, LinkOption.NOFOLLOW_LINKS)) return;
        var attrs = Files.readAttributes(UPLOADS, java.nio.file.attribute.BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isDirectory() || attrs.isOther() || attrs.isSymbolicLink())
            throw new IOException("Thư mục uploads không hợp lệ.");
    }

    public static synchronized HttpResponse deletePost(String id, String viewer) {
        Map<Path,Path> staged = new LinkedHashMap<>();
        try {
            List<String> lines = lines();
            int index = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (!lines.get(i).startsWith(id + "|")) continue;
                if (index != -1) throw new IOException("Trùng mã bài viết.");
                index = i;
            }
            if (index < 0) return HttpResponse.message(404, "Bài viết không còn tồn tại.");
            String[] fields = lines.remove(index).split("\\|", -1);
            if (fields.length != 6) throw new IOException();
            if (!fields[2].equals(viewer)) return HttpResponse.message(403, "Bạn không có quyền xóa bài viết này.");

            // Giữ ảnh dùng chung với bất kỳ bài còn lại nào, kể cả dữ liệu cũ.
            Set<Path> targets = new HashSet<>();
            for (String url : fields[5].split(",")) targets.add(imagePath(url));
            for (String line : lines) {
                String[] parts = line.split("\\|", -1);
                if (parts.length < 6) continue;
                for (String shared : parts[5].split(",")) {
                    if (shared.startsWith("/uploads/")) targets.remove(UPLOADS.resolve(shared.substring(9)).normalize());
                }
            }

            // Đổi tên trước khi cập nhật danh sách. Nếu ghi thất bại, khôi phục các tên cũ.
            for (Path path : targets) {
                if (Files.notExists(path)) continue;
                Path temp = UPLOADS.resolve(UUID.randomUUID() + ".tmp");
                Files.move(path, temp);
                staged.put(path, temp);
            }
            save(lines);
        } catch (IOException | InvalidPathException e) {
            staged.forEach((original, temp) -> {
                try {
                    Files.move(temp, original);
                } catch (IOException restoreError) {
                    System.err.println("Cần phục hồi ảnh " + temp.getFileName() + " thành " + original.getFileName());
                }
            });
            return HttpResponse.message(500, "Không thể xóa bài viết. Hãy kiểm tra dữ liệu và quyền ghi.");
        }
        staged.values().forEach(PostController::removeTemp);
        return HttpResponse.message(200, "Đã xóa bài viết.");
    }

    private static String escapeJson(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\p{Cntrl}", " ");
    }
}
