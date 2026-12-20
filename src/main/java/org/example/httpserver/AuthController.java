package org.example.httpserver;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.HashMap;
import java.util.Map;
import org.mindrot.jbcrypt.BCrypt;
public class AuthController {
    // Nơi lưu trữ tài khoản (bạn có thể đổi đường dẫn tùy ý)
    private static final String USER_FILE = "users.txt";

    public static HttpResponse handleRegister(HttpRequest request) {
        Map<String,String> formData = parseFormData(request.body);
        String username = formData.get("username");
        String password = formData.get("password");


        if (username == null || username.isBlank() || username.matches("(?s).*[|\\p{Cntrl}].*") || password == null || password.isBlank()) {
            String error = "<h1>Thieu ten dang nhap hoac mat khau!</h1><a href='/'>Quay lai</a>";
            return new HttpResponse(200, "text/html; charset=UTF-8", error.getBytes(StandardCharsets.UTF_8));
        }

        // Khóa luồng (synchronized) để tránh lỗi nếu 2 người đăng ký cùng 1 lúc
        synchronized (AuthController.class) {
            // LỖI CŨ: không kiểm tra trùng tên -> ai cũng đăng ký được tên đã tồn tại,
            // và lần đăng nhập sau sẽ luôn khớp với dòng ĐẦU TIÊN khớp username (mật khẩu cũ).
            File file = new File(USER_FILE);
            if (file.exists()) {
                try (BufferedReader br = new BufferedReader(new FileReader(file, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        String[] part = line.split("\\|");
                        if (part.length == 2 && part[0].equals(username)) {
                            String error = "<h1>Ten dang nhap da ton tai!</h1><a href='/'>Quay lai</a>";
                            return new HttpResponse(200, "text/html; charset=UTF-8", error.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                } catch (IOException e) {
                    System.out.println("Loi doc file: " + e.getMessage());
                }
            }

            try (FileWriter fw = new FileWriter(USER_FILE, StandardCharsets.UTF_8, true)) {
                String hashedPassword = BCrypt.hashpw(password, BCrypt.gensalt(12));
                fw.write(username + "|" + hashedPassword + "\n");
            } catch (IOException e) {
                System.out.println("Loi ghi file: " + e.getMessage());
                return new HttpResponse(500, "text/html", "Loi Server".getBytes());
            }
        }

        // SỬA Ở ĐÂY: "/login.html" không tồn tại (frontend dùng modal ngay trên index.html),
        // nên trước đây request follow-redirect này luôn ra 404 vô ích. Trỏ về "/index.html" cho đúng thực tế.
        return redirect("/index.html");
    }

    public static synchronized HttpResponse handleLogin(HttpRequest request) {
        Map<String, String> formData = parseFormData(request.body);
        String username = formData.get("username");
        String password = formData.get("password");


        if (username == null || password == null) return HttpResponse.message(400, "Thiếu thông tin đăng nhập.");
        boolean isSuccess = false;

        // Đọc file users.txt lên để dò tìm
        File file = new File(USER_FILE);
        if (file.exists()) {
            try (BufferedReader br = new BufferedReader(new FileReader(file, StandardCharsets.UTF_8))){
                String line;
                while ((line = br.readLine()) != null){
                    String[] part = line.split("\\|");
                    if (part.length == 2) {
                        if (part[0].equals(username) && BCrypt.checkpw(password, part[1])) {
                            isSuccess = true;
                            break;
                        }
                    }

                }
            }
            catch (IOException e) {
                e.printStackTrace();
            }
        }

        if (isSuccess) {
            System.out.println("-> Dang nhap THANH CONG!");
            // SỬA Ở ĐÂY: "/admin.html" không tồn tại trong Public (không phải bug chức năng vì
            // frontend chỉ reload lại index.html sau khi login, nhưng trỏ về file không tồn tại
            // vẫn là sai và gây 404 vô ích nếu ai đó gọi thẳng /login). Trỏ về "/index.html".
            HttpResponse response = redirect("/index.html");

            // JS vẫn đọc username để hiển thị. Cookie thứ hai chứng minh đã qua bước BCrypt.
            String name = URLEncoder.encode(username, StandardCharsets.UTF_8).replace("+", "%20");
            String expires = Long.toString(System.currentTimeMillis() + 86_400_000L);
            String proof = expires + "." + HexFormat.of().formatHex(sign(name, expires));
            response.addHeader("Set-Cookie", "username=" + name + "; Path=/; SameSite=Lax");
            response.addHeader("Set-Cookie", "ownerProof=" + proof + "; HttpOnly; Path=/; SameSite=Strict");
            return response;
        } else {
            System.out.println("-> Dang nhap THAT BAI!");
            String error = "<h1>Sai tai khoan hoac mat khau!</h1><a href='/'>Quay lai</a>";
            return new HttpResponse(200, "text/html; charset=UTF-8", error.getBytes(StandardCharsets.UTF_8));
        }
    }

    // Khóa chỉ sống trong tiến trình. Sau khi mở lại ứng dụng cần đăng nhập lại.
    private static final byte[] SIGNING_KEY = new byte[32];
    static {
        new SecureRandom().nextBytes(SIGNING_KEY);
    }

    private static byte[] sign(String name, String expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SIGNING_KEY, "HmacSHA256"));
            return mac.doFinal((expires + ":" + name).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String verifiedUser(HttpRequest request) {
        String name = null, proof = null;
        for (String line : request.headers.getOrDefault("Cookie", List.of())) {
            for (String item : line.split(";")) {
                String cookie = item.trim();
                if (cookie.startsWith("username=")) name = cookie.substring(9);
                if (cookie.startsWith("ownerProof=")) proof = cookie.substring(11);
            }
        }
        if (name == null || proof == null || !proof.matches("[0-9]{13}\\.[0-9a-f]{64}")) return null;
        String expires = proof.substring(0, 13);
        if (Long.parseLong(expires) <= System.currentTimeMillis()) return null;
        byte[] signature = HexFormat.of().parseHex(proof.substring(14));
        return MessageDigest.isEqual(signature, sign(name, expires))
                ? URLDecoder.decode(name, StandardCharsets.UTF_8) : null;
    }

    // Trả về một Response yêu cầu trình duyệt tự chuyển trang (Mã 302)
    private static HttpResponse redirect(String location) {
        HttpResponse response = new HttpResponse(302, "", null);
        // Dùng hàm addHeader mới tạo để nhét Location vào
        response.addHeader("Location", location);
        return response;
    }

    // Hàm tiện ích: Dịch chuỗi "tendangnhap=admin&matkhau=123" thành Map
    private static Map<String, String> parseFormData(byte[] body) {
        Map<String, String> result = new HashMap<>();
        if (body == null) return result;

        String bodyString = new String(body, StandardCharsets.UTF_8);
        String[] pairs = bodyString.split("&");
        for (String pair : pairs) {
            String[] keyValue = pair.split("=");
            if (keyValue.length == 2) {
                try {
                    String key = URLDecoder.decode(keyValue[0], StandardCharsets.UTF_8);
                    String value = URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8);
                    result.put(key, value);
                } catch (Exception e) {
                    // Bo qua loi parse
                }
            }
        }
        return result;
    }
}
