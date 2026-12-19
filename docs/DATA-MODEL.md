# LoveSecret: Mô hình dữ liệu

> Thiết kế dữ liệu tổng thể cho toàn bộ `docs/SPEC.md`, ở mức **logical**: bảng, cột, kiểu, ràng buộc, index.
> Entity JPA và migration Flyway vẫn viết **theo từng lát**: mỗi lát lấy tài liệu này làm điểm xuất phát rồi chốt chi tiết. Lát nào làm khác tài liệu thì cập nhật lại tài liệu trong cùng commit.

## 1. Quy ước chung

| Quy ước | Lý do |
|---|---|
| Tên bảng/cột `snake_case`, theo tên code ở SPEC §3 (`couple`, `diary_entry`, …). Riêng bảng người dùng tên là `users` | `USER` là từ khóa trong MySQL và cũng là tên hàm, đặt tên khác để khỏi phải đặt trong dấu nháy |
| Khóa chính `id BIGINT AUTO_INCREMENT` | Đơn giản, index nhỏ. Id đoán được vẫn an toàn vì mọi API kiểm tra quyền và trả 404 cho dữ liệu không được thấy (§7.1) |
| Thời điểm: `DATETIME(6)`, lưu **UTC** (`Instant`) | Đã cấu hình `hibernate.jdbc.time_zone: UTC`. Độ chính xác micro giây giúp so sánh cửa sổ 5 phút / 24h / 72h không bị làm tròn |
| Ngày lịch: `DATE` (`LocalDate`), theo giờ `Asia/Ho_Chi_Minh` | Dùng cho ngày gốc Sự kiện, ngày mốc và ngày đếm giới hạn. Đây là "ngày" theo nghĩa nghiệp vụ, không phải thời điểm |
| Trạng thái/enum: `VARCHAR` + `CHECK (col IN (...))` | Đọc được trực tiếp khi xem bảng. `CHECK` (MySQL ≥ 8.0.16) chặn giá trị rác. Riêng `notification.type` **không** có `CHECK` để thêm loại thông báo mới không cần migration. *Kiểm chứng ở lát 2:* Hibernate `validate` chấp nhận cột `VARCHAR` cho `@Enumerated(STRING)` |
| Văn bản ngắn: `VARCHAR(n)`, n bằng giới hạn ở §6 | Trong MySQL, n là số **ký tự**, khớp cách đếm code point của §6. Kiểm tra độ dài thật vẫn ở backend (sau chuẩn hóa NFC); cột chỉ là hàng rào cuối |
| Văn bản dài (5.000 / 10.000 ký tự): `TEXT` | utf8mb4 tối đa 4 byte/ký tự, nên 10.000 ký tự ≤ 40 KB, dưới giới hạn 64 KB của `TEXT` |
| `email`, `pair_code` dùng `COLLATE utf8mb4_bin` | Collation mặc định `utf8mb4_0900_ai_ci` không phân biệt dấu, nên `é` = `e` và hai email khác nhau có thể bị coi là trùng. Java đã chuẩn hóa (chữ thường / in hoa) trước khi lưu, nên so sánh nhị phân là đúng |
| Mọi bảng dữ liệu của cặp đôi có `couple_id` | Mọi truy vấn lọc theo cặp mà `CoupleAccessService` trả về, nên không thể đọc nhầm dữ liệu của cặp khác. Khi `ENDED`, dọn dữ liệu chỉ cần `DELETE … WHERE couple_id = ?`. Cặp đôi mới tự nhiên bắt đầu trống (BR-BR-6) |
| **Không có xóa mềm** | Mọi lần "xóa" trong SPEC đều là xóa hẳn. Những gì cần giữ lại đã được **sao chép** (`saved_item`, `archive_item`), nên không có cột `deleted` nào phải nhớ lọc |
| Khóa ngoại **không** `ON DELETE CASCADE`, trừ `event_reminder → event` | Service xóa tường minh, đúng thứ tự, nên đọc code là thấy dữ liệu nào bị xóa. Riêng nhật ký nhắc là dữ liệu phụ của Sự kiện, xóa theo là đương nhiên |
| Không có cột `@Version` | Các chỗ tranh chấp dùng UPDATE có điều kiện, ràng buộc UNIQUE hoặc khóa bi quan (skill `concurrency-patterns`). Thêm `@Version` khi một lát cần đến |
| Session đăng nhập **không** lưu CSDL | Dùng `HttpSession` trong bộ nhớ: chạy local một instance thì đủ (§2) |

## 2. Sơ đồ quan hệ

### 2.1. Tài khoản, ghép đôi, thông báo, sao lưu

```mermaid
erDiagram
    users ||--o{ pair_request : "gửi (sender_id)"
    users ||--o{ pair_request : "nhận (receiver_id)"
    users }o--o| couple : "current_couple_id"
    couple }o--|| users : "user1_id / user2_id"
    users ||--o{ daily_quota : "đếm theo ngày"
    users ||--o{ notification : "nhận (user_id, không khóa ngoại, §3.15)"
    users ||--o{ archive : "sở hữu (owner_id)"
    users ||--o{ remember_me_token : "ghi nhớ đăng nhập"
    couple ||--o{ archive : "sinh ra khi ENDED (2 bản)"
    archive ||--o{ archive_item : "gồm"

    users {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar display_name
        char pair_code UK
        boolean accept_pair_requests
        int failed_login_count
        datetime locked_until
        int credentials_version
        bigint current_couple_id FK
        datetime created_at
    }
    remember_me_token {
        bigint id PK
        bigint user_id FK
        char series UK
        char token_hash
        char previous_token_hash
        datetime rotated_at
        datetime expires_at
        datetime created_at
    }
    pair_request {
        bigint id PK
        bigint sender_id FK
        bigint receiver_id FK
        varchar status
        datetime created_at
        datetime resolved_at
    }
    couple {
        bigint id PK
        bigint user1_id FK
        bigint user2_id FK
        varchar status
        datetime created_at
        datetime paused_at
        bigint paused_by_id FK
        datetime ended_at
    }
    daily_quota {
        bigint id PK
        bigint user_id FK
        varchar quota_type
        date quota_date
        int used
    }
    notification {
        bigint id PK
        bigint user_id
        varchar type
        varchar content
        datetime created_at
        datetime read_at
    }
    archive {
        bigint id PK
        bigint owner_id FK
        bigint couple_id FK
        bigint partner_id FK
        datetime started_at
        datetime ended_at
    }
    archive_item {
        bigint id PK
        bigint archive_id FK
        varchar item_type
        varchar origin
        bigint author_id FK
        varchar title
        text content
        varchar state
        datetime written_at
    }
```

### 2.2. Dữ liệu của cặp đôi

Mọi bảng dưới đây có `couple_id`. Cột `*_id` trỏ tới người dùng là FK tới `users` (lược bớt đường nối cho dễ nhìn).

```mermaid
erDiagram
    couple ||--o{ event : "có"
    event ||--o{ event_reminder : "đã nhắc"
    couple ||--o{ diary_entry : "có"
    couple ||--o{ status : "có (tối đa 2)"
    couple ||--o{ star_wallet : "có (tối đa 2)"
    couple ||--o{ star_gift : "có"
    couple ||--o{ secret : "có"
    couple ||--o{ saved_item : "có"

    event {
        bigint id PK
        bigint couple_id FK
        bigint owner_id FK
        varchar name
        date origin_date
        varchar count_type
        datetime created_at
        datetime updated_at
    }
    event_reminder {
        bigint id PK
        bigint event_id FK
        date milestone_date
        tinyint days_before
        datetime created_at
    }
    diary_entry {
        bigint id PK
        bigint couple_id FK
        bigint author_id FK
        text content
        datetime written_at
        datetime publish_at
        datetime updated_at
    }
    status {
        bigint user_id PK
        bigint couple_id FK
        varchar content
        datetime set_at
    }
    star_wallet {
        bigint id PK
        bigint couple_id FK
        bigint user_id FK
        int balance
        int total_received
    }
    star_gift {
        bigint id PK
        bigint couple_id FK
        bigint giver_id FK
        bigint receiver_id FK
        int amount
        varchar message
        datetime created_at
    }
    secret {
        bigint id PK
        bigint couple_id FK
        bigint author_id FK
        varchar title
        text content
        varchar status
        int price
        datetime created_at
        datetime updated_at
        datetime sealed_at
        datetime opened_at
    }
    saved_item {
        bigint id PK
        bigint couple_id FK
        bigint owner_id FK
        varchar source_type
        bigint source_id
        bigint author_id FK
        varchar title
        text content
        datetime written_at
        datetime saved_at
    }
```

## 3. Chi tiết từng bảng

### 3.1. `users` (package `auth`, lát 2; `accept_pair_requests`, `current_couple_id` thêm ở lát 3)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `email` | VARCHAR(254) `utf8mb4_bin` | NOT NULL, **UNIQUE**. Đã trim + chữ thường (BR-AC-3) |
| `password_hash` | VARCHAR(100) | NOT NULL. `{bcrypt}…` của `DelegatingPasswordEncoder` (68 ký tự), để dư cho thuật toán khác |
| `display_name` | VARCHAR(50) | NOT NULL |
| `pair_code` | CHAR(8) `utf8mb4_bin` | NOT NULL, **UNIQUE**. Lưu dạng in hoa, không gạch (`K7M2QX9P`); dấu gạch chỉ thêm khi hiển thị (BR-PC-1). CHECK `REGEXP '^[2-9ABCDEFGHJKMNPQRSTUVWXYZ]{8}$'` (31 ký tự, bỏ `0 O 1 I L`) |
| `accept_pair_requests` | BOOLEAN | NOT NULL DEFAULT TRUE (BR-PR-13) |
| `failed_login_count` | INT | NOT NULL DEFAULT 0, CHECK `ck_users_failed_login_count` ≥ 0 (BR-AC-5) |
| `locked_until` | DATETIME(6) | NULL. Đang khóa ⇔ `locked_until > now` (suy ra) |
| `credentials_version` | INT | NOT NULL DEFAULT 0, CHECK `ck_users_credentials_version` ≥ 0. Tăng mỗi lần đổi mật khẩu hoặc phát hiện token ghi nhớ bị đánh cắp. Mỗi phiên lưu số này lúc đăng nhập; request mang số cũ thì phiên bị hủy (BR-AC-4, BR-AC-6) |
| `current_couple_id` | BIGINT | NULL, FK → `couple`. Cặp `ACTIVE`/`PAUSED` hiện tại; NULL khi chưa có cặp hoặc cặp đã `ENDED` |
| `created_at` | DATETIME(6) | NOT NULL |

- **`current_couple_id` là hàng rào "mỗi người tối đa một cặp"** (BR-PR-1, §7.2). Lúc đồng ý ghép đôi: `UPDATE users SET current_couple_id = :c WHERE id IN (:a, :b) AND current_couple_id IS NULL` phải trả về **2** dòng, nếu không thì rollback. Cột này cũng giúp `CoupleAccessService` tìm cặp của người gọi bằng một lần đọc theo khóa chính.
- **Cặp đã hết `PAUSED` nhưng job chưa chạy:** `current_couple_id` vẫn trỏ vào cặp đó, dù theo §7.3 cặp đã `ENDED` (suy ra). Cách xử lý (chốt ở lát 10, đổi so với bản thiết kế đầu):
  - `CoupleAccessService` (mọi API cần cặp) chỉ **suy ra**: cặp `PAUSED` có `paused_at + pause-duration ≤ now` coi như `ENDED` → `NOT_IN_COUPLE`. Không ghi gì.
  - **Ghi** kịch bản `ENDED` (§6) ở các điểm vào **chưa mở transaction**: `GET /api/couples/current` (mọi trang gọi khi tải và làm mới), `GET /api/archives`, gửi lời mời (cho người gửi và chủ mã), đồng ý lời mời (cho hai người). Gọi qua `pairing.api.CoupleEnding`, nơi cài đặt từ chối chạy khi đang có transaction.
  - *Vì sao không ghi trong `CoupleAccessService` như bản đầu:* các method đó chạy bên trong transaction của nơi gọi (`lockForWrite` là `MANDATORY`). Mở transaction con để xóa dữ liệu cặp cần thêm một kết nối; nếu transaction cha đã giữ một khóa mà kịch bản cần, luồng tự chờ chính nó tới hết `innodb_lock_wait_timeout` mà InnoDB không phát hiện được (hai kết nối khác nhau). Kịch bản idempotent nên chạy thừa không sao.

  Nhờ vậy người dùng ghép đôi lại được ngay khi hết 72h (BR-BR-6), không phụ thuộc lúc job chạy.
- Đổi mã (BR-PC-2) chỉ ghi đè `pair_code`, không lưu lịch sử. Mã mới trùng (cực hiếm) thì bị UNIQUE chặn → sinh lại.
- **Mọi transaction ghi vào dòng `users` lấy khóa dòng (`SELECT … FOR UPDATE`) làm lệnh đọc đầu tiên** (đăng nhập, đổi tên, đổi mật khẩu; lát 3: đổi mã, ghép đôi). Lý do: Hibernate ghi lại **mọi cột** của entity khi commit, nên "đổi tên" và "đếm lần sai" chạy song song sẽ xóa mất thay đổi của nhau dù sửa hai cột khác nhau. Chi tiết các tình huống đồng thời của tài khoản: §3.16.
- Khóa đăng nhập trả `LOGIN_LOCKED` (đã chốt 24/11/2026), nên không cần bảng đếm lần sai theo email.
- **`auth.api.UserApi` là đường duy nhất `pairing` chạm vào `users`** (lát 3): tra chủ mã, khóa hai dòng, gán `current_couple_id`, lấy tên hiển thị. Hai method khóa/ghi có `@Transactional(propagation = MANDATORY)`: khóa dòng chỉ có nghĩa khi được giữ tới lúc transaction ghép đôi commit, nên gọi ngoài transaction là lỗi ngay. Method khóa trả **projection** (đọc bằng native `SELECT … FOR UPDATE`), không trả entity: entity `User` đã nằm trong persistence context sẽ không được làm mới khi bị khóa, còn projection luôn mang giá trị vừa đọc dưới khóa.
- `current_couple_id` chỉ được ghi bằng câu UPDATE có điều kiện (entity khai báo cột này `insertable = false, updatable = false`), nên không lần lưu entity nào ghi đè được giá trị cũ lên nó.

### 3.2. `pair_request` (`pairing`, lát 3)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `sender_id`, `receiver_id` | BIGINT | NOT NULL, FK → `users`; CHECK `sender_id <> receiver_id` |
| `status` | VARCHAR(10) | NOT NULL, CHECK ∈ {`PENDING`,`ACCEPTED`,`DECLINED`,`CANCELLED`,`EXPIRED`} |
| `created_at` | DATETIME(6) | NOT NULL. Hết hạn ⇔ `created_at + pair.request.ttl ≤ now` (suy ra, BR-PR-8) |
| `resolved_at` | DATETIME(6) | Thời điểm rời `PENDING`. CHECK `(status = 'PENDING') = (resolved_at IS NULL)` |

Index:
- `(sender_id)`, `(receiver_id)`: **chỉ để làm index của hai khóa ngoại**, khai báo trước các index khác để InnoDB chọn chúng. Lý do (phát hiện bằng test đồng thời ở lát 3): InnoDB kiểm tra lại khóa ngoại, tức lấy khóa đọc trên dòng `users`, mỗi khi một `UPDATE` đổi bất kỳ cột nào của index đang đỡ khóa ngoại đó. Nếu index đỡ khóa ngoại là `(sender_id, status, …)` thì mọi lần đổi `status` sẽ ngầm khóa dòng `users` *sau* dòng `pair_request`, ngược thứ tự của "đồng ý" (khóa `users` trước) → đồng ý ↔ hủy / từ chối / hết hạn bị deadlock.
- `(sender_id, status, created_at, id)`: kiểm tra BR-PR-2 và danh sách lời mời đi (phân trang con trỏ đọc thẳng index).
- `(receiver_id, status, created_at, id)`: kiểm tra BR-PR-3 và danh sách lời mời đến.
- `(sender_id, receiver_id, status, resolved_at)`: thời gian chờ sau khi bị từ chối (BR-PR-12).
- `(status, created_at)`: job hết hạn.

- Gắn với **người dùng**, không gắn với mã, nên đổi mã không ảnh hưởng (BR-PC-2).
- Mọi chuyển trạng thái là `UPDATE … WHERE id = ? AND status = 'PENDING'`: đồng ý, từ chối, hủy và hết hạn chạy cùng lúc thì chỉ một bên thắng (§7.2).
- Mọi chuyển trạng thái **do người dùng** (đồng ý, từ chối, "Từ chối tất cả", hủy, tự hủy theo BR-PR-10) phải thêm điều kiện `AND created_at > :cutoff`. Lời mời đã quá hạn thì chỉ được thành `EXPIRED`, và nó thuộc về job. Nếu không có điều kiện này:
  - lời mời đã quá hạn có thể bị từ chối thành `DECLINED` và kích hoạt nhầm thời gian chờ 24h (BR-PR-12);
  - người gửi nhận nhầm thông báo "bị từ chối" / "tự hủy" thay vì "hết hạn".

  Thao tác trên một lời mời đã quá hạn trả về như lời mời không còn `PENDING`.
- **Bẫy snapshot khi gửi và đồng ý** (skill `concurrency-patterns`): gửi lời mời phải tra `users` theo `pair_code` bằng một `SELECT` thường. Dưới `REPEATABLE READ`, lệnh đó chốt snapshot **trước** khi khóa, nên các kiểm tra sau khi có khóa đọc dữ liệu cũ. Khi đó A→B và B→A cùng lúc có thể tạo hai lời mời. Cách làm:
  1. Chạy hai phương thức này với `@Transactional(isolation = READ_COMMITTED)`.
  2. Khóa hai dòng `users` theo id tăng dần (`… WHERE id IN (:a, :b) ORDER BY id FOR UPDATE`).
  3. **Đọc lại `pair_code` từ dòng đã khóa**, vì entity đã nằm trong persistence context không tự làm mới khi bị khóa. Mã không còn khớp mã người gửi nhập thì thất bại theo BR-PR-5 (§7.2: đổi mã đúng lúc có người gửi bằng mã cũ).
- *Vì sao không có UNIQUE "một lời mời PENDING gửi đi"*: một lời mời đã quá 72h có thể vẫn là `PENDING` trong CSDL vì job chưa chạy. Ràng buộc UNIQUE sẽ chặn nhầm lần gửi mới hợp lệ (BR-PR-8 nói lời mời quá hạn không còn tính). Hàng rào ở đây là khóa bi quan hai dòng `users` (skill `concurrency-patterns`).

### 3.3. `couple` (`pairing`; chia tay ở `breakup`, lát 10)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `user1_id`, `user2_id` | BIGINT | NOT NULL, FK → `users`. CHECK `user1_id < user2_id` |
| `status` | VARCHAR(10) | NOT NULL, CHECK ∈ {`ACTIVE`,`PAUSED`,`ENDED`} |
| `created_at` | DATETIME(6) | NOT NULL. Ngày bắt đầu cặp đôi |
| `paused_at` | DATETIME(6) | Lúc bấm chia tay (BR-BR-1). Hết hạn khôi phục ⇔ `paused_at + breakup.pause-duration ≤ now` |
| `paused_by_id` | BIGINT | FK → `users`, người bấm chia tay |
| `ended_at` | DATETIME(6) | Lúc chuyển `ENDED` |

CHECK nhất quán giữa trạng thái và các cột:
- `ACTIVE` → `paused_at`, `paused_by_id`, `ended_at` đều NULL (khôi phục thì xóa hai cột pause).
- `PAUSED` → `paused_at`, `paused_by_id` NOT NULL và `ended_at` NULL.
- `ENDED` → `ended_at` NOT NULL.

Index: `(status, paused_at)` cho job `ENDED`.

- `user1_id < user2_id` cho mỗi cặp đúng một cách lưu, và cho sẵn **thứ tự khóa** (id nhỏ trước) để tránh deadlock.
- **Thứ tự khóa giữa các bảng: `couple` trước, `users` sau.** Kịch bản `ENDED` khóa `couple` (bước 1) rồi mới ghi `users` (bước 4). Thao tác nào đang giữ khóa `users` (ghép đôi) thì không được khóa dòng `couple` đã có, vì làm vậy sẽ deadlock với `ENDED`. Đó là lý do việc chốt muộn `ENDED` (§3.1) chạy xong, ở transaction riêng, **trước** khi ghép đôi khóa `users`.
- Dòng `couple` **được giữ lại** sau `ENDED` (trạng thái cuối): `archive` trỏ tới nó. Quay lại với nhau thì tạo dòng mới (§4.2).
- **Dòng `couple` là điểm khóa chung** cho "thao tác ghi đúng lúc chia tay / `ENDED`" (§7.2 bổ sung), sẽ phân tích ở lát 4/10. Đề xuất: thao tác ghi đọc dòng `couple` bằng `FOR SHARE`, còn chia tay / khôi phục / `ENDED` đổi dòng bằng UPDATE có điều kiện, nên hai bên tự xếp hàng. Lưu ý: thao tác chia tay **không** được lấy `FOR SHARE` trước rồi mới UPDATE. Nếu hai người cùng bấm thì cả hai cùng giữ khóa đọc và cùng chờ nâng lên khóa ghi, gây deadlock.

### 3.4. `event` (`event`, lát 6)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK |
| `owner_id` | BIGINT | NOT NULL, FK → `users`. **Chỉ chủ sở hữu thấy** (BR-EV-1): mọi truy vấn lọc `owner_id = :me` |
| `name` | VARCHAR(100) | NOT NULL |
| `origin_date` | DATE | NOT NULL. Từ 1900-01-01 đến hôm nay; kiểm tra ở Java vì "hôm nay" phụ thuộc `Clock` (BR-EV-8) |
| `count_type` | VARCHAR(8) | NOT NULL, CHECK ∈ {`DAY`,`MONTH`,`YEAR`,`BIRTHDAY`} (`BIRTHDAY` thêm ở lát 6, BR-EV-10) |
| `created_at`, `updated_at` | DATETIME(6) | NOT NULL |

CHECK `origin_date >= '1900-01-01'` (cận dưới của BR-EV-8; cận trên là "hôm nay" nên kiểm ở Java).

Index (chốt ở lát 6):
- `idx_event_owner_id (owner_id)`: đỡ khóa ngoại, đồng thời phục vụ danh sách (`owner_id = ? AND couple_id = ?`) và phép đếm giới hạn BR-EV-8. Mỗi người tối đa 100 dòng nên lọc thêm `couple_id` trên các dòng đó là đủ.
- `idx_event_couple_id (couple_id)`: đỡ khóa ngoại, xóa theo cặp khi `ENDED`.
- Bỏ index ghép `(couple_id, owner_id)` của bản thiết kế đầu: không truy vấn nào cần thêm nó.

- **Thứ tự danh sách** (mốc gần nhất trước) phụ thuộc hôm nay nên không lấy được từ index: service đọc hết sự kiện của người gọi (≤ 100), tính mốc, sắp xếp rồi cắt trang theo con trỏ `(ngày mốc, id)`.
- **Giới hạn 100 sự kiện khi hai tab tạo cùng lúc** (§7.2): tạo sự kiện khóa chia sẻ dòng `couple` (`CoupleApi.lockForWrite`), rồi khóa dòng `users` của chủ (`FOR UPDATE`, qua `UserApi.lockUser`), rồi mới đếm, ở `READ_COMMITTED`. Hai lượt tạo của cùng một người vì thế xếp hàng trên dòng `users`, lượt sau đếm thấy lượt trước. *Vì sao khóa dòng `users`:* không có dòng nào khác để khóa khi đếm một tập có thể rỗng; khóa `couple` độc quyền thì chặn cả người kia. Thứ tự `couple` → `users` khớp quy ước chung.

- **`Milestone` không lưu**: tính bằng hàm thuần từ `origin_date`, `count_type`, hôm nay (BR-EV-3/4/5). Sửa ngày gốc thì mốc tự đúng.
- Có `couple_id` dù Sự kiện là của một người, vì nó bị xóa khi `ENDED` (BR-BR-5) và người không có cặp không dùng được Sự kiện.

### 3.5. `event_reminder` (`event`, lát 6 web, lát 11 email)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `event_id` | BIGINT | NOT NULL, FK → `event` **ON DELETE CASCADE** |
| `milestone_date` | DATE | NOT NULL |
| `days_before` | TINYINT | NOT NULL (3 hoặc 1, theo cấu hình) |
| `created_at` | DATETIME(6) | NOT NULL |

**UNIQUE(`event_id`, `milestone_date`, `days_before`)**: mỗi bộ chỉ nhắc một lần (BR-EV-9), nên job chạy lại vẫn an toàn (§7.3).

Cơ chế job (chốt ở lát 6):
- Job chạy mỗi ngày lúc `event.reminder-time` giờ `app.timezone` (`CronTrigger` dựng từ cấu hình). Quét theo lô id các sự kiện của cặp `ACTIVE` (BR-BR-2), ngoài transaction, tính trong bộ nhớ xem sự kiện nào có vẻ tới D-3/D-1; chỉ những sự kiện đó mới mở transaction.
- **Mỗi lượt nhắc là một transaction riêng** (`READ_COMMITTED`):
  1. `CoupleApi.lockForWrite(chủ)`: khóa chia sẻ dòng `couple`; cặp vừa `PAUSED` thì bỏ qua lượt đó, khôi phục rồi cũng không nhắc bù.
  2. Khóa dòng `event` (`FOR UPDATE`) và tính lại mốc từ dòng mới nhất: người dùng có thể vừa sửa ngày gốc hoặc xóa sự kiện.
  3. Đã có `event_reminder` cho bộ đó thì thôi.
  4. Chèn `event_reminder`, rồi `NotificationApi.notify` (cùng transaction, `MANDATORY`).
- *Vì sao một transaction cho mỗi lượt:* một lượt lỗi chỉ rollback chính nó. Gộp cả đợt thì một lỗi làm mất mọi lượt cùng đợt, và vì không nhắc bù nên mất hẳn.
- *Vì sao khóa dòng `event` thay vì bắt lỗi UNIQUE:* hai lần chạy job (hoặc job và thao tác sửa/xóa) xếp hàng trên dòng `event`; lần sau đọc `READ_COMMITTED` nên thấy lượt nhắc lần trước đã ghi, không có lỗi nào phải bắt. UNIQUE vẫn là hàng rào cuối (job ghi log `warn` nếu gặp). Bản thiết kế đầu ghi "bắt lỗi UNIQUE ở ngoài transaction"; cách này gọn hơn vì không dựa vào exception.
- *Vì sao không dùng `INSERT … ON DUPLICATE KEY UPDATE`:* Connector/J mặc định báo "1 dòng bị ảnh hưởng" cả khi trùng (`useAffectedRows=false`), nên không biết lượt này có mới hay không để tạo thông báo.
- Thứ tự khóa `couple` → `event` khớp các thao tác khác. (Lát 6 còn khóa đọc ngầm `users` qua khóa ngoại của `notification`; lát 9 bỏ khóa ngoại đó, xem §3.15.)
- Email (lát 11) gửi `@Async` **sau khi commit**: `NotificationService.notify` phát sự kiện `NotificationEmailRequested` trong transaction; Spring giữ nó tới lúc commit rồi mới giao cho `NotificationEmailListener` (`@TransactionalEventListener(AFTER_COMMIT)`) chạy trên nhóm luồng gửi mail. *Vì sao không gửi trong transaction:* SMTP chậm, có thể treo tới hết timeout, trong lúc đó khóa `couple` và `event` vẫn bị giữ; và nếu gửi xong mà transaction rollback, người dùng nhận email cho một lượt nhắc không được ghi. Không có bảng mới: email không được lưu, gửi lỗi thì chỉ còn thông báo trong web (SPEC §7.4).

### 3.6. `diary_entry` (`diary`, lát 5)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK |
| `author_id` | BIGINT | NOT NULL, FK → `users` |
| `content` | TEXT | NOT NULL (≤ 5.000 ký tự, kiểm tra ở Java) |
| `written_at` | DATETIME(6) | NOT NULL. Thời điểm viết: lúc viết, hoặc lúc đăng lại sau khi viết lại (BR-DI-8). Thứ tự dòng thời gian. V10 đổi tên từ `created_at` |
| `publish_at` | DATETIME(6) | NULL. Thời điểm công khai (V10): `NULL` ⇔ `DRAFT`. Viết / đăng lại: `written_at + diary.edit-window`; đăng ngay: lúc bấm (BR-DI-7); lưu nháp từ ô viết: `NULL` ngay từ đầu (BR-DI-8) |
| `updated_at` | DATETIME(6) | NOT NULL. Lần thay đổi gần nhất (viết, sửa, đăng ngay, viết lại, đăng lại) |

Index (lát 5):
- `idx_diary_entry_couple_id (couple_id)`, `idx_diary_entry_author_id (author_id)`: index riêng cho hai khóa ngoại, khai báo trước (luật `persistence.md`).
- `idx_diary_entry_timeline (couple_id, written_at, id)`: dòng thời gian mới nhất trước, phân trang con trỏ (BR-DI-6). MySQL giữ index khi V10 đổi tên cột. Khu "Đang viết" (`author_id = :me AND publish_at IS NULL`) đi qua `idx_diary_entry_author_id`: mỗi người chỉ có vài trang đang viết, không cần index riêng.

- **Không có cột `status`**, chỉ một mốc `publish_at`: `DRAFT` ⇔ `publish_at IS NULL`; `EDITABLE` ⇔ `now < publish_at`; `PUBLISHED` ⇔ `publish_at <= now` (SPEC §4.3). Hết 5 phút vẫn không cần job: mốc đã ghi sẵn lúc viết. Đăng ngay chỉ kéo mốc về lúc bấm, viết lại xóa mốc, đăng lại đặt mốc mới. *Vì sao lưu mốc chứ không suy ra từ `created_at + 5 phút` như trước:* đăng ngay và viết lại làm thời điểm công khai không còn là một hàm của lúc viết. Cấu hình `diary.edit-window` đổi thì chỉ áp dụng cho trang viết / đăng lại sau đó. V10 điền `publish_at = created_at + 5 phút` cho các dòng có sẵn (giá trị mặc định của cấu hình).
- Trang đã đăng ngay có `publish_at = updated_at` (đăng ngay đặt cả hai bằng lúc bấm); trang hết 5 phút thì `updated_at < publish_at`, vì mọi thay đổi đều xảy ra khi trang chưa `PUBLISHED`. Nhờ vậy thông báo từ chối nói đúng lý do mà không cần thêm cột (BR-DI-3).
- Dòng thời gian của một người: `couple_id = :c AND publish_at IS NOT NULL AND (author_id = :me OR publish_at <= :now)`: trang của mình khi `EDITABLE` hoặc `PUBLISHED`, trang của người kia chỉ khi đã `PUBLISHED`; trang `DRAFT` ở khu "Đang viết" riêng (BR-DI-8).
- Viết và lưu nháp từ ô viết đi qua `CoupleApi.lockForWrite` (khóa chia sẻ dòng `couple`) rồi mới chèn.
- **Sửa / thu hồi / đăng ngay / viết lại / đăng lại (lát 5)**, `@Transactional(isolation = READ_COMMITTED)`:
  1. `CoupleApi.lockForWrite`: `PAUSED` thì từ chối, kể cả trang còn `EDITABLE` hoặc `DRAFT` (BR-BR-2).
  2. Khóa dòng nhật ký `SELECT … FOR UPDATE` (`id`, `couple_id`).
  3. Tính trạng thái tại `max(now, updated_at)`, với `now` đọc lúc nhận yêu cầu. Kiểm tra người viết, trạng thái chưa `PUBLISHED` (đăng ngay thì `PUBLISHED` là thành công luôn), rồi (trừ đăng ngay) **chưa có `saved_item` nào trỏ tới trang này**.
  4. Đổi entity vừa đọc dưới khóa (dirty checking) hoặc xóa. `updated_at` = mốc ở bước 3.

  *Vì sao `max(now, updated_at)`:* trước đây mốc công khai cố định từ lúc viết, nên xét theo giờ nhận yêu cầu luôn đúng. Giờ đăng ngay có thể đổi mốc: một yêu cầu sửa nhận lúc 10:00:01 mà phải chờ sau lần bấm đăng ngay lúc 10:00:02 (tab khác) vẫn thấy `now < publish_at` và sẽ sửa một trang người kia đã đọc được. Không cho thao tác nào được xét ở thời điểm sớm hơn lần thay đổi gần nhất đóng được lỗ này, mà biên 5 phút vẫn xét theo giờ nhận yêu cầu (hết 5 phút không đổi `updated_at`).

  *Vì sao khóa dòng chứ không chỉ `UPDATE … WHERE publish_at > :now`:* lưu (§3.12) cần đọc nội dung rồi chép sang bảng khác, nên hai bên phải xếp hàng trên cùng một dòng. Sửa/thu hồi giữ khóa ghi (X), lưu giữ khóa đọc (S) tới lúc commit. Nếu lưu tới trước thì sửa chờ, rồi thấy đã có bản lưu và bị từ chối. Nếu sửa tới trước thì lưu chờ, rồi chép đúng nội dung mới (hoặc thấy dòng đã mất). Tình huống này chỉ xảy ra đúng lúc hết 5 phút: yêu cầu sửa nhận lúc 4:59,999 còn hợp lệ, yêu cầu lưu nhận lúc 5:00 cũng hợp lệ.

  *Vì sao `READ_COMMITTED`:* `CoupleApi` đọc `users` bằng một `SELECT` thường trước khi khóa. Ở `REPEATABLE READ`, lệnh đó chốt snapshot của transaction, nên bước 3 (một `SELECT` thường trên `saved_item`) có thể không thấy bản lưu vừa commit trong lúc sửa đang chờ khóa. Ở `READ_COMMITTED`, mỗi lệnh đọc thấy bản commit mới nhất.
- **Thứ tự khóa của lát 5:** `couple` (chia sẻ) → `diary_entry` → `saved_item`. Các khóa ngầm qua khóa ngoại khi chèn (đọc trên `couple`, `users`) không đi ngược thứ tự này, vì không thao tác nào của lát giữ khóa ghi trên `users` hay `couple`.

### 3.7. `status` (`status`, lát 4)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `user_id` | BIGINT | **PK**, FK → `users` |
| `couple_id` | BIGINT | NOT NULL, FK |
| `content` | VARCHAR(60) | NOT NULL (BR-ST-1) |
| `set_at` | DATETIME(6) | NOT NULL. Hết hạn ⇔ `set_at + status.ttl ≤ now` (suy ra) |

Index: `idx_status_couple_id (couple_id)` (index cho FK, cũng dùng khi đọc và khi xóa theo cặp lúc `ENDED`).

- **Khóa chính là `user_id`**: mỗi người có tối đa một Status (BR-ST-3, không lịch sử). Đặt Status mới là upsert **một câu lệnh** `INSERT … VALUES (…) AS new ON DUPLICATE KEY UPDATE couple_id = new.couple_id, content = new.content, set_at = new.set_at` (cú pháp alias của MySQL 8.0.19+, thay `VALUES()` đã bị bỏ); xóa là `DELETE`. Không "tìm rồi lưu" bằng JPA: hai request đặt Status lần đầu cùng lúc sẽ cùng chèn và một bên lỗi trùng khóa.
- **Mọi truy vấn đọc lọc `couple_id = :cặp hiện tại`** và `set_at > :now − ttl`. Lớp phòng thủ thứ hai: nếu việc xóa Status lúc `ENDED` bị sót, Status của cặp cũ vẫn không lộ sang cặp mới.
- Status hết hạn không cần job xóa: truy vấn chỉ trả Status chưa hết hạn. Dòng cũ bị ghi đè lần sau hoặc bị xóa khi `ENDED`.
- `VARCHAR(60)` đếm theo ký tự (code point), khớp `status.max-length`; tăng cấu hình này thì phải thêm migration (có test kiểm tra).
- Đặt/xóa đi qua `CoupleApi.lockForWrite` (khóa chia sẻ dòng `couple`, xem §7): thứ tự khóa `couple` → `status`.
- `status` là từ khóa **không dành riêng** của MySQL, nên dùng làm tên bảng mà không cần dấu nháy.

### 3.8. `star_wallet` (`star`, lát 7)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK |
| `user_id` | BIGINT | NOT NULL, FK → `users` |
| `balance` | INT | NOT NULL DEFAULT 0, **CHECK ≥ 0** |
| `total_received` | INT | NOT NULL DEFAULT 0, CHECK ≥ 0 |

**UNIQUE(`couple_id`, `user_id`)**.

- **Ví thuộc về (cặp, người)**, không thuộc người: cặp mới bắt đầu với ví trống (BR-BR-6), và ví bị xóa khi `ENDED` (BR-BR-5).
- **Ví tạo ở lượt nhận sao đầu tiên** (quyết định 05/12/2026), không tạo lúc ghép đôi: người chưa có dòng có ví 0 sao. Tạo lúc ghép đôi thì `pairing` phải gọi `star` trong transaction "đồng ý", tạo phụ thuộc vòng giữa hai module, và cần migration bù ví cho các cặp đã có.
- **Cộng sao** bằng một câu upsert nguyên tử (`StarWalletRepository.credit`): `INSERT … VALUES (:c, :u, :n, :n) AS new ON DUPLICATE KEY UPDATE balance = star_wallet.balance + new.balance, total_received = star_wallet.total_received + new.total_received`. Câu lệnh lấy thẳng khóa ghi trên dòng (hoặc chèn mới), nên hai lượt cộng cùng lúc chỉ xếp hàng, không mất sao. Dòng cũ phải ghi rõ tên bảng (`star_wallet.balance`) vì bí danh `new` có cùng tên cột.
- **Trừ sao** (mở Bí mật, lát 8): `UPDATE … SET balance = balance - :price WHERE couple_id = ? AND user_id = ? AND balance >= :price`; 0 dòng (kể cả khi chưa có ví) = không đủ sao. `CHECK ≥ 0` là hàng rào cuối: nếu code có lỗi thì CSDL báo lỗi chứ không để số dư âm.
- `balance`, `total_received` không nằm trong index nào, nên cộng/trừ không làm InnoDB kiểm tra lại khóa ngoại.

### 3.9. `star_gift` (`star`, lát 7)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK |
| `giver_id`, `receiver_id` | BIGINT | NOT NULL, FK → `users`; CHECK khác nhau |
| `amount` | INT | NOT NULL, CHECK ≥ 1 (BR-SG-1) |
| `message` | VARCHAR(200) | NOT NULL |
| `created_at` | DATETIME(6) | NOT NULL |

Index (ngoài index riêng cho từng khóa ngoại):
- `idx_star_gift_couple_receiver_created (couple_id, receiver_id, created_at)`: lịch sử nhận (BR-SG-5), phân trang con trỏ `(created_at, id)` giảm dần.
- `idx_star_gift_couple_giver_created (couple_id, giver_id, created_at)`: lịch sử tặng (BR-SG-7).

Dòng không bao giờ bị sửa hay xóa trong khi cặp còn (BR-SG-4).

### 3.10. `daily_quota`: bộ đếm theo ngày dùng chung (`common`, lát 3)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `user_id` | BIGINT | NOT NULL, FK → `users` |
| `quota_type` | VARCHAR(20) | NOT NULL, CHECK ∈ {`PAIR_REQUEST`,`PAIR_CODE_CHANGE`,`STAR_GIFT`} |
| `quota_date` | DATE | NOT NULL, ngày lịch `Asia/Ho_Chi_Minh` |
| `used` | INT | NOT NULL DEFAULT 0, CHECK ≥ 0 |

**UNIQUE(`user_id`, `quota_type`, `quota_date`)**.

- Ba giới hạn "mỗi ngày" (BR-PR-6, BR-PC-3, BR-SG-2) dùng **một** cơ chế:
  1. `INSERT INTO daily_quota (…) VALUES (:u, :t, :d, 0) ON DUPLICATE KEY UPDATE used = used`: bảo đảm có dòng của hôm nay.
  2. `UPDATE … SET used = used + :n WHERE … AND used + :n <= :limit`.
  3. `0` dòng thì vượt giới hạn (429).

  UPDATE luôn đọc bản mới nhất và khóa dòng, nên hai lượt tặng cùng lúc không thể cùng lọt (§7.2). Giới hạn (`:limit`) do nơi gọi truyền vào từ `@ConfigurationProperties`, nên bảng chỉ là cơ chế, không chứa luật.
- **Vì sao không dùng `INSERT IGNORE`:**
  - *Deadlock.* Khi chèn trùng khóa, InnoDB đặt khóa **đọc (S)** lên dòng đã có. Hai lượt tặng cùng lúc thì cả hai cùng giữ khóa S, rồi cùng xin khóa **ghi (X)** để UPDATE, nên chờ nhau. InnoDB giết một bên và lượt tặng hợp lệ đó nhận lỗi 500. `ON DUPLICATE KEY UPDATE` lấy thẳng khóa X, nên các bên chỉ xếp hàng.
  - *Nuốt lỗi.* `IGNORE` biến cả lỗi CHECK, FK, NOT NULL thành cảnh báo. Một lỗi code (sai `quota_type`) sẽ thành 429 giả thay vì lỗi rõ ràng.
- Đếm sao bằng bảng riêng chứ không `SUM(star_gift.amount)`, vì hai transaction cùng tính SUM sẽ cùng thấy "còn đủ" (đọc snapshot). Số sao còn tặng hôm nay = `limit − used` (BR-SG-7).
- **Bẫy rollback (BR-PR-6):** lần gửi lời mời **thất bại** vẫn phải được đếm. Nếu tăng bộ đếm trong cùng transaction với nghiệp vụ, exception của BR-PR-4 sẽ rollback luôn phần đã đếm, và kẻ dò mã được dò vô hạn. Vì vậy bước tiêu quota của `PAIR_REQUEST` chạy trong **transaction riêng, trước** transaction gửi lời mời. Ngược lại, `PAIR_CODE_CHANGE` và `STAR_GIFT` chỉ đếm khi thành công, nên nằm chung transaction để rollback cùng nhau.
- Dòng của những ngày đã qua không còn dùng tới. Có thể dọn định kỳ, nhưng không bắt buộc.
- **Cài đặt (lát 3):** `common.quota.DailyQuota`, hai câu lệnh viết bằng `JdbcClient`, không có entity. Lớp này **không** `@Transactional`: nó tham gia transaction của nơi gọi, nên nơi gọi quyết định đếm chung (đổi mã, tặng sao) hay riêng transaction (gửi lời mời).

### 3.11. `secret` (`secret`, lát 8)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK |
| `author_id` | BIGINT | NOT NULL, FK → `users` |
| `title` | VARCHAR(100) | NULL. Tiêu đề chỉ có khoảng trắng thì lưu NULL (BR-SC-14) |
| `content` | TEXT | NOT NULL (≤ 10.000 ký tự) |
| `status` | VARCHAR(10) | NOT NULL, CHECK ∈ {`PRIVATE`,`SEALED`,`OPENED`} |
| `price` | INT | CHECK `price >= 1`. **CHECK `(status = 'PRIVATE') = (price IS NULL)`**: rút lại thì xóa giá (BR-SC-5) |
| `created_at`, `updated_at` | DATETIME(6) | NOT NULL. `created_at` = lúc viết: thứ tự danh sách của người viết, và "thời điểm viết" của bản lưu / `Archive` |
| `sealed_at` | DATETIME(6) | Lúc đặt giá. CHECK `(status = 'PRIVATE') = (sealed_at IS NULL)`: rút lại thì xóa, đặt giá lại thì có mốc mới; đổi giá giữ nguyên. Thứ tự danh sách của người đọc (lát 8, quyết định 06/12/2026) |
| `opened_at` | DATETIME(6) | CHECK `(status = 'OPENED') = (opened_at IS NOT NULL)` (BR-SC-7) |

Index (lát 8):
- `idx_secret_couple_id`, `idx_secret_author_id`: index riêng cho hai khóa ngoại, khai báo trước.
- `idx_secret_own_list (couple_id, author_id, created_at, id)`: Bí mật của mình, mới viết trước, phân trang con trỏ.
- `idx_secret_partner_list (couple_id, author_id, sealed_at, id)`: Bí mật của người kia mà mình thấy được, mới đặt giá trước. Điều kiện `sealed_at IS NOT NULL` thay cho `status IN ('SEALED','OPENED')`, nên **`status` không nằm trong index nào** (cột đổi ở mọi chuyển trạng thái; bản thiết kế đầu có index `(couple_id, author_id, status)`, đã bỏ).

- Trần giá (`limits.secret-max-price`) **không** đặt trong CHECK, vì nó là cấu hình đổi được mà không cần migration. Với `OPENED`, `price` là số sao đã trả.
- Người đọc chỉ thấy: `author_id = partner AND sealed_at IS NOT NULL` (tức `SEALED`/`OPENED`). Bí mật `PRIVATE` của người kia không có trong mọi truy vấn của mình, nên trả 404 (BR-SC-1, §7.1). `content` của `SEALED` không bao giờ đưa vào DTO của người đọc (DTO riêng cho từng góc nhìn).
- **Mọi thao tác đổi Bí mật** (sửa, đặt/đổi giá, rút lại, mở, xóa), `READ_COMMITTED`: `CoupleApi.lockForWrite` → `SELECT … FOR UPDATE` dòng `secret` → kiểm tra người gọi, trạng thái, giá trên dòng đã khóa → ghi. Mở thêm bước khóa dòng `star_wallet` của người đọc (`SELECT balance … FOR UPDATE`) rồi trừ bằng `UPDATE … WHERE balance >= :price`. Thứ tự khóa: `couple` → `secret` → `star_wallet` → `saved_item`. Bản đầu định mở bằng `UPDATE secret … WHERE status = 'SEALED' AND price = :seenPrice`; lát 8 đổi sang khóa dòng rồi kiểm tra trong Java: cùng an toàn, nhưng biết đúng lý do từ chối (giá vừa đổi / bị rút lại / đã mở) để thông báo nói đúng trường hợp. Mở lại Bí mật đã `OPENED` trả về luôn, không trừ sao.
- Xóa là **xóa hẳn**, ở mọi trạng thái (BR-SC-12/13). Bản người đọc đã lưu nằm trong `saved_item` nên không bị ảnh hưởng. Lưu khóa đọc (`FOR SHARE`) dòng `secret`, xóa khóa ghi, nên hai bên xếp hàng (§7.2 bổ sung).

### 3.12. `saved_item` (`saved`, lát 5 cho nhật ký, lát 8 cho Bí mật)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `couple_id` | BIGINT | NOT NULL, FK (để dọn và đưa vào Archive khi `ENDED`) |
| `owner_id` | BIGINT | NOT NULL, FK → `users`: người lưu (người đọc) |
| `source_type` | VARCHAR(12) | NOT NULL, CHECK ∈ {`DIARY_ENTRY`,`SECRET`} |
| `source_id` | BIGINT | NOT NULL, **không có FK**: bản gốc có thể bị xóa |
| `author_id` | BIGINT | NOT NULL, FK → `users`. Hiển thị **tên hiện tại** |
| `title` | VARCHAR(100) | NULL (nhật ký không có tiêu đề) |
| `content` | TEXT | NOT NULL, bản sao |
| `written_at` | DATETIME(6) | NOT NULL, thời điểm viết bản gốc |
| `saved_at` | DATETIME(6) | NOT NULL |

**UNIQUE `uk_saved_item_owner_source (owner_id, source_type, source_id)`**: mỗi mục chỉ lưu một lần (BR-SV-2). Ràng buộc này cũng là index để biết "mục này mình đã lưu chưa" khi hiển thị danh sách, và để sửa/thu hồi nhật ký kiểm tra "người kia đã lưu trang này chưa" (§3.6). Lưu trùng (kể cả hai lần lưu cùng lúc) bị ràng buộc chặn; `ConstraintErrorMapping` của `saved` đổi lỗi đó thành `409 ALREADY_SAVED`.

Index khác (lát 5):
- `idx_saved_item_owner_id`, `idx_saved_item_couple_id`, `idx_saved_item_author_id`: index riêng cho ba khóa ngoại, khai báo trước.
- `idx_saved_item_list (owner_id, couple_id, saved_at, id)`: trang Đã lưu, mới lưu gần nhất trước, phân trang con trỏ.

`CHECK source_type IN ('DIARY_ENTRY','SECRET')` tạo sẵn ở lát 5 để lát 8 không phải thêm migration.

- **Bản sao, không tham chiếu** (BR-SV-1): nội dung lúc lưu đã đóng băng (`PUBLISHED`/`OPENED`), nên bản sao luôn khớp bản gốc. Bản gốc bị xóa thì bản sao vẫn còn.
- `source_id` không có FK vì nó trỏ tới một trong hai bảng (polymorphic) và bản gốc có thể biến mất. "Bản gốc còn không" (BR-SV-3, để hỏi xác nhận trước khi bỏ lưu) tra theo `source_type` + `source_id` ở module sở hữu bản gốc.
- **Lưu (lát 5)**, một transaction:
  1. `CoupleApi.lockForSaving`: khóa chia sẻ dòng `couple` như mọi thao tác ghi, nhưng chấp nhận cả `ACTIVE` lẫn `PAUSED` (BR-BR-2, BR-SV-2). Khóa vẫn cần để lưu xếp hàng đúng với `PAUSED → ENDED` (§7.2 bổ sung, lát 10).
  2. Module sở hữu bản gốc đọc nó kèm khóa đọc (`FOR SHARE`) và kiểm tra người lưu được thấy và được lưu nó.
  3. Chèn bản sao.

  Bỏ lưu: `lockForSaving` → `DELETE … WHERE id = ? AND owner_id = :me AND couple_id = :c`; `0` dòng thì 404.
- **Ranh giới module:** `saved` không biết bảng `diary_entry`/`secret`. `saved.api` khai báo `SavableSource` (khóa bản gốc để chép, tra bản gốc còn không); `diary` (lát 5) và `secret` (lát 8) cài đặt nó. `diary` hỏi `saved.api.SavedApi` "trang này đã được lưu chưa". Nhờ vậy phụ thuộc chỉ đi một chiều `diary → saved.api`, không vòng.
- Lưu đúng lúc người viết sửa/thu hồi trang nhật ký (§7.2, lát 5): xem §3.6. Lưu đúng lúc người viết xóa Bí mật (§7.2 bổ sung, lát 8): cùng cách, khóa đọc dòng `secret` rồi mới chèn bản sao (§3.11). Chỉ lưu được Bí mật `OPENED` của người kia; còn `SEALED` thì `SECRET_NOT_OPENED`.

### 3.13. `archive` (`breakup`, lát 10)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `owner_id` | BIGINT | NOT NULL, FK → `users` |
| `couple_id` | BIGINT | NOT NULL, FK → `couple` (đã `ENDED`) |
| `partner_id` | BIGINT | NOT NULL, FK → `users`. Hiển thị tên hiện tại |
| `started_at` | DATETIME(6) | NOT NULL, chép từ `couple.created_at` |
| `ended_at` | DATETIME(6) | NOT NULL |

- **UNIQUE(`couple_id`, `owner_id`)**: mỗi người một Archive cho mỗi lần `ENDED` (BR-BR-7). Job chạy lại không tạo bản thứ hai (§7.3).
- Index (V17): `idx_archive_couple_id`, `idx_archive_owner_id`, `idx_archive_partner_id` cho ba khóa ngoại; `idx_archive_list (owner_id, ended_at, id)` cho danh sách kết thúc gần nhất trước, phân trang con trỏ.
- Không có quyền ghi nào trên Archive: API chỉ có GET.

### 3.14. `archive_item` (`breakup`, lát 10)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `archive_id` | BIGINT | NOT NULL, FK → `archive` |
| `item_type` | VARCHAR(12) | CHECK ∈ {`DIARY_ENTRY`,`SECRET`} |
| `origin` | VARCHAR(5) | CHECK ∈ {`OWN`,`SAVED`}: bài của mình, hoặc bài của người kia mà mình đã lưu |
| `author_id` | BIGINT | NOT NULL, FK → `users` |
| `title` | VARCHAR(100) | NULL |
| `content` | TEXT | NOT NULL |
| `state` | VARCHAR(10) | NOT NULL. Trạng thái bản gốc lúc `ENDED`: nhật ký ∈ {`DRAFT`,`PUBLISHED`}, Bí mật ∈ {`PRIVATE`,`SEALED`,`OPENED`} (CHECK theo `item_type`). Lát 10 thay cột `secret_status` của bản đầu: kho có cả trang nhật ký chưa từng đăng (BR-BR-4 "mọi trạng thái"), giao diện cần biết để ghi "nháp" |
| `written_at` | DATETIME(6) | NOT NULL |

Index (V17): `idx_archive_item_archive_id`, `idx_archive_item_author_id` cho khóa ngoại; `idx_archive_item_tab (archive_id, item_type, written_at, id)` cho một tab, cũ trước, phân trang con trỏ.

**Vì sao sao chép thay vì tham chiếu** (đã chốt với người phát triển): sau `ENDED`, các bảng đang dùng chỉ còn dữ liệu của cặp còn hiệu lực. Không truy vấn nhật ký/Bí mật nào phải nhớ loại cặp `ENDED`, và không có đường nào để dữ liệu cũ lộ qua API hiện tại. Archive tự đứng một mình nên chỉ đọc là điều hiển nhiên. Cái giá phải trả là chép nội dung một lần, không đáng kể ở quy mô đồ án.

### 3.15. `notification` (`notification`; bảng và phần ghi làm sớm ở lát 6 cho nhắc Sự kiện, danh sách/đọc ở lát 9)

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `user_id` | BIGINT | NOT NULL, trỏ tới `users` nhưng **không có khóa ngoại** (bỏ ở lát 9, V16, lý do bên dưới) |
| `type` | VARCHAR(40) | NOT NULL, **không CHECK**: thêm loại mới chỉ cần thêm hằng enum |
| `content` | VARCHAR(500) | NOT NULL, câu tiếng Việt tạo sẵn lúc phát sinh |
| `created_at` | DATETIME(6) | NOT NULL |
| `read_at` | DATETIME(6) | NULL nghĩa là chưa đọc |

Index (lát 9, V16):
- `idx_notification_user_created (user_id, created_at, id)`: danh sách mới nhất trước, con trỏ `(created_at, id)`.
- `idx_notification_user_read (user_id, read_at)`: đếm chưa đọc, hỏi lại mỗi `notification.poll-interval` (BR-NT-5).
- `idx_notification_user_id (user_id)` của lát 6 chỉ để đỡ khóa ngoại, nên bỏ cùng khóa ngoại.

**Vì sao bỏ khóa ngoại `fk_notification_user` (lát 9):** chèn một dòng con thì InnoDB khóa đọc dòng cha. Lúc "đồng ý" (BR-PR-10), thông báo "đã bị hủy" cho người gửi thứ ba được chèn **sau** khi đã khóa các dòng `pair_request`, nên phải chờ trên dòng `users` của người đó: ngược thứ tự khóa của ghép đôi (`users` → `pair_request`, §3.2). Hai lượt đồng ý cùng lúc, lượt nào cũng hủy lời mời của người kia, có thể chờ nhau theo vòng. `user_id` luôn do server lấy từ một người dùng đang tồn tại, và tài khoản không bao giờ bị xóa (SPEC §9), nên khóa ngoại không chặn được lỗi thật nào. Job `ENDED` ở lát 10 (thông báo cho cả hai người) cũng không phải tính tới khóa ngầm này.

**Đánh dấu đã đọc** là một câu `UPDATE … SET read_at = now WHERE … AND read_at IS NULL`, không khóa trước: InnoDB tự khóa dòng trong lúc cập nhật, điều kiện `read_at IS NULL` giữ lần đọc đầu tiên. "Đã đọc hết" nhận `upToId` (id **lớn nhất** trong các thông báo đang hiện, không phải id của dòng đầu: danh sách xếp theo `created_at`, mà hai transaction có thể ghi `created_at` ngược thứ tự id) và chỉ cập nhật `id <= upToId`, nên thông báo tới đúng lúc bấm vẫn chưa đọc. Câu này chạy ở `READ_COMMITTED`: ở REPEATABLE READ, InnoDB khóa cả khoảng trống của đoạn index vừa quét, làm transaction ghép đôi đang chèn thông báo cho người này phải chờ.

- Tạo thông báo chỉ qua `NotificationApi.notify`, `propagation = MANDATORY`: thông báo luôn commit/rollback cùng thay đổi gây ra nó.

- **Không có `couple_id` và không trỏ tới dữ liệu gốc** (BR-NT-4): thông báo thuộc về người dùng, còn lại sau `ENDED`, đọc được dù bản gốc đã bị xóa.
- Không cần khóa chống trùng riêng. Thông báo do job tạo chỉ được tạo bởi bên **thắng** UPDATE có điều kiện (hết hạn, `ENDED`) hoặc chèn được `event_reminder`, nên job chạy lại cũng không tạo trùng (§7.3).

### 3.16. `remember_me_token` (`auth`, lát 2) và đồng thời của tài khoản

| Cột | Kiểu | Ràng buộc / ghi chú |
|---|---|---|
| `id` | BIGINT | PK |
| `user_id` | BIGINT | NOT NULL, FK → `users`. Index `idx_remember_me_token_user` |
| `series` | CHAR(43) `ascii_bin` | NOT NULL, **UNIQUE**. 32 byte ngẫu nhiên (base64url), cố định suốt đời token, xác định "thiết bị" |
| `token_hash` | CHAR(64) `ascii_bin` | NOT NULL. SHA-256 (hex) của token hiện tại |
| `previous_token_hash` | CHAR(64) `ascii_bin` | NULL. Token ngay trước lần xoay gần nhất, cho cửa sổ ân hạn |
| `rotated_at` | DATETIME(6) | NULL. Lúc xoay gần nhất. CHECK `ck_remember_me_token_rotation`: `previous_token_hash` và `rotated_at` cùng NULL hoặc cùng có |
| `expires_at` | DATETIME(6) | NOT NULL. `lần dùng cuối + auth.remember-me.duration` |
| `created_at` | DATETIME(6) | NOT NULL |

- Cookie `LOVESECRET_REMEMBER` (HttpOnly, SameSite=Lax) chứa `series:token`. CSDL chỉ giữ **băm**: lộ CSDL không đăng nhập được. Token 256 bit ngẫu nhiên nên SHA-256 là đủ (BCrypt chỉ cần cho mật khẩu do người đặt, dễ đoán).
- **Thứ tự khóa: dòng `users` trước, rồi mới tới dòng token**, ở mọi thao tác: đổi mật khẩu, phát token (`issue`), tự đăng nhập lại (`autoLogin`, kể cả nhánh phát hiện đánh cắp). Nhờ vậy các thao tác này chỉ xếp hàng, không bao giờ deadlock.
- **Phát token kiểm tra lại version:** đăng nhập gồm hai transaction (kiểm tra mật khẩu, rồi phát token). `issue` khóa dòng `users` và chỉ phát token nếu `credentials_version` vẫn bằng giá trị lúc kiểm tra mật khẩu. Nếu không, một lần đổi mật khẩu chen vào giữa sẽ xóa hết token, rồi token mới vẫn được tạo sau đó và sống sót.
- **Xoay mỗi lần dùng** bằng UPDATE có điều kiện: `… SET token_hash = H(mới), previous_token_hash = H(cũ), rotated_at = :now, expires_at = :now + duration WHERE series = ? AND token_hash = H(cũ) AND expires_at > :now`.

**Các tình huống đồng thời của lát 2:**

| Tình huống | Không có hàng rào thì | Cơ chế |
|---|---|---|
| Hai người đăng ký cùng email | Cả hai `existsByEmail` (đọc snapshot) thấy chưa có, cả hai chèn | `UNIQUE(email)`: INSERT thứ hai chờ khóa của INSERT đầu, rồi nhận lỗi trùng. `GlobalExceptionHandler` (ngoài transaction, tránh bẫy rollback-only) tra `ConstraintErrorMapping` → `409 EMAIL_TAKEN` + `fields.email`. `existsByEmail` chỉ để báo sớm |
| Trùng `pair_code` khi đăng ký | Lỗi 500 | Mỗi lần thử là một transaction mới (`TransactionTemplate`), trùng thì sinh mã khác, tối đa 3 lần |
| Nhiều lần đăng nhập sai song song | Hai transaction cùng đọc `count = 3`, cùng ghi `4`: mất lần đếm, kẻ dò thử quá 5 lần | `SELECT … FOR UPDATE` theo email **là lệnh đọc đầu tiên**, `READ_COMMITTED` (không gap lock khi email không tồn tại). Kết quả trả về dạng `LoginOutcome` để lần sai được commit; ném exception thì rollback mất lần đếm |
| Đổi tên đúng lúc có lần đăng nhập sai | Đổi tên ghi lại `failed_login_count` cũ | Luật "ghi `users` thì khóa dòng trước" (§3.1) |
| Hai tab cùng đổi mật khẩu | Cả hai thấy mật khẩu cũ đúng, lần ghi sau thắng âm thầm | Khóa dòng: lần thứ hai đọc hash mới → `CURRENT_PASSWORD_INCORRECT` |
| Đổi mật khẩu đúng lúc kẻ gian đăng nhập bằng mật khẩu cũ | Nếu hủy phiên bằng danh sách phiên: phiên vừa tạo chưa kịp vào danh sách nên sống sót. Nếu có "ghi nhớ": token được phát **sau** lần đổi mật khẩu thì sống sót 30 ngày | `credentials_version` đọc/tăng dưới khóa dòng `users`; phiên mang số cũ bị hủy ở request kế tiếp. Token chỉ được phát nếu version chưa đổi (khóa `users` trước). Chỉ hai kết cục: đăng nhập trước rồi bị hủy cả phiên lẫn token, hoặc mật khẩu cũ đã sai |
| Hai tab dùng cùng token ghi nhớ | Tab thứ hai thấy token không khớp, tưởng bị đánh cắp, đăng xuất người dùng | UPDATE có điều kiện: tab thứ hai được 0 dòng, nhưng token của nó khớp `previous_token_hash` trong cửa sổ ân hạn → vẫn đăng nhập, không xoay thêm |
| Token ghi nhớ bị đánh cắp | Kẻ gian dùng mãi | Token cũ được dùng lại sau cửa sổ ân hạn → xóa mọi token của người dùng + tăng `credentials_version` |
| Phát hiện đánh cắp đúng lúc đổi mật khẩu / phát token đúng lúc đổi mật khẩu | Hai bên khóa `users` và token theo thứ tự ngược nhau: deadlock, một bên nhận 500 | Mọi thao tác khóa `users` trước (xem trên) |
| Đăng xuất / đổi mật khẩu đúng lúc token đang xoay | Còn sót phiên hợp lệ với mật khẩu cũ | Cùng chạm một dòng nên xếp hàng; xóa trước thì xoay được 0 dòng (cookie vô hiệu, không coi là đánh cắp); xoay trước thì phiên mới mang `credentials_version` cũ và bị hủy |

**Rủi ro đã chấp nhận:** nếu trình duyệt mất response đúng lúc token vừa được xoay (mất mạng, đóng tab), nó vẫn giữ token cũ. Quá cửa sổ ân hạn, lần dùng token cũ đó bị coi là đánh cắp: mọi phiên và mọi thiết bị của người dùng bị đăng xuất, phải đăng nhập lại. Đây là giới hạn cố hữu của remember-me xoay vòng; đổi lại, token bị đánh cắp được phát hiện.

## 4. Dữ liệu suy ra, không lưu

| Khái niệm | Suy ra từ |
|---|---|
| `Milestone` | `event.origin_date`, `count_type`, hôm nay (HCM) |
| Trang nhật ký `DRAFT` / `EDITABLE` / `PUBLISHED` | `diary_entry.publish_at` (`NULL`, sau `now`, không sau `now`) |
| Status còn hiệu lực | `status.set_at + status.ttl > now` |
| Lời mời đã hết hạn (trước khi job chốt) | `pair_request.created_at + pair.request.ttl ≤ now` |
| Hết thời gian khôi phục | `couple.paused_at + breakup.pause-duration ≤ now` |
| Đang bị khóa đăng nhập | `users.locked_until > now` |
| Số sao còn tặng hôm nay | `star.daily-limit − daily_quota.used` (không có dòng thì `used` = 0) |
| Người kia trong cặp | Trong `user1_id`/`user2_id`, người không phải mình |

Quy tắc chung (§7.3): kiểm tra nghiệp vụ luôn dùng các phép suy ra này; job chỉ **chốt** cột `status` cho khớp.

## 5. Vòng đời trạng thái → câu lệnh

| Chuyển trạng thái | Câu lệnh (điều kiện là hàng rào đồng thời) |
|---|---|
| `PairRequest` PENDING → ACCEPTED / DECLINED / CANCELLED | `UPDATE pair_request SET status = ?, resolved_at = :now WHERE id = ? AND status = 'PENDING' AND created_at > :cutoff` (gồm cả tự hủy hàng loạt theo BR-PR-10) |
| `PairRequest` PENDING → EXPIRED (job) | `… SET status = 'EXPIRED', resolved_at = :now WHERE id = ? AND status = 'PENDING' AND created_at <= :cutoff` |
| Tạo `Couple` | (Chốt muộn `ENDED` nếu cần, §3.1) → `READ_COMMITTED`, khóa 2 dòng `users` theo id tăng dần → chèn `couple` → gán `current_couple_id` (phải đúng 2 dòng) → hủy các lời mời PENDING khác của hai người |
| `Couple` ACTIVE → PAUSED | `UPDATE couple SET status = 'PAUSED', paused_at = :now, paused_by_id = :me WHERE id = ? AND status = 'ACTIVE'` |
| `Couple` PAUSED → ACTIVE | `… SET status = 'ACTIVE', paused_at = NULL, paused_by_id = NULL WHERE id = ? AND status = 'PAUSED' AND paused_by_id = :me AND paused_at > :cutoff` |
| `Couple` PAUSED → ENDED (job / chốt muộn) | `… SET status = 'ENDED', ended_at = paused_at + pause-duration WHERE id = ? AND status = 'PAUSED' AND paused_at <= :cutoff`, rồi chạy kịch bản §6. `ended_at` là lúc kết thúc thật, không phải lúc job chạy (lát 10) |
| `Secret` PRIVATE → SEALED | Khóa dòng (`FOR UPDATE`), kiểm tra người viết và `PRIVATE`, rồi ghi `status = 'SEALED', price = :p, sealed_at = :now` (§3.11) |
| `Secret` SEALED → PRIVATE | Khóa dòng, kiểm tra người viết và `SEALED`, rồi ghi `status = 'PRIVATE', price = NULL, sealed_at = NULL` |
| `Secret` SEALED → OPENED | Khóa dòng, kiểm tra người đọc, `SEALED`, `price = :seenPrice`; khóa dòng ví, `UPDATE star_wallet … WHERE balance >= :price`; rồi ghi `status = 'OPENED', opened_at = :now` |

Hai điều kiện `paused_at > :cutoff` (khôi phục) và `paused_at <= :cutoff` (job) loại trừ nhau, nên khôi phục đúng lúc hết hạn chỉ cho ra một kết cục (§7.2). Chi tiết cơ chế khóa: skill `concurrency-patterns`, chốt ở từng lát.

## 6. Kịch bản `ENDED` (một transaction `READ_COMMITTED` cho mỗi cặp, `breakup.service.CoupleEndingService`)

1. `UPDATE couple … status = 'ENDED'` có điều kiện (§5). Nếu `0` dòng thì dừng: đã kết thúc rồi, hoặc vừa được khôi phục. Ngay sau đó `UPDATE users SET current_couple_id = NULL WHERE current_couple_id = ?` (phải đúng 2 dòng): hai người lại tự do ghép đôi (BR-BR-6). Cả hai qua `pairing.api.CoupleLifecycleApi.markEnded`; thứ tự khóa `couple` → `users`.
2. Với mỗi người trong cặp, gom bản sao từ mọi bean `breakup.api.EndedCoupleData` (mỗi module giữ dữ liệu cặp cài đặt một bean, giống `saved.api.SavableSource`):
   - `diary`: trang có `author_id` = mình, mọi trạng thái (`OWN`; `publish_at` NULL → `DRAFT`, còn lại `PUBLISHED`);
   - `secret`: Bí mật có `author_id` = mình, mọi trạng thái (`OWN`). Bí mật mình đã xóa không còn trong bảng nên tự nhiên không có (BR-SC-12);
   - `saved`: `saved_item` có `owner_id` = mình (`SAVED`).

   Gom xong cho cả hai người rồi mới chèn `archive` + `archive_item`.
3. Gọi `deleteCoupleData` của mọi bean (BR-BR-5): `diary_entry`, `secret`, `saved_item`, `star_gift`, `star_wallet`, `status`, `event` (`event_reminder` bị xóa theo nhờ CASCADE), tất cả `WHERE couple_id = ?`. Không có khóa ngoại giữa các bảng dữ liệu nên thứ tự không quan trọng. Một test đọc `information_schema` kiểm tra mọi bảng có cột `couple_id` không còn dòng của cặp, nên module mới quên cài bean sẽ bị bắt.
4. Chèn 2 `notification` (BR-BR-8).

**Vì sao đọc qua API của từng module ở `READ_COMMITTED` thay vì `INSERT … SELECT` như bản đầu:** bước 1 giữ khóa ghi dòng `couple` tới lúc commit. Mọi thao tác ghi và lưu đều khóa chia sẻ dòng này trước (`lockForWrite` / `lockForSaving`), nên lượt lưu đang chạy phải commit xong thì bước 1 mới chạy được, còn lượt tới sau phải chờ rồi thấy `ENDED` và bị từ chối. Ở `READ_COMMITTED` mỗi câu đọc thấy bản commit mới nhất (không có snapshot cũ), nên đọc bằng projection qua API vẫn lấy đủ bài vừa lưu mà giữ được ranh giới module (`breakup` không viết SQL trên bảng của module khác). Các câu đọc/xóa này chạy trong transaction của module khác nên chỉ `flush`, không `clear` persistence context.

Chạy lại sau khi đã commit thì bước 1 trả `0` dòng, nên không có Archive hay thông báo thứ hai. UNIQUE(`couple_id`, `owner_id`) của `archive` là hàng rào thứ hai.

## 7. Hàng rào CSDL cho các tình huống đồng thời (§7.2)

| Tình huống | Cột / ràng buộc hỗ trợ |
|---|---|
| A gửi B và B gửi A cùng lúc | Khóa bi quan 2 dòng `users` theo id tăng dần, dưới `READ_COMMITTED` để kiểm tra sau khóa đọc bản mới nhất |
| Đồng ý hai lời mời cùng lúc / người gửi vừa có cặp | `users.current_couple_id` gán có điều kiện `IS NULL`, phải đủ 2 dòng |
| Đồng ý đúng lúc hủy / hết hạn | UPDATE `pair_request` có điều kiện `status = 'PENDING'` |
| Hai lượt tặng vượt giới hạn ngày | `daily_quota` UNIQUE + `UPDATE … used + n <= limit` (cùng transaction với lượt tặng) |
| Hai lượt cộng vào ví chưa có dòng | `star_wallet` UNIQUE(`couple_id`, `user_id`) + upsert nguyên tử |
| Mở hai lần / hai Bí mật với số dư chỉ đủ một | Khóa dòng `secret` (`FOR UPDATE`): lần mở thứ hai thấy `OPENED`, không trừ sao; khóa dòng `star_wallet` rồi `UPDATE … WHERE balance >= price` + `CHECK balance >= 0` (§3.11) |
| Mở đúng lúc đổi giá / rút lại / sửa / xóa | Mọi thao tác đổi Bí mật khóa X cùng dòng `secret`, kiểm tra trạng thái và giá dưới khóa; thứ tự `couple` → `secret` → `star_wallet` |
| Khôi phục đúng lúc hết 3 ngày | Hai điều kiện thời gian loại trừ nhau trên dòng `couple` |
| Sửa nhật ký đúng lúc hết 5 phút | Cửa sổ 5 phút kiểm tra theo `now` đọc lúc nhận yêu cầu, sau khi khóa dòng `diary_entry` (§3.6) |
| Sửa / thu hồi / viết lại chờ sau lần bấm đăng ngay | Trạng thái xét tại `max(now, updated_at)` dưới khóa `FOR UPDATE` (§3.6) |
| Lưu đúng lúc người viết sửa / thu hồi / viết lại trang vừa hết 5 phút | Khóa dòng `diary_entry`: sửa/thu hồi/viết lại `FOR UPDATE`, lưu `FOR SHARE`; các thao tác đó kiểm tra "chưa có `saved_item`" dưới khóa, ở `READ_COMMITTED` (§3.6). Thứ tự khóa `couple` → `diary_entry` → `saved_item` |
| Lưu hai lần cùng lúc | UNIQUE `uk_saved_item_owner_source` |
| Lưu đúng lúc xóa Bí mật / lúc `ENDED` | Khóa dòng `secret` (lưu `FOR SHARE`, xóa `FOR UPDATE`) / dòng `couple`; UNIQUE `saved_item` |
| Ghi đúng lúc chia tay; hai người cùng chia tay | Dòng `couple` làm điểm khóa: mọi thao tác ghi gọi `CoupleAccessService.lockForWrite` (`SELECT … FOR SHARE` dòng `couple`, rồi mới kiểm tra `ACTIVE`, `propagation = MANDATORY` để khóa giữ tới lúc commit); chia tay là UPDATE có điều kiện `status = 'ACTIVE'`, cần khóa ghi nên xếp hàng sau các thao tác ghi đang chạy. Thứ tự khóa: `couple` trước, bảng dữ liệu sau |
| Đổi mã đúng lúc có người gửi bằng mã cũ | Gửi lời mời khóa dòng `users` của chủ mã rồi **đọc lại `pair_code`** từ dòng đã khóa; đổi mã cũng ghi dòng đó, nên hai bên xếp hàng |
| Ghép đôi lại khi cặp cũ hết `PAUSED` mà job chưa chạy | Chốt muộn `ENDED` trong transaction riêng trước khi khóa `users` (thứ tự khóa `couple` → `users`) |
| Tạo sự kiện thứ 100 ở hai tab | Khóa dòng `users` của chủ (`FOR UPDATE`) sau khóa `couple`, rồi đếm ở `READ_COMMITTED` (§3.4) |
| Job nhắc chạy hai lần / đúng lúc sửa, xóa sự kiện / đúng lúc chia tay | Mỗi lượt khóa `couple` (chia sẻ) → `event` (`FOR UPDATE`), tính lại mốc, kiểm tra `event_reminder` ở `READ_COMMITTED`; UNIQUE `event_reminder` là hàng rào cuối (§3.5) |
| `ENDED` chạy hai lần (kể cả job và chốt muộn cùng lúc) | `UPDATE couple` có điều kiện `status = 'PAUSED' AND paused_at <= :cutoff` (bên thua nhận 0 dòng và dừng); UNIQUE `archive` |
| Hai người cùng bấm chia tay | `UPDATE … WHERE status = 'ACTIVE'` lấy thẳng khóa ghi (không khóa đọc trước); người sau nhận 0 dòng → `COUPLE_PAUSED` |

## 8. Bảng → package → lát

| Bảng | Package | Lát tạo bảng |
|---|---|---|
| `users`, `remember_me_token` | `auth` | 2 (thêm `accept_pair_requests`, `current_couple_id` ở lát 3) |
| `pair_request`, `couple` | `pairing` | 3 |
| `daily_quota` | `common` (chỉ là cơ chế đếm, luật nằm ở nơi gọi) | 3 |
| `status` | `status` | 4 |
| `diary_entry` | `diary` | 5 |
| `saved_item` | `saved` | 5 |
| `event`, `event_reminder` | `event` | 6 |
| `star_wallet`, `star_gift` | `star` | 7 (ví tạo ở lượt nhận đầu tiên) |
| `secret` | `secret` | 8 |
| `notification` | `notification` | 6 (phần ghi, cho nhắc Sự kiện); 9 (danh sách, đã đọc, bỏ khóa ngoại) |
| `archive`, `archive_item` | `breakup` | 10 |

## 9. Ma trận luật → dữ liệu

| Luật | Bảng / cột |
|---|---|
| BR-AC-1…5 | `users` (email UK, password_hash, display_name, failed_login_count, locked_until, credentials_version) |
| BR-AC-6 | `remember_me_token` (series UK, token_hash, previous_token_hash, expires_at); `users.credentials_version` |
| BR-PC-1…3 | `users.pair_code` UK; `daily_quota` `PAIR_CODE_CHANGE` |
| BR-PR-1…14 | `pair_request`; `users.current_couple_id`, `accept_pair_requests`; `daily_quota` `PAIR_REQUEST` |
| BR-EV-1…10 | `event`; `event_reminder` UK |
| BR-DI-1…8 | `diary_entry` (trạng thái suy ra từ `publish_at`) |
| BR-ST-1…3 | `status` (PK `user_id`) |
| BR-SG-1…7 | `star_gift`, `star_wallet`, `daily_quota` `STAR_GIFT` |
| BR-SC-1…14 | `secret` (CHECK giá/trạng thái), `star_wallet` |
| BR-SV-1…3 | `saved_item` UK, bản sao |
| BR-BR-1…8 | `couple` (paused_*, ended_at), `archive` UK, `archive_item`, `users.current_couple_id` |
| BR-NT-1…5 | `notification` |

## 10. Ghi chú học tập: các quyết định chính

1. **`users.current_couple_id` thay vì bảng thành viên.** Luật "một người tối đa một cặp" trở thành một UPDATE có điều kiện `IS NULL` trên đúng dòng của người đó, nên CSDL tự chặn hai cặp, kể cả khi code có lỗi. Cột này cũng giúp mỗi request tìm ra cặp của người gọi bằng một lần đọc theo khóa chính. Cái giá là dữ liệu trùng lặp (cặp đã biết ai là thành viên), nên phải gán/xóa cột trong **cùng transaction** với lúc tạo cặp hoặc kết thúc cặp.
2. **Trạng thái phụ thuộc thời gian không lưu thành cột.** Nhật ký `EDITABLE`, Status hết hạn, lời mời quá hạn đều tính từ dấu thời gian. Nếu lưu thành cột thì giữa hai lần job chạy dữ liệu sẽ sai luật; tính từ dấu thời gian thì luôn đúng ở mọi thời điểm. `pair_request` và `couple` vẫn có `status` vì có những chuyển trạng thái không do thời gian (đồng ý, khôi phục); với hai bảng này job chỉ chốt.
3. **Sao chép (`saved_item`, `archive_item`) thay vì tham chiếu.** Nội dung đã đóng băng nên bản sao không bao giờ lệch. Đổi lại, có thể xóa hẳn bản gốc và dọn sạch dữ liệu cặp đôi mà không phải giữ xóa mềm, cũng không phải thêm điều kiện lọc "chưa xóa / chưa ENDED" vào mọi truy vấn, vốn là nguồn lỗi lộ dữ liệu thường gặp.
4. **Ví theo (cặp, người), tạo ở lượt nhận sao đầu tiên.** BR-BR-5/6 nói cặp mới bắt đầu với ví trống, nên ví thuộc về cặp. Bản thiết kế đầu tạo sẵn 2 dòng lúc ghép đôi; lát 7 (quyết định 05/12/2026) đổi sang tạo ở lượt nhận đầu tiên bằng một câu upsert nguyên tử (§3.8), để `pairing` không phải gọi `star` và không cần migration bù ví. "Hai lượt cộng cùng lúc vào ví chưa có dòng" được UNIQUE(`couple_id`, `user_id`) + upsert xếp hàng (§7).
5. **Một bảng `daily_quota` cho ba giới hạn theo ngày.** Một cơ chế đếm, một cách chống tranh chấp (`INSERT … ON DUPLICATE KEY UPDATE` + UPDATE có điều kiện), viết và test một lần. Hai bài học kèm theo. Thứ nhất, `INSERT IGNORE` trông vô hại nhưng gây deadlock khi chạy song song (§3.10). Thứ hai, đếm cả lần thất bại thì phần đếm phải nằm ở transaction riêng, nếu không rollback sẽ xóa mất nó.
6. **Trạng thái suy ra phải được "chốt muộn" ở nơi dùng tới.** Lời mời quá hạn và cặp hết `PAUSED` có thể vẫn mang trạng thái cũ trong CSDL vì job chưa chạy. Mọi thao tác chạm vào chúng phải coi chúng theo trạng thái suy ra (§3.1, §5). Nếu không, đúng/sai của luật sẽ phụ thuộc vào lúc job chạy.
