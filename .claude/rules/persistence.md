---
paths:
  - "src/main/resources/db/migration/**"
  - "src/main/java/**/entity/**"
  - "src/main/java/**/repository/**"
  - "src/main/java/**/service/**"
---

# CSDL, entity, repository

Thiết kế bảng tổng thể: `docs/DATA-MODEL.md`. Lát nào làm khác thì sửa tài liệu trong cùng commit.

## Migration (Flyway)
- File `V{n}__{verb}_{object}.sql` (`V1__create_users.sql`, `V3__add_users_current_couple_id.sql`). **Không bao giờ sửa migration đã có**: đổi schema = migration mới.
- Mỗi bảng: `ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci`.
- Tên ràng buộc luôn đặt tường minh: `pk_<bảng>`, `uk_<bảng>_<cột>`, `fk_<bảng>_<cột-tham-chiếu>`, `ck_<bảng>_<luật>`, `idx_<bảng>_<cột>`. *Vì sao:* `ConstraintErrorMapping` và log dựa vào tên này.
- Thời điểm `DATETIME(6)` lưu UTC ↔ `Instant`; ngày lịch `DATE` ↔ `LocalDate`. Enum: `VARCHAR(n)` + `CHECK (col IN (...))`. Email, mã: `COLLATE utf8mb4_bin`.
- Ràng buộc `UNIQUE`/`CHECK`/FK là **hàng rào cuối** của luật: luật nào CSDL diễn đạt được thì đặt ở CSDL.

## Index
- Mỗi index phải có một truy vấn cần nó (ghi tên truy vấn/luật trong comment migration). Mỗi lần `UPDATE` một cột có trong index, InnoDB phải sửa cả entry của index đó, nên cột hay bị cập nhật (`status`, bộ đếm, `updated_at`) chỉ vào index khi một truy vấn thật sự lọc/sắp theo nó.
- **Index đỡ khóa ngoại không chứa cột hay bị `UPDATE`.** Khóa ngoại nào cũng có index riêng chỉ gồm cột khóa ngoại (`idx_<bảng>_<cột>`), khai báo **trước** các index khác bắt đầu bằng cùng cột để InnoDB chọn nó. *Vì sao:* `UPDATE` đổi một cột của index đang đỡ khóa ngoại làm InnoDB kiểm tra lại khóa ngoại và lấy khóa đọc trên dòng cha. Khóa ngầm đó có thể ngược thứ tự khóa của thao tác khác và gây deadlock (lát 3: đổi `pair_request.status` khóa ngầm `users`, deadlock với "đồng ý" — DATA-MODEL §3.2).

## Entity
- Constructor không tham số `protected` cho JPA + **factory method có tên** (`User.register(...)`). Không setter công khai: đổi trạng thái bằng method nghiệp vụ (`recordFailedLogin`, `changeDisplayName`) để luật nằm cạnh dữ liệu và test được không cần Spring.
- `@Column(name, nullable, length)` khớp migration (Hibernate chỉ `validate`). `Instant` cho thời điểm.
- Quan hệ `fetch = LAZY`, không `cascade`, không `orphanRemoval`. Thường chỉ lưu id (`Long authorId`) thay vì `@ManyToOne` khi không cần điều hướng.
- `equals/hashCode` không dựa trên field có thể đổi. Không tự viết khi không cần.

## Repository
- Interface Spring Data. Query đổi dữ liệu: `@Modifying(clearAutomatically = true, flushAutomatically = true)` + `@Query`, trả `int` (số dòng) để service kiểm tra `0` = điều kiện không còn đúng.
  - Ngoại lệ: câu chạy trong transaction của **module khác** (gọi qua `api`, vd. `StarWalletRepository.debit` khi mở Bí mật) chỉ `flushAutomatically = true`, không `clear`. *Vì sao:* `clear` tách mọi entity nơi gọi đã nạp, nên thay đổi sau đó của nơi gọi không bao giờ được ghi (lỗi đã gặp ở lát 8). Câu đó đọc dữ liệu bằng truy vấn trả về số/projection, không nạp entity, để không entity nào bị cũ.
- Method khóa: hậu tố `ForUpdate` + `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
- Query dài dùng text block `"""`.

## Đồng thời — luật chung
Chi tiết và lời giải từng tình huống: skill `concurrency-patterns`.
- **Ghi thì khóa:** transaction ghi vào một dòng có thể bị transaction khác ghi cùng lúc phải lấy khóa dòng đó (`findByIdForUpdate`) **làm lệnh đọc đầu tiên**, hoặc dùng `UPDATE` có điều kiện. *Vì sao:* Hibernate ghi lại **mọi cột** của entity khi commit, nên hai transaction sửa hai cột khác nhau của cùng dòng vẫn xóa mất thay đổi của nhau.
- Khóa là lệnh đọc đầu tiên, hoặc method dùng `isolation = READ_COMMITTED`: `SELECT` thường trước đó chốt snapshot cũ, và entity đã nằm trong persistence context không tự làm mới khi bị khóa.
- Khóa nhiều dòng theo thứ tự cố định (id tăng dần; `couple` trước `users`; `users` trước `remember_me_token`). Thứ tự này áp dụng cả với khóa ngầm: INSERT dòng con lấy khóa đọc trên dòng cha qua khóa ngoại.
- "Chèn nếu chưa có": `INSERT … ON DUPLICATE KEY UPDATE`, không `INSERT IGNORE`.
- Mỗi tình huống ở SPEC §7.2 có một test đồng thời.
