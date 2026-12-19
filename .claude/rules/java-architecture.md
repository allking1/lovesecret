---
paths:
  - "src/main/java/**"
---

# Kiến trúc backend

Luật ở đây được `ArchitectureTest` kiểm tra tự động khi có thể. Luật nghiệp vụ nằm ở `docs/SPEC.md`, thiết kế bảng ở `docs/DATA-MODEL.md`.

## Module
- **Mỗi chức năng là một module** = một package dưới `com.project.lovesecret` (`auth`, `pairing`, `status`, …). `common` là phần dùng chung (cấu hình, bảo mật, lỗi, validate, web), không chứa luật nghiệp vụ.
- Cấu trúc trong module:

  | Package | Chứa |
  |---|---|
  | `api` | Interface công bố cho module khác (`XxxApi`), record trao đổi, lớp cài đặt `XxxApiImpl` **package-private** |
  | `controller` | `@RestController` |
  | `service` | Logic nghiệp vụ, `@Transactional`, kết quả `sealed` |
  | `repository` | Spring Data repository |
  | `entity` | Entity JPA |
  | `dto` | `record` request/response của REST API |
  | `security` | Chỉ `auth`: cài đặt các điểm mở rộng bảo mật mà `common` khai báo |

  `XxxProperties` đặt ở gốc module.

## Giao tiếp giữa các module
- **Module B chỉ được dùng module A qua `a.api`.** Không gọi service, repository, entity, dto của A. *Vì sao:* ranh giới rõ, đổi bên trong A không làm vỡ B, và mọi lời gọi chéo đều nhìn thấy ở một interface.
- Interface API chỉ nhận/trả kiểu Java cơ bản hoặc `record` khai báo trong `a.api`. **Không bao giờ trả entity.** *Vì sao:* module kia giữ được entity thì sửa được dữ liệu của A ngoài transaction và luật của A.
- `XxxApiImpl` chỉ chuyển lời gọi sang service của A và đổi kiểu nếu cần. **Logic nằm ở service.**
- Chỉ tạo `api` khi có module đầu tiên cần dùng. Không tạo interface rỗng "để dành".
- Không được phụ thuộc vòng giữa các module. Hai module cần nhau thì tách phần chung ra, hoặc đảo phụ thuộc bằng interface.
- `common` không phụ thuộc module nào. Khi `common` cần một khả năng do module cung cấp (vd. kiểm tra phiên cần đọc bảng `users`), `common` khai báo interface, module cài đặt và đăng ký thành bean. *Vì sao:* đảo phụ thuộc giữ `common` dùng được cho mọi module.

## Tầng trong một module
- `controller → service → repository`. Controller không dùng repository hay entity.
- **Controller mỏng:** nhận DTO đã validate, lấy người gọi (`@AuthenticationPrincipal AuthenticatedUser`), gọi **một** method service, chọn HTTP status. Không có `if` nghiệp vụ. Ngoại lệ duy nhất: phần việc web/phiên quanh lời gọi đó (đặt phiên, cookie ghi nhớ) qua các lớp ở `auth.security`, vì service không được biết tới HTTP.
- **Service trả DTO** (`XxxResponse.from(entity)`) hoặc kết quả `sealed`; entity không ra khỏi service.
- Mọi endpoint kiểm tra người gọi có quyền với dữ liệu (SPEC §7.1), ở service.

## Transaction
- Chỉ dùng `org.springframework.transaction.annotation.Transactional`, chỉ ở tầng `service`. Mỗi thao tác nghiệp vụ là **một** transaction; đọc thuần dùng `readOnly = true`.
- **Thao tác trải qua nhiều transaction** (vd. đăng nhập: kiểm tra mật khẩu, rồi phát token) có thể bị thao tác khác chen vào giữa. Transaction sau phải **khóa lại và kiểm tra lại** điều kiện mà transaction trước đã dựa vào (vd. `credentials_version`), không tin kết quả cũ.
- Không gọi method `@Transactional` của chính lớp đó (gọi nội bộ đi vòng qua proxy nên annotation không có tác dụng). Cần nhiều transaction thì dùng `TransactionTemplate` hoặc tách bean.
- **Kết quả thay vì exception:** thao tác phải lưu lại dữ liệu cả khi thất bại (đếm lần sai mật khẩu, đếm quota) trả về `sealed interface XxxOutcome` để transaction commit; controller đổi kết quả thất bại thành `BusinessException`. *Vì sao:* exception trong `@Transactional` làm rollback luôn phần vừa đếm.
- Ngoài trường hợp trên, lỗi nghiệp vụ ném `BusinessException(ErrorCode)` → rollback.
- Cơ chế khóa cho tình huống đồng thời: skill `concurrency-patterns` và `persistence.md`.

## Lỗi
- Lỗi nghiệp vụ chỉ qua `BusinessException(ErrorCode)`; không dùng `ResponseStatusException` hay tự dựng `ResponseEntity` lỗi.
- Mã lỗi mới thêm vào enum `ErrorCode` (một chỗ duy nhất), đúng nhóm `CLIENT`/`SYSTEM` (xem `api-design.md`).
- Vi phạm ràng buộc UNIQUE có ý nghĩa nghiệp vụ → module khai báo bean `ConstraintErrorMapping`, không `try/catch` trong service.
- Không bắt `Exception` chung để nuốt lỗi. Lỗi không lường trước để `GlobalExceptionHandler` trả 500 và log.

## Thời gian, cấu hình, phụ thuộc
- Thời gian chỉ qua `Clock` được inject: `Instant.now(clock)`, `LocalDate.now(clock)`. Đọc `now` **một lần** đầu thao tác rồi truyền xuống, để mọi phép so sánh trong một request dùng cùng một mốc.
- Trạng thái phụ thuộc thời gian tính từ dấu thời gian + `now` (SPEC §7.3), không đọc cột trạng thái do job ghi.
- Mọi con số nghiệp vụ đọc từ `*Properties` (SPEC §6). Hằng số kỹ thuật (độ dài `pairCode`, 72 byte của BCrypt) là `static final` có tên và chú thích lý do.
- Chỉ constructor injection, field `private final`. Không `@Autowired` trên field.

## Log
- SLF4J (`LoggerFactory.getLogger(Xxx.class)`), không `System.out`, `printStackTrace`.
- **Không log** mật khẩu, token, cookie, email, nội dung người dùng viết. Log id (`userId=42`).
- `warn` cho tình huống bất thường nhưng đã xử lý (vd. phát hiện token bị dùng lại); `error` chỉ cho lỗi cần người sửa.
