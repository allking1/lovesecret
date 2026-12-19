# LoveSecret

Web app riêng tư cho cặp đôi (đồ án Project 1, HCMUS, làm một mình).

**Đặc tả: `docs/SPEC.md` là nguồn sự thật duy nhất về chức năng.** Trước khi lập kế hoạch hay viết code cho một chức năng, đọc mục tương ứng trong SPEC (thuật ngữ §3, vòng đời trạng thái §4, luật `BR-…` §5, cấu hình §6, đồng thời §7.2). Spec mơ hồ hoặc mâu thuẫn → hỏi người phát triển, rồi cập nhật SPEC sau khi được đồng ý.

## Công nghệ
- Java 25 (OpenJDK), Spring Boot 4.1.2 (Spring Framework 7), Spring Data JPA / Hibernate 7, Spring Security 7, MySQL.
- Build bằng Maven 3.9.x qua `./mvnw`. Giữ Maven ở dòng 3.9.x (kể cả trong `.mvn/wrapper/maven-wrapper.properties`): IntelliJ của người phát triển dùng Maven bundled 3.9.9 và lỗi khi gặp bản Maven khác.
- Spring Boot 4 khác ví dụ Spring Boot 3: Jackson 3 (`tools.jackson.*`), `@MockitoBean` thay `@MockBean`. Không chắc API nào → kiểm tra tài liệu chính thức của đúng phiên bản.
- Schema CSDL quản lý bằng **Flyway**: migration SQL viết tay ở `src/main/resources/db/migration/` (`V1__…sql`, `V2__…sql`), `spring.jpa.hibernate.ddl-auto=validate`. Không bao giờ sửa migration đã có; đổi schema = thêm migration mới. Bộ ký tự `utf8mb4`.
- Cấu hình dùng `application.yml` (+ `application-dev.yml`), không dùng `application.properties`.
- Không dùng Lombok: DTO là `record`, entity tự viết constructor/getter.
- Frontend: HTML/CSS/JS tĩnh trong `src/main/resources/static/`, JS thuần dạng ES module, không có bước build; gọi REST API `/api/**` bằng `fetch` qua một module bọc chung (gắn header CSRF, đọc lỗi `{code, message}`). Chèn dữ liệu người dùng chỉ bằng `textContent`. Xác thực bằng session cookie + CSRF token (SPEC §2).
- Chạy local (HTTP), chưa triển khai server thật.

## Lệnh
- Chạy app: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` — chỉ cần Docker đang chạy: Spring Boot tự bật MySQL 8.4 từ `compose.yaml` (container `lovesecret-mysql-1`, giữ lại sau khi tắt app). App ở `http://localhost:8080`.
- Toàn bộ test: `./mvnw test` — một lớp test: `./mvnw test -Dtest=TenLopTest` (cần Docker; test tự bật MySQL qua Testcontainers).
- Format code: `./mvnw spotless:apply` (Palantir Java Format). Kiểm tra đầy đủ trước khi báo xong: `./mvnw verify` (test + `spotless:check`).
- Biến môi trường `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` chỉ cần khi chạy **không** có Docker Compose; `MAIL_USERNAME`, `MAIL_PASSWORD` chỉ cần khi gửi email thật: profile `dev` ghi email ra log, muốn gửi thật qua Gmail thì thêm `MAIL_DELIVERY=smtp` (SPEC §7.4). Các biến này đặt được trong file `.env` ở thư mục gốc (đã git-ignore); test chạy với profile `test` (`@IntegrationTest`) nên không đọc `.env`. Thử email nhắc mà không chờ 08:00: đặt `EVENT_REMINDER_TIME=HH:mm` (vài phút tới) rồi chạy lại app.

## Kiến trúc & quy ước
- Package gốc `com.project.lovesecret`, chia theo chức năng: `com.project.lovesecret.{auth, pairing, event, diary, status, star, secret, saved, breakup, notification, common}`; trong mỗi package chia `api / controller / service / repository / entity / dto` (`auth` có thêm `security`).
  - **Module chỉ gọi nhau qua `<module>.api`** (interface + lớp cài đặt package-private chỉ chuyển lời gọi sang service; không trả entity). Chi tiết: `.claude/rules/java-architecture.md`.
  - `pairing` chứa cả `PairRequest` lẫn `Couple`.
  - `saved` chứa `SavedItem`, dùng chung cho nhật ký, Bí mật và `Archive`, nên không đặt trong package nào của ba chức năng đó.
  - `breakup` chứa chia tay, khôi phục, job `ENDED` và `Archive`.
  - `common` chứa cấu hình (`@ConfigurationProperties`, `Clock`), bảo mật, `ErrorCode` + exception + `@RestControllerAdvice`; không chứa logic nghiệp vụ.
- Mã HTTP theo bảng ở SPEC §2: dữ liệu người gọi không được thấy trả **404** giống như không tồn tại; 403 chỉ khi thấy được nhưng không được làm thao tác đó.
- Tên entity, enum, trạng thái dùng đúng cột "Tên code" ở SPEC §3.
- API nhận/trả DTO (Java `record`); entity JPA chỉ nằm ở tầng service/repository.
- Validate đầu vào bằng `jakarta.validation`. Lỗi nghiệp vụ → exception riêng → `@RestControllerAdvice` trả `{"code", "message"}` (SPEC §2).
- Thông báo lỗi cho người dùng phải nói đúng trường hợp đang xảy ra, nêu đủ điều kiện và cách sửa. Chỉ gộp nhiều trường hợp vào một câu chung khi một luật bảo mật hoặc riêng tư ở SPEC yêu cầu (chi tiết: `.claude/rules/api-design.md` mục "Message cho người dùng").
- Mọi con số nghiệp vụ đọc từ `@ConfigurationProperties` (SPEC §6).
- Thời gian: inject `java.time.Clock` (múi giờ `Asia/Ho_Chi_Minh`) thay vì gọi `LocalDate.now()` / `Instant.now()` trực tiếp, để test được cửa sổ 5 phút, 24h, 3 ngày.
- Mọi endpoint kiểm tra người gọi thuộc cặp đôi sở hữu dữ liệu và được phép thấy dữ liệu đó.
- Code, tên biến, commit message: tiếng Anh. Chữ hiển thị cho người dùng và `message` lỗi: tiếng Việt.

## Nguyên tắc mở rộng
Luật ở SPEC còn có thể đổi khi làm tới từng chức năng, nên giữ mỗi loại quyết định ở **một chỗ**:
- Kiểm tra "người gọi thuộc cặp đôi nào, cặp đôi đang `ACTIVE` hay `PAUSED`, thao tác đọc hay ghi" nằm trong một service dùng chung (`CoupleAccessService` ở `pairing`, công bố cho module khác qua `pairing.api`). Đổi luật `PAUSED` chỉ sửa ở đó.
- Trạng thái phụ thuộc thời gian (hết hạn lời mời, hết `PAUSED`, 5 phút nhật ký, 24h Status) tính bằng một hàm từ dấu thời gian + `Clock`; job nền chỉ chốt trạng thái, không phải nơi quyết định (SPEC §7.3).
- `ErrorCode` là một enum tập trung (mã + HTTP status + message tiếng Việt).
- `Notification` lưu `type` (enum) + nội dung chữ; thêm loại thông báo mới không cần đổi bảng.
- Gửi email qua interface `EmailSender`.
- Mọi con số nghiệp vụ trong `@ConfigurationProperties`.
- Cơ chế khóa cho tình huống đồng thời phân tích khi làm tới lát của chức năng đó, không thiết kế trước.
- Khi quyết định một điểm mơ hồ với người phát triển: cập nhật luật ở SPEC §5 và thêm một dòng vào **Nhật ký quyết định** (SPEC §10).

## Cách làm việc
- Luật code chi tiết ở `.claude/rules/` (kiến trúc, REST API, style, CSDL, test, frontend), được `ArchitectureTest`, `FrontendSafetyTest` và Spotless kiểm tra tự động.
- Làm theo từng lát dọc ở SPEC §8; mỗi lát một phiên làm việc.
- Lát nào cũng: lập kế hoạch trước → viết test cho các `BR-…` liên quan (tên test ghi mã BR) → cài đặt → chạy test và **dán kết quả test** trước khi báo xong.
- Test tích hợp gắn `@IntegrationTest` (`src/test/java/.../support/`): MySQL thật + `MutableClock` (tua thời gian) + MockMvc, mọi lớp dùng chung một context/container — đừng thêm cấu hình riêng cho từng lớp test. Gửi CSRF trong test bằng `RealCsrf.csrf()`, **không** dùng `SecurityMockMvcRequestPostProcessors.csrf()` (nó thay repository CSRF trong filter dùng chung, làm hỏng các test sau).
- Test tích hợp và các tình huống đồng thời ở SPEC §7.2 chạy với MySQL thật qua **Testcontainers** (máy có Docker): `spring-boot-testcontainers` + `@ServiceConnection`, image `mysql:8.4`. Testcontainers 2.x: artifact có tiền tố `testcontainers-` (`org.testcontainers:testcontainers-mysql`, `testcontainers-junit-jupiter`), lớp container ở `org.testcontainers.mysql.MySQLContainer`.
- Người phát triển đang học backend: với mỗi quyết định về thiết kế bảng, ranh giới `@Transactional`, cơ chế khóa (optimistic/pessimistic), giải thích lý do trong 2–3 câu.
- Giao diện (SPEC §8 bước 1b): đẹp, có cá tính, không theo khuôn "giao diện AI" (gradient tím, font Inter, thẻ kính mờ, icon emoji). Mọi trang chỉ dùng token và component chung (`css/tokens.css`, `css/components.css`), không tự đặt màu/khoảng cách riêng. Font phải hiển thị đúng đủ dấu tiếng Việt. Thứ tự trong mỗi lát: backend + test → file `http/<chức-năng>.http` → giao diện hoàn chỉnh.
- Trước khi làm giao diện, đọc `docs/DESIGN-SYSTEM.md` (luật token, danh sách component/icon, module JS dùng chung, quy ước trang chủ chỉ tóm tắt) và xem `/styleguide.html`.
- Lát xong và test xanh → đề xuất commit message, chờ người phát triển **review và đồng ý** rồi mới commit; chỉ push khi được bảo.
- Đi từng phần một: xong một lát (hoặc một bước) thì dừng, báo cáo và chờ người phát triển cho đi tiếp.
- Trả lời người phát triển bằng tiếng Việt.
