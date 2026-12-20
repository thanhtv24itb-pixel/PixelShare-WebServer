# PixelShare – hướng dẫn chạy và bảo vệ đồ án

## Chạy bằng IntelliJ IDEA

1. Mở thư mục chứa `pom.xml`, nạp dự án Maven và chọn JDK 25 cho Project SDK, Maven Runner và cấu hình chạy. Dự án dùng jBCrypt 0.4 như trước. Kiểm tra bằng `mvn -version` nếu dùng Maven từ Terminal. Trên máy đã kiểm thử, lệnh `java` ngoài IDE mặc định trỏ đến Java 8.
2. Chạy `org.example.httpserver.HttpServerApp` để mở ServerGUI. Đặt **Working directory** là thư mục chứa `pom.xml` để tìm đúng `users.txt`, `posts.txt` và `uploads/`. Chỉ chạy một tiến trình server trên một bộ dữ liệu.
3. Để chỉ chạy HTTP, bỏ chọn HTTPS, nhấn **Start**, mở http://localhost:8080/. Chờ dòng trạng thái cổng chuyển ON. Để chạy cả hai giao thức, cấu hình chứng chỉ theo phần dưới và giữ dấu chọn HTTPS.
4. Nhấn **Stop** trước khi đổi cổng hoặc số luồng. Khi **Start** sáng lại, listener và pool cũ đã được đóng. Nút **Làm mới thống kê** đọc số tài khoản và bài viết. Số TCP tự cập nhật mỗi 500 ms.

## Tạo chứng chỉ tự ký cho demo

Chạy PowerShell ở thư mục dự án. Chạy `ipconfig` và thay `192.168.1.20` bằng IPv4 của máy chủ trên mạng dùng để demo. Nếu chỉ chạy cục bộ, bỏ `,ip:192.168.1.20`. Lệnh sau dùng JDK 25 đã tìm thấy trên máy. Đổi đường dẫn nếu dùng JDK ở vị trí khác.

```powershell
if (Test-Path -LiteralPath '.\pixelshare.p12') {
    throw 'pixelshare.p12 đã tồn tại. Hãy dùng tên mới để giữ nguyên chứng chỉ cũ.'
}
& 'C:\Program Files\Java\jdk-25.0.2\bin\keytool.exe' -genkeypair -alias pixelshare -keyalg RSA -keysize 2048 -validity 365 -storetype PKCS12 -keystore '.\pixelshare.p12' -dname 'CN=localhost' -ext 'SAN=dns:localhost,ip:127.0.0.1,ip:192.168.1.20'
```

Nhập mật khẩu mới khi keytool hỏi. Giữ riêng mật khẩu và file PKCS12. Không đưa chúng vào Git hoặc gửi cho máy khách. File `keystore.p12` cũ được giữ nguyên. Bản sao lưu chứa dữ liệu và mã cũ có mật khẩu nên cần giữ riêng cả thư mục `backup/`.

Trong IntelliJ mở **Run → Edit Configurations…**, chọn **Application → HttpServerApp**. Tìm **Environment variables** trong **Modify options** nếu ô này đang ẩn. Nhấn nút mở bảng và thêm hai dòng riêng.

| Biến | Giá trị |
| --- | --- |
| KEYSTORE_FILE | Đường dẫn tuyệt đối tới pixelshare.p12, hoặc pixelshare.p12 nếu đặt đúng Working directory |
| KEYSTORE_PASSWORD | Mật khẩu đã nhập ở bước keytool |

Không lưu cấu hình này thành file dùng chung. Nhấn **Apply → OK**, chạy lại tiến trình Java để nhận biến mới. Chọn HTTPS, nhấn **Start**, đợi HTTP ON và HTTPS ON. Mở https://localhost:8443/ và https://127.0.0.1:8443/. Chứng chỉ tự ký có thể gây cảnh báo tin cậy dù SAN đúng. Chỉ tin cậy chứng chỉ demo sau khi đối chiếu với máy chủ. Không tắt xác minh TLS toàn hệ thống. Nếu địa chỉ LAN thay đổi, tạo chứng chỉ tên khác có SAN mới và cập nhật KEYSTORE_FILE.

Tham khảo [keytool của JDK 25](https://docs.oracle.com/en/java/javase/25/docs/specs/man/keytool.html) và [cấu hình biến trong IntelliJ](https://www.jetbrains.com/help/idea/program-arguments-and-environment-variables.html).

## Demo qua LAN

- Hai máy cần liên lạc được trên cùng mạng riêng. Nếu Windows hỏi quyền nhận kết nối, chỉ cho phép Java trên mạng riêng dùng để demo. Kiểm tra quy tắc tường lửa cho TCP 8080 và 8443. Không cần mở cổng ra Internet.
- Trên máy khách, mở `http://192.168.1.20:8080/` hoặc `https://192.168.1.20:8443/` với IP đã thay ở trên. localhost trên máy khách trỏ đến chính máy khách.
- Dùng HTTPS và tài khoản thử khi đăng nhập. HTTP truyền dữ liệu dạng rõ. Cookie Secure cấp qua HTTPS chỉ được gửi qua kết nối an toàn. Nên đăng nhập và đăng xuất trên cùng giao thức, cùng tên máy.
- Tạo thư mục dữ liệu trống riêng làm Working directory khi thử xóa. Dùng đường dẫn tuyệt đối cho KEYSTORE_FILE. Đăng nhập hai tài khoản ở hai hồ sơ trình duyệt, tạo bài nhiều ảnh, so sánh nút xóa của tác giả với người xem. Chỉ thử xóa bài giả.
- Xem log cùng lúc với tab Network trong DevTools. Đóng các tab, chờ quá 15 giây và quan sát bộ đếm. Trình duyệt có thể duy trì nhiều TCP đồng thời, mở kết nối dự phòng hoặc tự kết nối lại.

## Bài viết của tôi

Sau khi đăng nhập, chọn **Bài viết của tôi** cạnh **Upload** hoặc mở `/my-posts.html`. Nếu chưa đăng nhập, dùng nút **Đăng nhập** hoặc **Đăng ký** ngay trên trang. Khi chữ ký hết hạn hoặc JVM đã khởi động lại, đăng nhập lại để nhận chữ ký mới.

### Demo trên dữ liệu thử

1. Đặt **Working directory** của cấu hình chạy thành một thư mục trống riêng. Chạy ServerGUI và nhấn **Start**. Đăng ký hai tài khoản A và B trong hai hồ sơ trình duyệt khác nhau.
2. Đăng nhập A, mở **Bài viết của tôi**. Từ trạng thái trống, chọn **Đăng bài đầu tiên**. Đăng một bài có hai ảnh, sau đó đăng thêm một bài có một ảnh ở danh mục khác. Từ trang chủ, quay lại **Bài viết của tôi**.
3. Kiểm tra bài mới đứng đầu và tổng là 2 bài, 3 ảnh. Tìm theo tiêu đề, kết hợp lọc danh mục rồi kiểm tra hai số vẫn giữ nguyên. Mở bài hai ảnh, thử hai nút chuyển ảnh và xem bộ đếm quay vòng.
4. Đăng nhập B và kiểm tra danh sách riêng. Trong hồ sơ A, thử hủy xóa rồi xác nhận xóa bài hai ảnh. Tổng của A còn 1 bài, 1 ảnh. Bộ lọc đang chọn vẫn được giữ. Chỉ xóa bài thử.
5. Đăng xuất để trở về trang chủ. Truy cập trực tiếp `/my-posts.html` để xem yêu cầu đăng nhập. Trong DevTools → Network, kiểm tra phương thức GET, mã phản hồi và nội dung JSON của `/api/my-posts`.

### Luồng Client–Server để vấn đáp

1. Trình duyệt tải HTML tĩnh, sau đó JavaScript gửi `GET /api/my-posts` cùng cookie của website. Trang cá nhân không gọi `/api/posts`. Trang chủ và Upload dùng `HEAD /api/my-posts` khi có cookie tên để kiểm tra phiên cho Navbar mà không tải danh sách cá nhân.
2. Worker trong Thread Pool chạy `ClientHandler`. `HttpRequest.parse` đọc request từ socket. `Router` bỏ qua chuỗi truy vấn và gọi `AuthController.verifiedUser(request)` để kiểm tra thời hạn và chữ ký HMAC-SHA256 của `ownerProof` với tên đã mã hóa. Chỉ có cookie `username` thì xác thực thất bại.
3. Nếu xác thực thành công, `PostController.getMyPosts` dùng cùng khóa `PostController.class` với upload, xóa và thống kê. Bài mới được ghi cuối `posts.txt`, nên server duyệt ngược và chỉ đưa dòng có trường tác giả trùng chính xác vào JSON. Định dạng cũ vẫn là `id|title|author|category|description|image`.
4. `HttpResponse` gửi kết quả qua socket với `Content-Type: application/json; charset=UTF-8` và `Cache-Control: private, no-store`. GET trả `200` kèm mảng bài viết (có thể là `[]`), `401` nếu thiếu hoặc sai xác thực, `500` khi không đọc được dữ liệu. Hai phản hồi lỗi có trường `error`.
5. Trình duyệt đếm số phần tử và cộng số đường dẫn ảnh trong từng trường `image` trước khi lọc. Bộ lọc chỉ thay đổi các thẻ đang hiển thị. Sau xác nhận xóa, `DELETE /api/posts/{id}` kiểm tra lại quyền ở server. Trang gọi lại GET để cập nhật danh sách và tổng số, kể cả khi bài vừa bị xóa từ tab khác.

Trang chủ vẫn là bảng tin chung. Bộ lọc tác giả chỉ giới hạn kết quả của API cá nhân. Quy tắc truy cập ảnh trong `/uploads/` vẫn như trước. Thứ tự bài cá nhân dựa trên thứ tự ghi dòng vì tệp cũ không có trường thời gian.

## Nguyên lý và điểm cần nhớ khi vấn đáp

**Upload.** TCP chuyển một luồng byte. Một lần đọc có thể thiếu dữ liệu nên server đọc đến CRLF CRLF rồi đọc đủ Content-Length, giới hạn 30 × 1024² byte. Multipart chia nội dung bằng boundary. Mỗi ảnh được xác định bằng vị trí đầu và độ dài phần dữ liệu. Cộng các độ dài này để xét 25 MB và xét riêng từng ảnh với 5 MB. Dấu bằng được chấp nhận. 413 dành cho vượt giới hạn, 400 cho cấu trúc hoặc nội dung không hợp lệ. Server kiểm tra xong tất cả trước khi ghi. Ảnh dùng tên UUID, không dùng tên tệp khách gửi làm đường dẫn.

ImageIO đọc khung đầu JPEG, PNG và GIF. WebP dùng [cấu trúc RIFF và các chunk](https://developers.google.com/speed/webp/docs/riff_container) để kiểm tra kích thước và đầu khung. Giới hạn hiện tại là chưa giải mã toàn bộ dòng WebP và mọi khung ảnh động phía server. Trình duyệt thử giải mã ảnh trước khi cho gửi.

**TLS.** HTTP và HTTPS có hai socket lắng nghe. Mỗi cổng có luồng accept riêng, cả hai dùng chung pool. KeyStore đọc khóa riêng và chứng chỉ từ PKCS12. KeyManagerFactory cung cấp khóa cho SSLContext. SSLServerSocket cho phép TLS 1.2 và 1.3. Kết nối TCP được chấp nhận trước, quá trình bắt tay TLS diễn ra khi bắt đầu trao đổi dữ liệu qua SSLSocket. Sau giải mã, HTTP đi qua cùng ClientHandler và Router. Lỗi cấu hình TLS được ghi riêng và HTTP tiếp tục chạy.

**DELETE.** BCrypt kiểm tra đăng nhập. Server ký tên người dùng đã mã hóa URL và hạn dùng bằng HMAC-SHA256 với khóa ngẫu nhiên trong RAM. Cookie username vẫn phục vụ giao diện. Cookie ownerProof là HttpOnly và SameSite=Strict. API bài viết chỉ thêm canDelete. Server xác minh chữ ký và so khớp tác giả ở ngay thao tác xóa. Bài cũ dùng cùng sáu trường. Hạn chữ ký là 24 giờ và mất hiệu lực khi thoát JVM. Đăng xuất xóa cookie phía trình duyệt. Cơ chế này không có danh sách thu hồi bản sao cookie ở server. Nếu còn hiện tên cũ sau khi mở lại JVM, đăng xuất rồi đăng nhập lại.

Các thao tác dữ liệu bài viết dùng cùng khóa trong JVM. Hai client xóa cùng bài sẽ lần lượt nhận 200 và 404. Lần thứ hai không thay đổi trạng thái còn lại. 403 là sai quyền, 400 là sai yêu cầu, 500 là lỗi dữ liệu hoặc lưu trữ. Server giữ ảnh dùng chung, chỉ thao tác trên tên tệp trực tiếp trong uploads, đổi tên ảnh tạm trước khi thay posts.txt nguyên tử. Nếu ghi thất bại, server phục hồi tên cũ. Không có giao dịch xuyên nhiều file khi mất điện hoặc tiến trình bị buộc dừng. Nếu log báo lỗi phục hồi hay dọn tệp tạm, kiểm tra bản sao trước khi xử lý thủ công.

**TCP và đa luồng.** Số kết nối là số socket hiện có trong tập thread-safe. Thêm sau accept, bỏ khi worker kết thúc kể cả khi lỗi hoặc timeout. Nhiều request Keep-Alive trên cùng socket chỉ tính một lần. Giới hạn là 100 request mỗi socket và 15 giây chờ đọc. Max Threads mặc định 20. Khi toàn bộ worker bận, kết nối mới bị đóng và ghi log. Swing Timer đọc bộ đếm trên EDT. Khởi động, dừng và đọc thống kê tệp chạy ngoài EDT. Stop đóng listener, đợi accept kết thúc, đóng socket và chờ pool giải phóng.

## Kiểm tra lại trên máy trình diễn

1. Trong IntelliJ chạy Maven `compile` với JDK 25, rồi chạy HttpServerApp. Thử cả hai trạng thái checkbox HTTPS. Kiểm tra mật khẩu sai, thiếu file và trường hợp hợp lệ. Khi đổi biến môi trường phải chạy lại Java.
2. Dùng Chrome hoặc Edge mở trang đăng bài, kéo thả nhiều ảnh, kiểm tra xem trước và thông báo dung lượng. Thử thêm file sai định dạng vào nhóm. Toàn bộ lượt phải bị chặn.
3. Tìm theo tên tác giả, lọc danh mục, mở bài có nhiều ảnh và thử chuyển ảnh vòng qua đầu/cuối. Thử hủy xóa trước khi xác nhận xóa bài giả. Kiểm tra lại danh sách với bộ lọc đang dùng.
4. Dùng máy LAN thứ hai kiểm tra SAN, trạng thái tin cậy, cổng, log IP và port. Stop khi hai máy đang kết nối rồi Start lại.
