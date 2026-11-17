# LoveSecret

Web app riêng tư cho cặp đôi (đồ án Project 1, HCMUS, làm một mình).

**Đặc tả: `docs/SPEC.md` là nguồn sự thật duy nhất về chức năng.** Trước khi lập kế hoạch hay viết code cho một chức năng, đọc mục tương ứng trong SPEC (thuật ngữ §3, vòng đời trạng thái §4, luật `BR-…` §5, cấu hình §6, đồng thời §7.2). Spec mơ hồ hoặc mâu thuẫn → hỏi người phát triển, rồi cập nhật SPEC sau khi được đồng ý.

## Công nghệ
- Java 25 (OpenJDK), Spring Boot 4.1.2 (Spring Framework 7), Spring Data JPA / Hibernate 7, Spring Security 7, MySQL.
- Build bằng Maven 3.9.x qua `./mvnw`. Giữ Maven ở dòng 3.9.x (kể cả trong `.mvn/wrapper/maven-wrapper.properties`): IntelliJ của người phát triển dùng Maven bundled 3.9.9 và lỗi khi gặp bản Maven khác.
- Spring Boot 4 khác ví dụ Spring Boot 3: Jackson 3 (`tools.jackson.*`), `@MockitoBean` thay `@MockBean`. Không chắc API nào → kiểm tra tài liệu chính thức của đúng phiên bản.
- Frontend: HTML/CSS/JS tĩnh trong `src/main/resources/static/`, gọi REST API `/api/**` bằng `fetch`. Xác thực bằng session cookie + CSRF token (SPEC §2).

## Lệnh
- Chạy app: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`
- Toàn bộ test: `./mvnw test` — một lớp test: `./mvnw test -Dtest=TenLopTest`
- Biến môi trường cần có: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `MAIL_USERNAME`, `MAIL_PASSWORD` (profile `dev` ghi email ra log, không cần biến mail).

## Kiến trúc & quy ước
- Package gốc `com.project.lovesecret`, chia theo chức năng: `com.project.lovesecret.{auth, pairing, event, diary, status, star, secret, breakup, notification, common}`; trong mỗi package chia `controller / service / repository / entity / dto`.
- Tên entity, enum, trạng thái dùng đúng cột "Tên code" ở SPEC §3.
- API nhận/trả DTO (Java `record`); entity JPA chỉ nằm ở tầng service/repository.
- Validate đầu vào bằng `jakarta.validation`. Lỗi nghiệp vụ → exception riêng → `@RestControllerAdvice` trả `{"code", "message"}` (SPEC §2).
- Mọi con số nghiệp vụ đọc từ `@ConfigurationProperties` (SPEC §6).
- Thời gian: inject `java.time.Clock` (múi giờ `Asia/Ho_Chi_Minh`) thay vì gọi `LocalDate.now()` / `Instant.now()` trực tiếp, để test được cửa sổ 5 phút, 24h, 3 ngày.
- Mọi endpoint kiểm tra người gọi thuộc cặp đôi sở hữu dữ liệu và được phép thấy dữ liệu đó.
- Code, tên biến, commit message: tiếng Anh. Chữ hiển thị cho người dùng và `message` lỗi: tiếng Việt.

## Cách làm việc
- Làm theo từng lát dọc ở SPEC §8; mỗi lát một phiên làm việc.
- Lát nào cũng: lập kế hoạch trước → viết test cho các `BR-…` liên quan (tên test ghi mã BR) → cài đặt → chạy test và **dán kết quả test** trước khi báo xong.
- Test tích hợp và các tình huống đồng thời ở SPEC §7.2 chạy với MySQL thật qua **Testcontainers** (máy có Docker): `spring-boot-testcontainers` + `@ServiceConnection`, image `mysql:8.4`. Testcontainers 2.x: artifact có tiền tố `testcontainers-` (`org.testcontainers:testcontainers-mysql`, `testcontainers-junit-jupiter`), lớp container ở `org.testcontainers.mysql.MySQLContainer`.
- Người phát triển đang học backend: với mỗi quyết định về thiết kế bảng, ranh giới `@Transactional`, cơ chế khóa (optimistic/pessimistic), giải thích lý do trong 2–3 câu.
- Lát xong và test xanh → đề xuất commit message, chờ người phát triển đồng ý rồi mới commit.
- Trả lời người phát triển bằng tiếng Việt.
