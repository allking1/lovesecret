# LoveSecret

Web app riêng tư cho cặp đôi: ghép đôi bằng mã, viết nhật ký chung, đánh dấu những ngày đáng nhớ, tặng sao và mở "Bí mật" bằng sao, chia tay có 3 ngày để quay lại, và giữ "Kỷ niệm" chỉ đọc sau khi kết thúc. Đồ án Project 1, Đại học Bách khoa Hà Nội (HUST).

- Đặc tả chức năng (nguồn sự thật duy nhất): [`docs/SPEC.md`](docs/SPEC.md)
- Mô hình dữ liệu, lý do thiết kế bảng và khóa: [`docs/DATA-MODEL.md`](docs/DATA-MODEL.md)
- Hệ thống thiết kế giao diện: [`docs/DESIGN-SYSTEM.md`](docs/DESIGN-SYSTEM.md), xem trực tiếp ở `/styleguide.html` khi app chạy

## Công nghệ

- Java 25, Spring Boot 4.1 (Spring Framework 7, Spring Security 7, Spring Data JPA / Hibernate 7)
- MySQL 8.4, schema quản lý bằng Flyway (`src/main/resources/db/migration`)
- Frontend HTML/CSS/JS thuần (ES module, không có bước build) trong `src/main/resources/static`
- Xác thực bằng session cookie + CSRF token; "ghi nhớ đăng nhập" bằng token xoay vòng
- Test: JUnit 5, MockMvc, Testcontainers (MySQL thật), ArchUnit; định dạng code bằng Spotless (Palantir Java Format)

## Yêu cầu

- JDK 25
- Docker (Docker Desktop trên Windows/macOS) đang chạy: app ở profile `dev` tự bật MySQL từ `compose.yaml`, test tự bật MySQL qua Testcontainers
- Không cần cài Maven: dùng `./mvnw` (Maven 3.9.9)

## Chạy app

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Mở <http://localhost:8080>. Lần đầu Docker tải image `mysql:8.4`; container `lovesecret-mysql-1` được giữ lại sau khi tắt app, nên dữ liệu còn nguyên ở lần chạy sau.

Thử với hai người: mở một cửa sổ ở `http://localhost:8080` và một cửa sổ ở `http://127.0.0.1:8080` (hai địa chỉ có cookie riêng), tạo hai tài khoản, rồi dùng mã ghép đôi của người này để gửi lời mời từ người kia.

### Dữ liệu demo

Tắt app, giữ Docker chạy, rồi chạy:

```bash
./mvnw test -Dtest=DemoDataSeeder -Ddemo.seed=true
```

Lệnh này **xóa sạch CSDL dev** rồi tạo cặp đôi Gia (`gia@gmail.com`) và Quỳnh (`quynh@gmail.com`), mật khẩu `12345678`: gần 700 ngày nhật ký, tặng sao, Bí mật, Sự kiện, một lần chia tay đã thành Kỷ niệm và một lần khôi phục. Mọi thao tác đi qua REST API thật với đồng hồ được tua về đúng thời điểm trong kịch bản [`src/test/resources/demo/demo-story.yml`](src/test/resources/demo/demo-story.yml), nên số dư, giới hạn theo ngày, trạng thái và thông báo đều do chính code nghiệp vụ tính. Mốc thời gian tính lùi từ lúc chạy (Status chỉ sống 24 giờ, hôm chạy là sinh nhật Gia), nên chạy lại vào sáng hôm demo. Email chỉ ghi ra log; khi demo cũng nên để `MAIL_DELIVERY=log` vì hai địa chỉ trên là Gmail thật của người khác.

### Biến môi trường

Đặt trong môi trường hoặc trong file `.env` ở thư mục gốc (đã nằm trong `.gitignore`), mỗi dòng `TÊN=giá trị`:

| Biến | Khi nào cần |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Chỉ khi chạy **không** có Docker Compose (tự trỏ tới một MySQL khác) |
| `MAIL_DELIVERY` | `log` (mặc định ở profile `dev`: email chỉ ghi ra log) hoặc `smtp` (gửi thật; mặc định khi không chạy profile `dev`) |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Khi `MAIL_DELIVERY=smtp`: tài khoản Gmail riêng cho app và App Password 16 ký tự (SPEC §7.4) |
| `EVENT_REMINDER_TIME` | Giờ chạy job nhắc Sự kiện, mặc định `08:00`. Đặt vài phút tới (`HH:mm`) rồi chạy lại app để thử email nhắc mà không phải chờ |

Test không đọc file `.env`, nên các giá trị thử nghiệm ở đó không làm đổi kết quả test.

## Chạy test

```bash
./mvnw test                          # toàn bộ test (cần Docker)
./mvnw test -Dtest=TenLopTest        # một lớp test
./mvnw verify                        # test + kiểm tra định dạng code (Spotless)
./mvnw spotless:apply                # tự định dạng code
```

Tên test bắt đầu bằng mã luật nghiệp vụ trong SPEC (vd. `BR_SC_7_openTwiceAtOnce_spendsOnce`). Các tình huống đồng thời ở SPEC §7.2 có test chạy song song trên MySQL thật (`*ConcurrencyTest`).

### Thử API bằng Swagger UI

Chạy app ở profile `dev` rồi mở <http://localhost:8080/swagger-ui.html>: danh sách toàn bộ endpoint theo module, bấm "Try it out" để gọi thử. Gọi `POST /api/sessions` (hoặc đăng nhập trên web ở cùng địa chỉ) trước; cookie phiên và CSRF token được gửi kèm tự động. Các profile khác không có trang này.

### Thử API bằng file `.http`

Thư mục [`http/`](http) có một file cho mỗi chức năng (`auth`, `pairing`, `status`, `diary`, `event`, `star`, `secret`, `notification`, `breakup`), chạy được bằng HTTP Client của IntelliJ khi app đang chạy ở profile `dev`. Mỗi request có kiểm tra kết quả; đầu mỗi file ghi thứ tự chạy và các lưu ý (vd. `diary.http` phải chờ 5 phút cửa sổ sửa).

## Cấu trúc mã nguồn

Package gốc `com.project.lovesecret`, chia theo chức năng:

| Package | Nội dung |
|---|---|
| `auth` | Tài khoản, đăng nhập/đăng xuất, ghi nhớ đăng nhập, mã ghép đôi |
| `pairing` | Lời mời ghép đôi, cặp đôi, kiểm tra quyền truy cập dữ liệu cặp đôi (`CoupleAccessService`) |
| `status` | Trạng thái 24 giờ |
| `diary` | Nhật ký (viết, sửa trong 5 phút, đăng ngay, nháp) |
| `event` | Sự kiện, tính mốc, job nhắc |
| `star` | Ví sao, tặng sao |
| `secret` | Bí mật có giá mở bằng sao |
| `saved` | Lưu bản sao nhật ký / Bí mật của người kia |
| `breakup` | Chia tay, khôi phục, kết thúc (`ENDED`) và Kỷ niệm |
| `notification` | Thông báo trong web và email nhắc |
| `common` | Cấu hình, bảo mật, mã lỗi, thời gian, gửi email — không chứa logic nghiệp vụ |

Trong mỗi package: `api` (giao diện công bố cho module khác — module chỉ gọi nhau qua đây), `controller`, `service`, `repository`, `entity`, `dto`. Quy tắc kiến trúc được `ArchitectureTest` kiểm tra tự động.

Giao diện: mỗi trang nằm trong thư mục module (`static/<module>/<trang>.html` + `.js`), module JS dùng chung ở `static/js/`, token và component CSS ở `static/css/`.

## Giới hạn của bản đồ án

Chạy local bằng HTTP; khi triển khai thật cần HTTPS và cờ `Secure` cho cookie. Chưa mã hóa nội dung trong CSDL; chưa có xác minh email, quên mật khẩu, xóa tài khoản. Danh sách đầy đủ: SPEC §9.
