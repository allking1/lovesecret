---
paths:
  - "**/*.java"
---

# Phong cách code Java

## Format
- **Spotless + Palantir Java Format** (thụt 4 cách, tối đa 120 cột) là chuẩn duy nhất. Sửa xong chạy `./mvnw spotless:apply`; `./mvnw verify` báo lỗi nếu file chưa format. Không chỉnh tay chỗ formatter đã quyết.
- Không wildcard import (`import x.*`); import thừa bị Spotless xóa.

## Đặt tên
| Loại | Mẫu | Ví dụ |
|---|---|---|
| DTO | `XxxRequest`, `XxxResponse` | `RegisterRequest`, `UserResponse` |
| Service / repository / controller | `XxxService`, `XxxRepository`, `XxxController` | `LoginService` |
| API công bố | `XxxApi` + `XxxApiImpl` | `UserApi` |
| Kết quả nhiều nhánh | `XxxOutcome` (`sealed`) | `LoginOutcome.Locked` |
| Cấu hình | `XxxProperties` | `AuthProperties` |
| Method | động từ: `register`, `changePassword`, `findByEmailForUpdate` | |
| Boolean | `is/has/can…` | `isLoginLocked(now)` |
| Hằng số | `UPPER_SNAKE_CASE` | `BCRYPT_MAX_BYTES` |
| Test | mã BR + mô tả: `BR_AC_5_fifthFailureLocks` | |

Tên theo đúng cột "Tên code" ở SPEC §3. Code, tên biến, Javadoc, commit: tiếng Anh. Chữ người dùng thấy: tiếng Việt.

## Cách viết
- `record` cho DTO, kết quả, giá trị bất biến. `sealed interface` + `switch` pattern matching (không `default`) cho kết quả nhiều nhánh, để compiler báo khi thêm nhánh mới.
- Method ngắn, làm một việc, ở một mức trừu tượng; dài hơn ~30 dòng thì tách. Tham số hơn 4 thì gom thành `record`.
- **Không magic number/string:** hằng số có tên hoặc `*Properties`.
- `Optional` chỉ làm kiểu trả về (repository, tra cứu); không làm field hay tham số. Không gọi `Optional.get()`: dùng `orElseThrow(...)`.
- Không trả `null` cho collection: trả collection rỗng.
- `var` chỉ khi kiểu hiển nhiên ở vế phải (`var user = User.register(...)`).
- Không dùng Lombok. Entity tự viết constructor/getter; DTO là `record`.
- `final` cho field; lớp tiện ích là `final` + constructor `private`.

## Comment
- Javadoc cho lớp và method công khai không hiển nhiên, nói **vì sao** và ràng buộc (luật BR nào, điều kiện đồng thời), không kể lại code.
- Ghi mã luật ở chỗ cài đặt: `// BR-AC-5: lock after N consecutive failures`.
- Không để code bị comment-out, không `TODO` không có kế hoạch.
