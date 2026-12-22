# LoveSecret — Đặc tả chức năng cho cài đặt

> **Tài liệu này là nguồn sự thật duy nhất về chức năng của LoveSecret.**
> Khi cài đặt: làm đúng các luật nghiệp vụ (`BR-…`) và tiêu chí hoàn thành ở đây. Gặp chỗ mơ hồ hoặc mâu thuẫn → dừng lại và hỏi người phát triển, rồi cập nhật tài liệu này. Mọi chức năng nằm ngoài tài liệu đều thuộc mục **9. Ngoài phạm vi** cho đến khi được thêm vào đây.

---

## 1. Bối cảnh

**Sản phẩm.** LoveSecret là web app riêng tư cho **cặp đôi**. Hai người ghép đôi bằng mã, rồi dùng 4 chức năng: **Sự kiện** (đếm ngày, nhắc kỷ niệm — riêng tư từng người), **Nhật ký** (dòng thời gian chung, viết là vĩnh viễn), **Status** (một dòng trạng thái 24h), **Secret** (tặng sao cho điều tốt người kia làm; dùng sao để mở Bí mật của người kia). Khi chia tay có 3 ngày tạm ngưng, sau đó mỗi người còn lại một kho Kỷ niệm chỉ đọc.

**Tinh thần sản phẩm.** Chậm, chân thành, tích cực: sao chỉ được tặng, không bị trừ; điều giận dỗi được viết vào Bí mật; những gì người ta trân trọng *lưu lại* thì còn mãi, phần còn lại đi theo mối quan hệ.

**Bối cảnh dự án.** Đồ án môn Project 1 (Đại học Bách khoa Hà Nội), một người làm, khoảng 4–5 tuần (bắt đầu 10/11/2026). Người phát triển là sinh viên đang học Java Spring Boot, hướng tới vị trí Backend Engineer; mục tiêu kèm theo là hiểu sâu backend (thiết kế CSDL, transaction, xử lý đồng thời) để đưa vào CV.

**Cách làm việc mong muốn với agent:**
- Cài đặt theo **lát dọc** (vertical slice) nhỏ, mỗi lát chạy được end-to-end, theo thứ tự ở mục 8.
- Với các quyết định backend quan trọng (thiết kế bảng, ranh giới transaction, cơ chế khóa, xử lý race condition), **giải thích ngắn lý do** để người phát triển học được.
- Mỗi luật nghiệp vụ có test tương ứng, đặc biệt là phần tính ngày và các tình huống đồng thời.

## 2. Công nghệ

| Hạng mục | Lựa chọn |
|---|---|
| Nền tảng | Chỉ **web** |
| Ngôn ngữ | **Java 25** |
| Backend | **Spring Boot 4.1.2** (Spring Framework 7), Spring Data **JPA / Hibernate**, Spring Security |
| CSDL | **MySQL** (bộ ký tự `utf8mb4`) |
| Migration CSDL | **Flyway**, migration SQL viết tay trong `src/main/resources/db/migration/`; Hibernate chỉ `validate` schema, không tự tạo bảng. Lý do: tự viết bảng, index, ràng buộc unique để hiểu thiết kế CSDL; ràng buộc unique cũng là một lớp chặn race condition |
| Kiểm thử | JUnit 5, Spring Boot Test; test tích hợp và test đồng thời chạy trên **MySQL thật qua Testcontainers** (vì cơ chế khóa của InnoDB khác CSDL nhúng) |
| Frontend | **File tĩnh HTML/CSS/JS, render phía client (CSR)**, gọi REST API bằng `fetch`. Đặt trong `src/main/resources/static/`, do chính ứng dụng Spring Boot phục vụ → cùng origin với API, không cần CORS |
| API | REST, JSON, mọi endpoint dưới `/api/**` |
| Tài liệu API | **Swagger UI** (springdoc-openapi 3.2.0) ở `/swagger-ui.html`, sinh từ controller, dùng để xem và gọi thử API. Chỉ bật ở profile `dev`; các profile khác tắt và đường dẫn bị từ chối như mọi đường dẫn lạ |
| Xác thực | **Session cookie** của Spring Security (HttpOnly), đăng nhập qua API JSON; bật CSRF với token trong cookie để JS gửi kèm header. Lý do: frontend cùng origin nên session đơn giản và an toàn hơn JWT lưu ở `localStorage` |
| Mật khẩu | Băm bằng BCrypt |
| Gửi email | Gmail SMTP qua `spring-boot-starter-mail` (`JavaMailSender`) — chi tiết ở mục 7.4 |
| Múi giờ nghiệp vụ | **`Asia/Ho_Chi_Minh`** cho mọi phép tính "ngày" (giới hạn sao theo ngày, đếm sự kiện, nhắc nhở) |

Các con số nghiệp vụ nằm ở **cấu hình** (mục 6), không viết cứng trong code. Java 25 / Spring Boot 4.1.2 có thể hạ phiên bản nếu một dependency không tương thích — hỏi người phát triển trước khi đổi.

**Lưu ý Spring Boot 4** (khác nhiều ví dụ Spring Boot 3 trên mạng; kiểm tra tài liệu chính thức khi không chắc):
- Jackson 3 là mặc định: package `tools.jackson.*` thay cho `com.fasterxml.jackson.*` (riêng annotation vẫn ở `com.fasterxml.jackson.annotation`).
- Hibernate 7, Spring Security 7, Jakarta EE 11 (`jakarta.*`).
- Test: dùng `@MockitoBean` thay cho `@MockBean`.

**Định dạng lỗi API** thống nhất, để frontend hiển thị được: HTTP status phù hợp + body `{"code": "SECRET_PRICE_CHANGED", "message": "<câu tiếng Việt cho người dùng>"}`. `code` là hằng số ổn định cho từng lỗi nghiệp vụ. Hai trường tùy chọn:
- `fields`: `{"tênTrường": "<lỗi tiếng Việt>"}` cho lỗi gắn với một ô nhập (`VALIDATION_ERROR`, `EMAIL_TAKEN`, `CURRENT_PASSWORD_INCORRECT`…), để giao diện hiện lỗi ngay dưới ô đó.
- `traceId`: chỉ có ở lỗi 5xx, trùng với id request trong log (header `X-Request-Id`).

Mỗi `code` thuộc một trong hai nhóm: **người dùng sửa được** (message cụ thể, nói cách sửa) hoặc **hệ thống / bảo mật** (401, 403, 404, 5xx, xung đột không lường trước: message chung). Response lỗi không bao giờ chứa chi tiết nội bộ (tên bảng, ràng buộc, câu SQL, stack trace).

Response thành công trả thẳng dữ liệu (không bọc `{success, data}`); mọi danh sách có dạng `{items, nextCursor, hasMore}` (phân trang bằng con trỏ). Một bảng số ô cố định không phải danh sách, nên trả thẳng object (vd. `GET /api/statuses` → `{mine, partner, now}`).

| HTTP status | Khi nào | Ví dụ `code` |
|---|---|---|
| 400 | Dữ liệu đầu vào sai định dạng / vi phạm giới hạn độ dài | `VALIDATION_ERROR`, `CURRENT_PASSWORD_INCORRECT` |
| 401 | Chưa đăng nhập, phiên đã hết hiệu lực, sai email/mật khẩu | `UNAUTHENTICATED`, `BAD_CREDENTIALS` |
| 403 | Đã đăng nhập, thấy được dữ liệu nhưng không được làm thao tác này | `NOT_IN_COUPLE`, `NOT_AUTHOR`, `CANNOT_SAVE_OWN` |
| 404 | Dữ liệu không tồn tại **hoặc** người gọi không được phép thấy (không phân biệt hai trường hợp, xem §7.1) | `NOT_FOUND` |
| 409 | Thao tác hợp lệ nhưng xung đột với trạng thái hiện tại hoặc dữ liệu đã có | `EMAIL_TAKEN`, `ALREADY_PAIRED`, `PAIR_REQUEST_NOT_PENDING`, `COUPLE_PAUSED`, `EVENT_LIMIT_REACHED`, `SECRET_PRICE_CHANGED`, `NOT_ENOUGH_STARS`, `SECRET_ALREADY_OPENED`, `SECRET_NOT_OPENED`, `DIARY_EDIT_WINDOW_CLOSED`, `ALREADY_SAVED`, `CONFLICT` |
| 422 | Vi phạm luật nghiệp vụ không thuộc các nhóm trên | `PAIR_REQUEST_REJECTED` (BR-PR-5) |
| 429 | Vượt giới hạn tần suất / giới hạn theo ngày | `STAR_DAILY_LIMIT`, `PAIR_REQUEST_DAILY_LIMIT`, `PAIR_CODE_CHANGE_DAILY_LIMIT`, `LOGIN_LOCKED` |

Danh sách `code` cụ thể được bổ sung dần theo từng lát, tập trung trong một enum `ErrorCode`.

**Môi trường chạy:** bản đồ án chạy **local** (HTTP, `localhost`). Profile `dev` ghi email ra log. HTTPS và cookie `Secure` là việc cần làm khi triển khai thật (§7.1).

## 3. Thuật ngữ

Dùng đúng các tên code ở cột 2 cho entity, enum, tên bảng, API, để ngôn ngữ trong tài liệu, code và giao diện là một.

| Thuật ngữ (giao diện) | Tên code | Định nghĩa |
|---|---|---|
| Người dùng | `User` | Một tài khoản. Thuộc tối đa một `Couple` ở trạng thái `ACTIVE` hoặc `PAUSED` |
| Mã ghép đôi | `pairCode` | Mã riêng của mỗi `User`, dùng để người khác gửi yêu cầu ghép đôi |
| Yêu cầu ghép đôi | `PairRequest` | Lời mời ghép đôi từ người gửi tới người nhận |
| Cặp đôi | `Couple` | Quan hệ giữa đúng 2 `User` |
| Sự kiện | `Event` | Một ngày quan trọng do một người tự thêm, chỉ người đó thấy |
| Mốc | `Milestone` | Thời điểm kỷ niệm tiếp theo của một `Event` (tính ra, không lưu) |
| Trang nhật ký | `DiaryEntry` | Một bài viết trên dòng thời gian Nhật ký chung của cặp đôi |
| Đang viết | `DiaryEntry.DRAFT` | Trang nhật ký người viết đã bấm **Viết lại**, hoặc **Lưu nháp** ngay từ ô viết: không đếm giờ, chỉ người viết thấy, chờ người viết đăng |
| Status | `Status` | Một dòng chữ ngắn của một người, hết hạn sau 24h |
| Sao | `star` | Đơn vị tặng cho người kia; dùng để mở Bí mật |
| Lượt tặng sao | `StarGift` | Một lần tặng: số sao + lời nhắn |
| Ví sao | `StarWallet` | Số dư sao (`balance`) và tổng sao từng nhận (`totalReceived`) của một người trong cặp |
| Bí mật | `Secret` | Nội dung viết trong chức năng Secret, ẩn với người kia cho đến khi được mở |
| Giá | `price` | Số sao cần tiêu để mở một `Secret` |
| Lưu | `SavedItem` | Một người giữ lại một `DiaryEntry` hoặc một `Secret` đã mở **của người kia** |
| Tạm ngưng | `Couple.PAUSED` | 3 ngày sau khi một người bấm chia tay |
| Kỷ niệm | `Archive` | Kho **chỉ đọc** còn lại cho mỗi người sau khi cặp đôi `ENDED` (tên giao diện đổi từ "Sao lưu" ngày 18/12/2026) |
| Thông báo | `Notification` | Thông báo trong web (chuông) cho một người |

## 4. Vòng đời trạng thái

### 4.1. `PairRequest`
```
PENDING ──(người nhận đồng ý)────────────→ ACCEPTED
PENDING ──(người nhận từ chối)───────────→ DECLINED
PENDING ──(người gửi hủy)────────────────→ CANCELLED
PENDING ──(quá 3 ngày)───────────────────→ EXPIRED
PENDING ──(một trong hai vừa ghép đôi)───→ CANCELLED   (tự động)
```

### 4.2. `Couple`
```
ACTIVE ──(một người bấm chia tay)──────────────→ PAUSED   (ghi lại người bấm + thời điểm)
PAUSED ──(chính người bấm chia tay khôi phục)──→ ACTIVE
PAUSED ──(đủ 3 ngày)───────────────────────────→ ENDED    (tạo Archive, xóa dữ liệu còn lại)
```
`ENDED` là trạng thái cuối. Quay lại với nhau = tạo `Couple` mới.

### 4.3. `DiaryEntry`
```
(viết) → EDITABLE ──(hết 5 phút)───────────────→ PUBLISHED   (vĩnh viễn: không sửa, không xóa)
         EDITABLE ──(người viết bấm Đăng ngay)────→ PUBLISHED
         EDITABLE ──(người viết bấm Viết lại)─────→ DRAFT
(lưu nháp từ ô viết) ──────────────────────────→ DRAFT
         DRAFT ─────(người viết bấm Đăng)─────────→ EDITABLE    (5 phút mới, tính từ lúc đăng lại)
         EDITABLE / DRAFT ──(người viết thu hồi)──→ bị xóa hẳn
```
Mỗi trang lưu một mốc `publishAt` (thời điểm công khai): `DRAFT` ⇔ không có mốc; `EDITABLE` ⇔ `now < publishAt`; `PUBLISHED` ⇔ `now ≥ publishAt`.

### 4.4. `Secret`
```
(viết) → PRIVATE ──(đặt giá)──→ SEALED ──(người kia tiêu đủ sao)──→ OPENED
                  ←─(rút lại)──
```
Ở mọi trạng thái, người viết có thể xóa (xem BR-SC-11 đến BR-SC-13 cho hậu quả với người đọc).

## 5. Chức năng

Mỗi chức năng gồm: luật nghiệp vụ (`BR-…`) và tiêu chí hoàn thành. Mọi truy cập dữ liệu phải kiểm tra người gọi là thành viên của cặp đôi sở hữu dữ liệu đó.

**Chức năng nào cần cặp đôi:**

| Chức năng | Điều kiện |
|---|---|
| Tài khoản, ghép đôi (5.1), thông báo (5.8), đọc `Archive` (5.7) | Không cần cặp đôi |
| Sự kiện, Nhật ký, Status, Sao, Bí mật, Lưu (5.2–5.6, 5.9) | Đọc: `ACTIVE` hoặc `PAUSED`. Ghi: chỉ `ACTIVE`, trừ thao tác lưu/bỏ lưu được phép cả khi `PAUSED` (BR-BR-2) |
| Chia tay, khôi phục (5.7) | Theo luật 5.7 |

Người không thuộc cặp đôi gọi API cần cặp đôi → `NOT_IN_COUPLE`. Thao tác ghi bị cấm khi `PAUSED` → `COUPLE_PAUSED`.

**Hạn thời gian:** mọi trạng thái phụ thuộc thời gian (lời mời hết hạn, `PAUSED` hết hạn, nhật ký hết 5 phút, Status hết 24h) được **suy ra từ dấu thời gian** tại thời điểm server nhận yêu cầu, không chờ job (§7.3). Các khoảng "N ngày" trong cấu hình là **N × 24 giờ** tính từ mốc thời gian gốc; còn các giới hạn "mỗi ngày" (sao, lời mời, đổi mã) tính theo **ngày lịch** `Asia/Ho_Chi_Minh`.

### 5.1. Tài khoản & ghép đôi

**Tài khoản**
- **BR-AC-1** Đăng ký bằng email + mật khẩu + tên hiển thị; đăng nhập bằng email + mật khẩu. Email là duy nhất (cần cho email nhắc sự kiện): email đã dùng → `EMAIL_TAKEN` (409), kể cả khi hai người đăng ký cùng email cùng lúc. Đăng ký thành công thì **đăng nhập luôn**.
- **BR-AC-2** Khi tạo tài khoản, sinh `pairCode`.
- **BR-AC-3** Validate:
  - **Email:** bỏ khoảng trắng hai đầu và chuyển chữ thường trước khi lưu/so sánh; định dạng ASCII `phần-tên@tên-miền.đuôi` (phần tên tối đa 64 ký tự), tối đa `limits.email` ký tự. Email **không được xác minh** ở bản này (§9).
  - **Mật khẩu:** dài `limits.password` (8–64) ký tự **và tối đa 72 byte UTF-8** (giới hạn của BCrypt; chữ có dấu và emoji chiếm nhiều byte hơn). Mật khẩu **không** bỏ khoảng trắng hai đầu, được chuẩn hóa NFC trước khi băm và khi so sánh.
  - **Tên hiển thị:** theo `limits.display-name`.
- **BR-AC-4** Người dùng được **đăng xuất**, **đổi tên hiển thị**, **đổi mật khẩu**:
  - Đổi mật khẩu phải nhập đúng mật khẩu cũ; sai → `CURRENT_PASSWORD_INCORRECT` và **tính vào bộ đếm BR-AC-5**; tài khoản đang bị khóa → `LOGIN_LOCKED`. Đổi thành công thì đặt lại bộ đếm. Mật khẩu mới phải khác mật khẩu cũ.
  - Đổi mật khẩu xong, **mọi phiên và mọi thiết bị "ghi nhớ đăng nhập" khác** của tài khoản bị đăng xuất; thiết bị đang dùng giữ đăng nhập.
- **BR-AC-5** Đăng nhập sai liên tiếp `auth.max-failed-logins` lần → tài khoản bị khóa đăng nhập trong `auth.lockout-duration`. Đăng nhập thành công đặt lại bộ đếm. Thông báo sai luôn chung: **"Email hoặc mật khẩu không đúng"** (email không tồn tại cũng mất thời gian phản hồi như sai mật khẩu).
  - Lần sai thứ `auth.max-failed-logins` khóa ngay; bộ đếm về 0, khóa tới `now + lockout-duration`.
  - Đang khóa → `LOGIN_LOCKED` (429) kèm số phút còn lại; không kiểm tra mật khẩu, không đếm, không kéo dài khóa. Hết khóa đúng tại thời điểm `locked_until`.
- **BR-AC-6** **Duy trì đăng nhập:** phiên hết hạn sau 30 phút không hoạt động (mỗi request gia hạn). Khi đăng nhập/đăng ký có thể chọn **"Ghi nhớ đăng nhập"** (mặc định bật: request không gửi `rememberMe` thì coi là bật): trình duyệt giữ một token dài hạn, sống `auth.remember-me.duration` kể từ lần dùng cuối, đổi token mới mỗi lần dùng. Phiên hết hạn mà token còn hợp lệ thì server tự đăng nhập lại, người dùng không thấy gì. Token cũ bị dùng lại sau `auth.remember-me.rotation-grace` (dấu hiệu bị đánh cắp) → mọi phiên và token của tài khoản bị thu hồi.

**Mã ghép đôi**
- **BR-PC-1** `pairCode` gồm 8 ký tự lấy từ bảng chữ in hoa + số, **bỏ các ký tự dễ nhầm** `0 O 1 I L`; sinh bằng `SecureRandom`; duy nhất toàn hệ thống. Hiển thị dạng `K7M2-QX9P`; khi nhập, chấp nhận có/không dấu gạch, không phân biệt hoa thường.
- **BR-PC-2** Người dùng có thể **đổi mã mới**; mã cũ hết hiệu lực ngay. `PairRequest` gắn với người dùng, không gắn với mã, nên đổi mã không ảnh hưởng yêu cầu đang `PENDING`. Không lưu lịch sử mã cũ (không gian 31⁸ ≈ 8,5×10¹¹ mã, xác suất cấp lại trùng mã cũ không đáng kể).
- **BR-PC-3** Đổi mã tối đa `pair.code-change-daily-limit` lần mỗi ngày.

**Gửi yêu cầu** — chỉ thành công khi **tất cả** điều kiện sau đúng:
- **BR-PR-1** Người gửi không thuộc `Couple` `ACTIVE`/`PAUSED`.
- **BR-PR-2** Người gửi không có `PairRequest` gửi đi nào đang `PENDING`.
- **BR-PR-3** Người gửi không có `PairRequest` gửi đến mình nào đang `PENDING` (phải xử lý hết trước; có nút **"Từ chối tất cả"**).
- **BR-PR-4** Mã tồn tại, không phải mã của chính mình, chủ mã không thuộc `Couple` `ACTIVE`/`PAUSED`, chủ mã đang **bật nhận yêu cầu** (BR-PR-13), và người gửi không đang trong thời gian chờ với chủ mã (BR-PR-12).
- **BR-PR-5** Khi BR-PR-4 thất bại, chỉ trả về một thông báo chung **"Không thể gửi yêu cầu tới mã này"**, để không lộ việc mã có tồn tại, người đó đã có cặp, hay đã tắt nhận yêu cầu.
- **BR-PR-6** Giới hạn số lần gửi yêu cầu mỗi ngày cho mỗi người (cấu hình `pair.request.daily-limit`), chống dò mã. Đếm **mọi lần gửi** đã qua kiểm tra định dạng mã, **kể cả lần thất bại** do BR-PR-4 (nếu chỉ đếm lần thành công thì vẫn dò mã được vô hạn). Thứ tự kiểm tra: mã sai định dạng → `VALIDATION_ERROR` (400), **không đếm**; người gửi vi phạm BR-PR-1/2/3 → lỗi riêng của luật đó (409), **không đếm** (lỗi này chỉ nói về chính người gửi, không lộ gì về mã); sau đó mới trừ lượt, rồi mới kiểm tra BR-PR-4/12/13. Hết lượt → `PAIR_REQUEST_DAILY_LIMIT` (429), lần đó không trừ thêm. Trường hợp hiếm: trạng thái của người gửi đổi ngay giữa lúc gửi (vd. vừa có lời mời tới) thì lần gửi bị từ chối với lỗi BR-PR-1/2/3 nhưng **vẫn bị đếm**, vì lượt đã trừ trước khi kiểm tra lại dưới khóa.

**Xử lý yêu cầu**
- **BR-PR-7** Người gửi được **hủy** yêu cầu `PENDING` của mình.
- **BR-PR-8** Yêu cầu `PENDING` quá `pair.request.ttl` (72 giờ) kể từ lúc tạo → `EXPIRED`. Yêu cầu đã quá hạn được coi là `EXPIRED` ngay cả khi job chưa chạy: không đồng ý được, và không còn tính vào BR-PR-2/BR-PR-3. Mọi API trả lời mời `PENDING` quá hạn với trạng thái `EXPIRED`; danh sách lời mời chỉ gồm lời mời **đang chờ và chưa quá hạn**. Job chốt `EXPIRED` chạy mỗi `pair.request.expiry-check-interval`.
- **BR-PR-9** Người chưa có cặp có thể nhận **nhiều** yêu cầu cùng lúc; đồng ý hoặc từ chối từng cái.
- **BR-PR-10** Đồng ý → tạo `Couple` `ACTIVE`; **mọi `PairRequest` `PENDING` khác liên quan đến một trong hai người** (gửi đi hoặc gửi đến) chuyển `CANCELLED`.
- **BR-PR-11** Lúc đồng ý, kiểm tra lại toàn bộ điều kiện trong cùng transaction: yêu cầu vẫn `PENDING` và chưa quá hạn (BR-PR-8), cả hai người vẫn chưa có cặp.
- **BR-PR-12** Khi B **từ chối** yêu cầu của A, A không gửi được yêu cầu mới cho B trong `pair.request.resend-cooldown` kể từ lúc bị từ chối (thất bại theo BR-PR-5). Chống gửi lại liên tục. **"Từ chối tất cả"** là từ chối từng lời mời, nên mỗi người gửi đều bị chờ. Người gửi tự **hủy** thì không bị chờ.
- **BR-PR-13** Mỗi người có công tắc **"Nhận yêu cầu ghép đôi"** (mặc định bật). Khi tắt, mọi yêu cầu gửi tới mã của người đó thất bại theo BR-PR-5; các yêu cầu đang `PENDING` gửi tới người đó không bị ảnh hưởng.
- **BR-PR-14** Người nhận chỉ thấy **tên hiển thị** của người gửi, không bao giờ thấy email. Áp dụng cả chiều ngược lại: gửi **thành công** thì người gửi thấy tên hiển thị của người nhận (họ đã có mã của người đó), không bao giờ thấy email.
- **BR-PR-15** Đồng ý, từ chối hoặc hủy một lời mời không còn chờ trả lời → `PAIR_REQUEST_NOT_PENDING` (409), với thông báo nói đúng **trạng thái hiện tại** của lời mời: "đã được đồng ý", "đã bị từ chối", "đã bị hủy" hoặc "đã hết hạn" (BR-PR-8). Lời mời bị hủy vì người gửi tự hủy (BR-PR-7) hay vì một trong hai người đã ghép đôi với người khác (BR-PR-10) đều chỉ báo chung **"đã bị hủy"**, không nói lý do, để không lộ việc người kia đã có cặp. Thông báo không lộ thêm gì: hai bên của lời mời vốn đã xem được trạng thái này (BR-PR-8).

**Hoàn thành khi:**
- [ ] Hai tài khoản mới ghép đôi được qua mã; mỗi người thuộc đúng một `Couple`.
- [ ] Mọi điều kiện BR-PR-1…6, BR-PR-12, BR-PR-13 bị vi phạm đều bị từ chối, với thông báo đúng BR-PR-5.
- [ ] Yêu cầu quá 72 giờ không đồng ý được dù job hết hạn chưa chạy.
- [ ] Các tình huống đồng thời ở mục 7.2 (ghép đôi) có test và không bao giờ tạo hai cặp cho một người.

### 5.2. Sự kiện (`Event`)
- **BR-EV-1** Mỗi `Event` thuộc **một người** và **chỉ người đó thấy** (giữ bất ngờ).
- **BR-EV-2** Trường: tên, ngày gốc, cách đếm `countType` ∈ {`DAY`, `MONTH`, `YEAR`, `BIRTHDAY`}. Người tạo được sửa (chỉ các trường gửi lên), xóa (xóa hẳn, kèm các lượt nhắc đã ghi).
- **BR-EV-3** **Đếm theo ngày:** ngày gốc là **ngày 1**. Ngày thứ N hôm nay = `ChronoUnit.DAYS.between(ngàyGốc, hômNay) + 1`. Mốc là mỗi **100 ngày** (`event.day-milestone-step`): mốc 100 ngày = ngày gốc + 99 ngày.
- **BR-EV-4** **Đếm theo tháng / năm:** mốc thứ n = `ngàyGốc.plusMonths(n)` / `ngàyGốc.plusYears(n)`, **luôn tính từ ngày gốc**, không cộng nối tiếp từ mốc trước.
- **BR-EV-5** Tháng đích không có ngày đó → **ngày cuối tháng** (hành vi mặc định của `LocalDate.plusMonths/plusYears`).
- **BR-EV-6** "Hôm nay" tính theo `Asia/Ho_Chi_Minh`.
- **BR-EV-7** Nhắc **trước 3 ngày và trước 1 ngày** mỗi mốc (`event.reminder-days-before`): tạo `Notification` trong web **và** gửi **email**.
- **BR-EV-8** Ngày gốc từ **01/01/1900** đến **hôm nay** (không đếm ngược tới ngày tương lai); hai cận có thông báo lỗi riêng trên ô `originDate`. Mỗi người tối đa `limits.events-per-user` sự kiện; tạo thêm khi đã đủ → `EVENT_LIMIT_REACHED` (409), kể cả khi hai tab tạo cùng lúc (§7.2). **Mốc tiếp theo** là mốc đầu tiên **≥ hôm nay**; nếu mốc rơi đúng hôm nay thì hiển thị "Hôm nay".
- **BR-EV-9** Job nhắc chạy mỗi ngày lúc `event.reminder-time` (giờ `Asia/Ho_Chi_Minh`), chỉ nhắc khi hôm nay **đúng** là D-3 hoặc D-1 của mốc tiếp theo; **không nhắc bù** (sự kiện tạo khi đã qua D-3, hoặc ngày server không chạy). Mỗi bộ (sự kiện, ngày mốc, số ngày trước) chỉ nhắc **một lần**, đảm bảo bằng ràng buộc unique trong CSDL.

- **BR-EV-10** **Hiển thị.** Mọi con số do server tính theo ngày `Asia/Ho_Chi_Minh` (BR-EV-6), frontend chỉ định dạng. Mỗi sự kiện có **con dấu** (`elapsed`: số + đơn vị) và **mốc tiếp theo** (`nextMilestone`: ngày, số đạt được ở mốc, số ngày còn lại; đúng ngày mốc thì còn 0 ngày):

  | Loại | Con dấu | Dòng dưới | Đúng ngày mốc |
  |---|---|---|---|
  | `DAY` | ngày thứ N (BR-EV-3), vd "412 ngày" | "Còn 88 ngày nữa là tròn 500 ngày" | "Hôm nay tròn 500 ngày" |
  | `MONTH` | số tháng đã tròn, vd "21 tháng" | "Còn 15 ngày nữa là tròn 22 tháng" | "Hôm nay tròn 22 tháng" |
  | `YEAR` | số năm đã tròn, vd "1 năm" | "Còn 166 ngày nữa là tròn 2 năm" | "Hôm nay tròn 2 năm" |
  | `BIRTHDAY` | số ngày kể từ sinh nhật gần nhất, vd "294 ngày" | "Sinh nhật vào ngày 14/02/2027, còn 71 ngày" | con dấu "Hôm nay", huy hiệu quà "Hôm nay là sinh nhật" |

  - **Số đã tròn** là n lớn nhất mà mốc thứ n ≤ hôm nay, tính bằng chính các mốc của BR-EV-4/5 (không dùng `ChronoUnit.MONTHS.between`, vì ngày gốc 31/01 thì hôm 28/02 đã tròn 1 tháng theo BR-EV-5 mà `between` cho 0).
  - `MONTH`/`YEAR` chưa tròn 1 đơn vị: con dấu ghi ngày thứ N như `DAY` (vd "12 ngày", không ghi "0 tháng").
  - `BIRTHDAY`: mốc là `ngàyGốc.plusYears(n)`, n ≥ 1, như `YEAR` (sinh 29/02 thì năm thường là 28/02, BR-EV-5); số ở mốc là tuổi tròn. Ngày gốc vẫn theo BR-EV-8.
  - Giao diện hiện "Hôm nay" khi `nextMilestone.daysUntil = 0`, không dựa vào con dấu: sinh nhật có ngày gốc là hôm nay có con dấu 0 ngày nhưng sinh nhật đầu tiên còn 365 ngày.
  - **Danh sách** xếp theo mốc tiếp theo gần nhất trước, cùng ngày thì theo id; phân trang con trỏ như mọi danh sách (§2).
  - Còn 1 ngày tới mốc thì dòng dưới ghi "Ngày mai tròn 100 ngày" (`BIRTHDAY`: "Ngày mai là sinh nhật"); đúng ngày mốc dòng dưới là huy hiệu quà. Thẻ ghi tên, dưới tên là ngày gốc viết gọn ("20/10/2025"), không liệt kê kiểu "quen nhau từ ngày 20/12". Giọng ngọt ngào, ít chữ.
  - Thông báo nhắc (BR-EV-7): "Còn 3 ngày nữa là “Ngày yêu nhau” tròn 500 ngày." / "Ngày mai là “Ngày yêu nhau” tròn 500 ngày."; sinh nhật: "Còn 3 ngày nữa là “Sinh nhật em” (14/02)." / "Ngày mai là “Sinh nhật em” (14/02)."

Bảng kiểm thử bắt buộc cho tính mốc:

| Ngày gốc | Cách đếm | Mốc | Kết quả |
|---|---|---|---|
| 01/01/2026 | DAY | 100 ngày | 10/04/2026 |
| 31/01/2026 | MONTH | +1 | 28/02/2026 |
| 31/01/2026 | MONTH | +2 | 31/03/2026 (không phải 28/03) |
| 31/03/2026 | MONTH | +1 | 30/04/2026 |
| 31/01/2028 | MONTH | +1 | 29/02/2028 |
| 29/02/2024 | YEAR | +1 | 28/02/2025 |
| 29/02/2024 | YEAR | +4 | 29/02/2028 |

**Hoàn thành khi:**
- [ ] Mọi dòng trong bảng trên có unit test và đều qua.
- [ ] Người kia không xem được `Event` của mình qua bất kỳ API nào.
- [ ] Nhắc nhở đến đúng 3 ngày và 1 ngày trước mốc, cả trong web lẫn email.

### 5.3. Nhật ký (`DiaryEntry`)
- **BR-DI-1** Một **dòng thời gian chung** cho cặp đôi; cả hai cùng viết. Nội dung là văn bản.
- **BR-DI-2** Trong **5 phút** đầu (`diary.edit-window`) sau khi viết, trang ở trạng thái `EDITABLE`: người viết được **sửa**, **thu hồi** (xóa hẳn), **đăng ngay** (BR-DI-7) hoặc **viết lại** (BR-DI-8); **chỉ người viết thấy**. Người viết thấy trang `EDITABLE` của mình ngay trên dòng thời gian, kèm thời điểm hết hạn sửa và thời gian còn sửa được (tính theo đồng hồ server). Sửa không kéo dài 5 phút.
- **BR-DI-3** Hết 5 phút (hoặc người viết bấm đăng ngay) → `PUBLISHED`: hiện cho người kia; **không ai sửa, xóa, viết lại được nữa**. Trạng thái được suy ra từ mốc `publishAt` (§4.3); mọi thao tác thay đổi trang kiểm tra thời gian ở phía server, theo thời điểm server nhận yêu cầu, nhưng không bao giờ coi một thao tác là xảy ra trước lần thay đổi trang gần nhất (yêu cầu tới trước lúc bấm đăng ngay mà phải chờ sau nó thì thấy trang đã `PUBLISHED`). Trang đã `PUBLISHED` → `DIARY_EDIT_WINDOW_CLOSED` (409), thông báo nói đúng lý do: đã qua 5 phút, hay người viết đã bấm đăng ngay. Thay đổi trang của người kia: trang còn `EDITABLE` hoặc `DRAFT` → 404 (người gọi không được thấy); trang đã `PUBLISHED` → `NOT_AUTHOR` (403). Nếu người kia đã kịp lưu trang (chỉ xảy ra đúng lúc hết 5 phút, §7.2) thì sửa/thu hồi cũng bị từ chối với `DIARY_EDIT_WINDOW_CLOSED`, để bản lưu luôn khớp bản gốc; thông báo nói đúng lý do là người kia vừa lưu trang (nhật ký là phần công khai giữa hai người, nên việc đã lưu không cần giữ kín).
- **BR-DI-7** **Đăng ngay**: người viết bấm khi trang còn `EDITABLE` thì trang `PUBLISHED` ngay lúc server nhận yêu cầu, bỏ qua thời gian còn lại. Bấm khi trang đã `PUBLISHED` (vừa hết 5 phút, hoặc đã bấm ở tab khác) vẫn thành công và trả trang như hiện có. Trang `DRAFT` cũng đăng ngay được (`PUBLISHED` luôn, không qua 5 phút).
- **BR-DI-8** **Viết lại**: người viết bấm khi trang còn `EDITABLE` thì trang về `DRAFT` (đang viết): dừng đếm giờ, vẫn chỉ người viết thấy, sửa và thu hồi bao lâu cũng được. Trang `DRAFT` hiện ở khu "Đang viết" của người viết (ghim trên dòng thời gian, không nằm trong dòng thời gian), mới viết gần nhất trước, phân trang như BR-DI-6. Người viết bấm **Đăng** (gửi kèm nội dung cuối) thì trang về `EDITABLE` với **5 phút mới** tính từ lúc đăng lại, và **thời điểm viết** (`writtenAt`) đổi thành lúc đăng lại, nên trang lên đầu dòng thời gian. Đăng lại cũng nhận khi trang còn `EDITABLE` (đặt lại 5 phút). Ô viết trang mới có thêm nút **Lưu nháp** cạnh nút Viết: tạo thẳng một trang `DRAFT` (kiểm tra nội dung như viết, `writtenAt` = lúc lưu), y hệt một trang vừa viết rồi bấm viết lại ngay, nhưng trong một thao tác nên không lúc nào là `EDITABLE`. Viết lại khi trang đã `DRAFT` vẫn thành công; khi đã `PUBLISHED` → BR-DI-3. Viết lại / đăng lại cũng bị từ chối nếu người kia đã kịp lưu trang (như sửa, BR-DI-3).
- **BR-DI-4** Người đọc có nút **lưu** (`SavedItem`) cho trang `PUBLISHED` của người kia; có thể bỏ lưu khi cặp đôi còn `ACTIVE`/`PAUSED` (xem 5.9). Lưu trang của chính mình → `CANNOT_SAVE_OWN` (403); trang `EDITABLE` của người kia → 404; lưu lần hai → `ALREADY_SAVED` (409).
- **BR-DI-6** Dòng thời gian gồm trang `EDITABLE` và `PUBLISHED` (không có `DRAFT`, BR-DI-8), sắp theo **thời điểm viết** `writtenAt` (lúc viết, hoặc lúc đăng lại sau khi viết lại), mới nhất trước, phân trang `limits.page-size` mục.
- **BR-DI-5** Nhật ký chỉ có viết và đọc: không bình luận, không thả cảm xúc, không chat.

**Hoàn thành khi:**
- [ ] Sửa/thu hồi thành công trong 5 phút và bị từ chối sau 5 phút.
- [ ] Người kia không thấy trang `EDITABLE` hay `DRAFT` qua bất kỳ API nào.
- [ ] Đăng ngay làm trang hiện cho người kia ngay; viết lại (hoặc lưu nháp từ ô viết) dừng đếm giờ, đăng lại có 5 phút mới và lên đầu dòng thời gian.

### 5.4. Status
- **BR-ST-1** Chữ tự do, tối đa **60 ký tự** (`status.max-length`), đếm và chuẩn hóa như §6 (bỏ khoảng trắng hai đầu, NFC, code point); chỉ có khoảng trắng → `VALIDATION_ERROR`. Lưu bản đã chuẩn hóa.
- **BR-ST-2** Hiển thị cho người kia; **hết hạn sau 24h** (`status.ttl`) kể từ lúc đặt: từ thời điểm `setAt + 24h` trở đi, Status coi như không có với **cả hai người**. Đặt status mới (kể cả trùng nội dung cũ) thay status cũ và **tính lại 24h** từ lúc đặt. Người dùng có thể xóa status của mình; xóa khi không có (hoặc đã hết hạn) vẫn thành công. Đặt và xóa đều là thao tác ghi, bị chặn khi `PAUSED` (BR-BR-2).
- **BR-ST-3** Không lưu lịch sử: chỉ tồn tại status hiện tại.

**Hoàn thành khi:**
- [ ] Status quá 24h không còn hiển thị; status dài hơn 60 ký tự bị từ chối.

### 5.5. Secret — tặng sao (`StarGift`, `StarWallet`)
- **BR-SG-1** Một người tặng sao **cho người kia** trong cặp, mỗi lần gồm **số sao ≥ 1** và **lời nhắn bắt buộc** (chuẩn hóa như §6, tối đa `limits.star-message` ký tự). Số sao thiếu hoặc < 1 → lỗi trên ô `amount`; lời nhắn trống hay quá dài → lỗi trên ô `message`.
- **BR-SG-2** Tổng sao một người tặng trong một ngày (theo `Asia/Ho_Chi_Minh`) **≤ 10** (`star.daily-limit`). Số chưa tặng hết **không cộng dồn**. Chỉ lượt tặng thành công được tính; lượt bị từ chối hay lỗi không làm giảm số còn lại. Vượt giới hạn → `STAR_DAILY_LIMIT` (429), thông báo nói số sao còn tặng được hôm nay: hết thì hẹn mai, còn thì nói còn bao nhiêu (kể cả khi hai lượt tặng gửi cùng lúc, §7.2).
- **BR-SG-3** Tặng sao cộng vào `balance` **và** `totalReceived` của người nhận. Người chưa từng nhận sao có ví 0 sao; ví được tạo ở lượt nhận đầu tiên.
- **BR-SG-4** Sao chỉ được tặng; không có thao tác trừ hay lấy lại sao, không sửa hay xóa lượt tặng.
- **BR-SG-5** Người nhận xem được lịch sử các lượt tặng kèm lời nhắn (tab "Nhận được"), mới nhất trước.
- **BR-SG-6** Người nhận được `Notification` khi được tặng sao (nội dung gồm tên người tặng, số sao và lời nhắn); người tặng không nhận.
- **BR-SG-7** Mỗi người chỉ xem được **ví của mình** (`balance`, `totalReceived`), không xem được ví người kia. Người tặng xem được lịch sử các lượt mình đã tặng (tab "Đã tặng") và **số sao còn tặng được hôm nay**. Lượt tặng không phải của mình hay cho mình trong cặp hiện tại → 404. Tặng là thao tác ghi (bị chặn khi `PAUSED`, BR-BR-2); xem ví và lịch sử thì được cả khi `PAUSED`.
- **BR-SG-8** Hiển thị: tặng sao, ví và lịch sử nằm ở trang **Bí mật** (`secret/secret.html`; lát 8 thêm các Bí mật vào cùng trang). Bấm một lượt tặng thì đọc trọn trong modal (nền phía sau làm mờ). Trang chủ có khối tóm tắt: ví, số sao còn tặng được hôm nay, lượt nhận gần nhất. Câu chữ đã duyệt (05/12/2026): ví là con tem chỉ có con số và ngôi sao, dưới là "Đã nhận N sao"; thẻ "Tặng sao cho {tên}" với "Số sao", gợi ý "Hôm nay còn tặng được N sao", "Lời nhắn" (gợi ý trong ô "Vì điều gì nào?"), nút "Tặng N sao" (hết lượt: "Hôm nay đã tặng đủ 10 sao"); toast "Đã tặng N sao cho {tên}."; khi `PAUSED` "Đang tạm ngưng nên chưa tặng sao được."; tab "Nhận được" / "Đã tặng"; rỗng "Chưa có ngôi sao nào." / "Tặng ngôi sao đầu tiên nhé."; modal "{tên} tặng bạn" / "Bạn tặng {tên}"; trang chủ "Lần nhận gần nhất", chưa nhận sao nào thì nút "Tặng sao cho {tên}"; 429 "Hôm nay bạn đã tặng đủ 10 sao rồi, mai tặng tiếp nhé." / "Hôm nay bạn chỉ còn tặng được N sao thôi."; thông báo "{tên} vừa tặng bạn N sao: “lời nhắn”".

**Hoàn thành khi:**
- [ ] Tặng vượt giới hạn ngày bị từ chối, kể cả khi hai lượt tặng gửi cùng lúc (mục 7.2).

### 5.6. Secret — Bí mật (`Secret`)

**Viết & đặt giá**
- **BR-SC-1** Mỗi người tự viết `Secret` (văn bản). Mới tạo là `PRIVATE`: **người kia không biết nó tồn tại**.
- **BR-SC-2** Đặt **giá** (số nguyên từ 1 đến `limits.secret-max-price`) → `SEALED`: người kia thấy Bí mật tồn tại, thấy tiêu đề (nếu có) và giá, **không thấy nội dung**. Đặt giá lần đầu không có thông báo (BR-NT-3). Danh sách Bí mật của người kia xếp theo **lúc đặt giá**, mới nhất trước; rút lại rồi đặt giá lại thì lên đầu, đổi giá thì giữ chỗ. Danh sách Bí mật của mình xếp theo lúc viết. Giá thiếu, nhỏ hơn 1, lớn hơn trần hay có phần thập phân → lỗi trên ô `price`.
- **BR-SC-14** Tiêu đề là **tùy chọn**; tiêu đề chỉ có khoảng trắng coi như không có. Người viết sửa được tiêu đề khi `PRIVATE`/`SEALED`.

**Trước khi mở**
- **BR-SC-3** Người viết được sửa nội dung khi `PRIVATE` hoặc `SEALED`. Khi `SEALED`, BR-SC-8 chỉ bảo vệ **giá**; nội dung có thể đổi trước lúc mở (người đọc chưa từng thấy nội dung nên không bị ảnh hưởng).
- **BR-SC-4** Người viết được **đổi giá** (tăng hoặc giảm) khi `SEALED`; người kia nhận `Notification`. Đổi sang đúng giá đang có thì không thay đổi gì và không thông báo.
- **BR-SC-5** Người viết được **rút lại**: `SEALED` → `PRIVATE`. Rút lại thì giá bị xóa; đặt giá lại phải nhập giá mới. Rút lại Bí mật đã `PRIVATE` (vd. bấm ở tab khác) vẫn thành công, không đổi gì.

**Mở**
- **BR-SC-6** Người kia mở được khi `balance ≥ price`. Mở là **ngay lập tức**, không cần người viết duyệt. Không đủ sao → `NOT_ENOUGH_STARS` (409), thông báo nói số sao đang có và còn thiếu bao nhiêu (chưa từng nhận sao = 0 sao). Người viết không "mở" Bí mật của chính mình (403).
- **BR-SC-7** Mở là một thao tác nguyên tử: trừ `balance` đúng bằng giá, chuyển `OPENED`, ghi thời điểm mở. `totalReceived` giữ nguyên. Bấm mở Bí mật mình đã mở rồi (bấm hai lần, tab khác) → thành công, trả nội dung, **không trừ sao lần nữa**.
- **BR-SC-8** Yêu cầu mở mang theo **giá người đọc đã thấy**; nếu giá hiện tại khác (vừa bị đổi) hoặc Bí mật không còn `SEALED` → từ chối, người đọc thấy trạng thái mới: giá vừa đổi → `SECRET_PRICE_CHANGED` (409) nói giá mới; bị rút lại hoặc bị xóa → 404 (người đọc không được biết Bí mật `PRIVATE` tồn tại).
- **BR-SC-9** Người viết nhận `Notification` khi Bí mật bị mở.

**Sau khi mở**
- **BR-SC-10** Nội dung **không sửa được nữa**. Sao đã tiêu không hoàn lại trong mọi trường hợp. Sửa, đổi giá hay rút lại sau khi mở → `SECRET_ALREADY_OPENED` (409), thông báo nói đúng thao tác bị từ chối.
- **BR-SC-11** Người đọc chọn **lưu** (`SavedItem`) hoặc không (xem 5.9). Lưu Bí mật còn `SEALED` → `SECRET_NOT_OPENED` (409). Thời điểm viết trong bản lưu (và `Archive`) là lúc người viết viết Bí mật.
- **BR-SC-12** Người viết vẫn **xóa** được. Nếu người đọc **đã lưu** → người đọc vẫn đọc được bản của mình mãi. Nếu **chưa lưu** → Bí mật biến mất với cả hai. Bí mật đã bị người viết xóa **không** nằm trong `Archive` của người viết (BR-BR-4). Người viết **không** biết người đọc đã lưu hay chưa: khác nhật ký (phần công khai giữa hai người), Bí mật người đọc giữ lại là chuyện riêng của người đọc.
- **BR-SC-13** Xóa Bí mật `PRIVATE` hoặc `SEALED` thì biến mất hẳn.
- **BR-SC-15** Hiển thị (chốt 06/12/2026): mỗi Bí mật là một **phong thư** nhìn từ mặt sau. `SEALED`: nắp đóng bằng dấu sáp in hoa, giá là con tem sao dán góc; `PRIVATE`: nắp mở, lá thư thò lên; `OPENED`: dấu sáp nứt đôi. Nằm ở trang **Bí mật**, giữa khu tặng sao và lịch sử tặng sao, hai tab **"Của {tên}"** (mặc định) / **"Của bạn"**, mỗi hàng 2 phong thư (điện thoại 1), mỗi lần tải `limits.page-size` phong thư + "Xem thêm", tự làm mới mỗi phút. Đọc, viết, sửa, đặt giá trong modal; bấm phong thư của mình thì sửa (`PRIVATE`/`SEALED`) hoặc đọc (`OPENED`). Câu chữ đã duyệt: tab "Của {tên}" rỗng "{tên} chưa gửi Bí mật nào."; nút "Mở bằng N sao", chưa đủ "Cần thêm M sao", khi `PAUSED` "Đang tạm ngưng"; không có tiêu đề "Không có tiêu đề"; hỏi lại khi mở "Mở Bí mật này?" / "Ví còn K sao sau khi mở. Sao đã dùng không lấy lại được." / "Mở bằng N sao" / "Để sau"; đang mở "Đang mở"; mở xong thì dấu sáp nứt rồi tự mở modal đọc; đã mở "Mở ngày dd/mm" + "Lưu" / "Đã lưu"; bị rút lại hoặc bị xóa lúc mở "Bí mật này không còn nữa.". Tab "Của bạn": ô viết "Viết Bí mật mới" (khi `PAUSED`: "Đang tạm ngưng nên chưa viết được."); `PRIVATE` có nhãn "Chỉ mình bạn thấy", nút "Niêm phong", "Xóa"; `SEALED` nút "Đổi giá", "Rút lại", "Xóa"; `OPENED` "{tên} đã mở ngày dd/mm", nút "Xóa". Modal viết: "Viết Bí mật" / "Sửa Bí mật" (chỉ cho trình đọc màn hình), chữ mờ "Tiêu đề" và "Điều bạn muốn giữ kín…"; viết mới có giá (mặc định 10 sao) với "Cất riêng" và "Niêm phong với N sao"; sửa `PRIVATE`: "Lưu thay đổi" và "Niêm phong với N sao"; sửa `SEALED`: "Lưu thay đổi"; toast "Đã cất Bí mật, chỉ mình bạn thấy.", "Đã niêm phong, {tên} sẽ thấy phong thư này.", "Đã lưu thay đổi."; chữ chưa lưu được giữ cho lần mở sau; người kia mở đúng lúc đang sửa thì modal giữ nguyên chữ. Modal đọc: dấu sáp nứt ở mép trên, chữ ký là tên người viết (của mình: "Bạn"), thanh dưới "Mở ngày dd/mm" + "Lưu" / "Đã lưu" (của mình: "{tên} đã mở ngày dd/mm"), toast "Đã lưu Bí mật của {tên}." / "Đã bỏ lưu.". Đặt giá / đổi giá: modal "Niêm phong" / "Đổi giá", nút "Niêm phong với N sao" / "Đổi thành N sao" (chưa đổi số: "Chọn giá khác"), toast "Đã niêm phong với N sao." / "Đã đổi giá thành N sao, {tên} sẽ được báo.". Rút lại không hỏi lại, toast "Đã rút lại, giờ chỉ mình bạn thấy.". Xóa luôn hỏi lại: "Xóa Bí mật này?" / "Bí mật sẽ mất hẳn, không lấy lại được." (`OPENED`: "Bạn sẽ không còn thấy Bí mật này. Nếu {tên} đã lưu thì {tên} vẫn giữ bản của mình.") / "Xóa" / "Giữ lại", toast "Đã xóa Bí mật.". Trang chủ: khối Bí mật thêm "{tên} có Bí mật đang chờ bạn mở" cùng phong thư mới nhất (không có thì không hiện). Trang Đã lưu: bản lưu của Bí mật là lá thư có tiêu đề và dấu sáp nứt nhỏ; trang trống "Chưa lưu gì".

**Hoàn thành khi:**
- [ ] Người kia không đọc được nội dung `PRIVATE`/`SEALED`, và không biết `PRIVATE` tồn tại, qua bất kỳ API nào.
- [ ] Mở trừ đúng số sao một lần, kể cả khi bấm mở hai lần liên tiếp hoặc đổi giá đúng lúc mở (mục 7.2).
- [ ] Kịch bản BR-SC-12 (lưu rồi bị xóa / chưa lưu rồi bị xóa) có test.

### 5.7. Chia tay & Kỷ niệm (`Couple.PAUSED`, `Archive`)
- **BR-BR-1** **Một người** bấm chia tay là đủ, có bước xác nhận → `PAUSED`, ghi người bấm. Người kia nhận `Notification`.
- **BR-BR-2** Khi `PAUSED`: hai người vẫn **đọc** được dữ liệu hiện có; thao tác **duy nhất** được phép là **lưu / bỏ lưu** (`SavedItem`) trang nhật ký / Bí mật đã mở của người kia. Mọi thao tác ghi khác bị từ chối với `COUPLE_PAUSED` (viết, lưu nháp, sửa, thu hồi, đăng ngay, viết lại, đăng lại trang nhật ký kể cả trang còn `EDITABLE` hoặc `DRAFT`, tặng sao, mở Bí mật, đổi giá, đổi Status, sửa Sự kiện, bấm chia tay lần nữa). Nhắc Sự kiện tạm dừng và không nhắc bù khi khôi phục.
- **BR-BR-3** Trong `breakup.pause-duration` (72 giờ) kể từ lúc bấm chia tay, **chỉ người bấm chia tay** được **khôi phục** → `ACTIVE`; người kia nhận `Notification`. Từ thời điểm `pausedAt + 72 giờ` trở đi thì không khôi phục được nữa, kể cả khi job chưa chuyển sang `ENDED`.
  - Người kia bấm khôi phục → `RESTORE_NOT_ALLOWED` (403) "Chỉ người bấm chia tay mới khôi phục được."; khôi phục từ `pausedAt + 72 giờ` trở đi → `RESTORE_WINDOW_CLOSED` (409) "Đã quá 3 ngày nên không khôi phục được nữa." (độ dài lấy từ cấu hình). Khôi phục khi cặp đã `ACTIVE` (vd. bấm ở tab khác) vẫn thành công, không đổi gì, không thông báo. Khi `ENDED` đã được ghi thì người bấm không còn cặp đôi nào để khôi phục → `NOT_IN_COUPLE`. Bấm chia tay lại sau khi khôi phục mở một lần tạm ngưng mới, ai bấm lần đó thì người đó được khôi phục.
  - Từ `pausedAt + 72 giờ` cặp đôi **coi như đã `ENDED`** ở mọi API (đọc, ghi, lưu → `NOT_IN_COUPLE`) dù job chưa chạy (§7.3). Kịch bản `ENDED` (BR-BR-4…8) được ghi ngay khi người dùng mở một trang (`GET /api/couples/current`), xem danh sách Kỷ niệm, gửi hoặc đồng ý lời mời ghép đôi; còn lại do job chạy mỗi `breakup.end-check-interval`.
  - `GET /api/couples/current` của cặp `PAUSED` có thêm `breakup`: người gọi có phải người bấm không, lúc bấm, hạn khôi phục và thời gian còn lại (theo đồng hồ server).
- **BR-BR-4** Đủ 72 giờ → `ENDED`; thời điểm kết thúc là `pausedAt + 72 giờ`, dù việc ghi (job hoặc lúc người dùng mở trang) chạy muộn hơn. Mỗi người nhận một `Archive` **chỉ đọc** (bản sao nội dung, không tham chiếu bản gốc) gồm:
  - mọi `DiaryEntry` và `Secret` **do chính mình viết** (mọi trạng thái) **mà chưa bị chính mình xóa**;
  - mọi `DiaryEntry` và `Secret` **của người kia mà mình đã lưu** (bản sao trong `SavedItem`, BR-SV-1).
- **BR-BR-5** Mọi dữ liệu khác của cặp đôi bị **xóa**: `Event`, `StarWallet` (số dư và tổng), `StarGift`, `Status`, phần nhật ký và Bí mật không thuộc BR-BR-4.
- **BR-BR-6** Sau `ENDED`, hai người lại tự do ghép đôi (với nhau hoặc người khác) như tài khoản mới; cặp đôi mới bắt đầu dữ liệu trống. `Archive` cũ vẫn đọc được.
- **BR-BR-7** Mỗi lần một cặp đôi `ENDED` sinh **một** `Archive` cho mỗi người; một người có thể có **nhiều** `Archive`. `Archive` đọc được bất kể người đó hiện có cặp đôi hay không.
- **BR-BR-8** Hai người nhận `Notification` khi cặp đôi chuyển `ENDED`.
- **BR-BR-9** Đọc Kỷ niệm: danh sách các kho của mình (kết thúc gần nhất trước), mỗi kho có hai tab **"Nhật ký"** / **"Bí mật"**, xếp **cũ trước** (chốt 18/12/2026: đọc như lật lại cuốn sổ), phân trang `limits.page-size`. Mỗi mục ghi bài của mình hay bản đã lưu của người kia, và trạng thái lúc `ENDED` (trang nhật ký chưa từng đăng là "nháp"; Bí mật giữ `PRIVATE`/`SEALED`/`OPENED`). Kho của người khác → 404.
  - Giao diện (chốt 18/12/2026, hướng "bó thư"): trang Tài khoản có mục **"Cặp đôi"** cuối trang (tên người ấy, "từ 12/03/2026", nút **"Chia tay"**; hộp hỏi lại "Chia tay Lan?" / "Trong 3 ngày tới bạn vẫn có thể quay lại. Sau đó chỉ những trang bạn viết và những gì bạn đã lưu được giữ lại trong Kỷ niệm."; toast "Đã tạm ngưng. Bạn có 3 ngày để quay lại."). Khi `PAUSED`: người bấm thấy "Còn 2 ngày 5 giờ để bạn quay lại" và nút **"Khôi phục"** (toast "Đã khôi phục, hai bạn lại bên nhau."), người kia thấy "Lan đã bấm chia tay, còn 2 ngày 5 giờ để quay lại"; trang chủ: ruy băng dấu cặp đôi nét đứt, banner "Bạn đã bấm chia tay." / "Lan đã bấm chia tay." kèm thời gian còn lại. Thời gian còn lại theo đồng hồ server; hết giờ thì trang tải lại.
  - Mỗi kho là một **bó thư** buộc ruy băng ("Bạn và Lan", "12/03/2026 – 18/12/2026"); trang chủ khi chưa ghép đôi có khối "Kỷ niệm" với kho mới nhất; trang Tài khoản có link "Xem N kỷ niệm". Trong kho: link quay lại "Kỷ niệm", hai tab không ghi số, nhãn "Chưa đăng" (trang nháp), "Đã lưu" (bản đã lưu của người kia); Bí mật là phong thư như lúc kết thúc, ghi "Chưa niêm phong", "Lan chưa mở", "Lan đã mở" hoặc "Đã lưu". Rỗng: "Chưa có kỷ niệm nào", "Không có trang nào", "Không có Bí mật nào". Thông báo chia tay và khôi phục dẫn về trang chủ, thông báo kết thúc dẫn tới trang Kỷ niệm.

**Hoàn thành khi:**
- [ ] Trong `PAUSED`, mọi thao tác ghi trừ lưu đều bị từ chối.
- [ ] Sau `ENDED`, `Archive` của mỗi người chứa đúng tập BR-BR-4, không hơn không kém.
- [ ] Khôi phục đúng lúc hết hạn 3 ngày không gây trạng thái lai (mục 7.2).

### 5.8. Thông báo (`Notification`)
- **BR-NT-1** Mọi thông báo hiện **trong web** (danh sách có đã đọc / chưa đọc).
- **BR-NT-2** Chỉ **nhắc Sự kiện** được gửi thêm qua **email**.
- **BR-NT-3** Danh sách thông báo:

| Khi nào | Ai nhận |
|---|---|
| Có yêu cầu ghép đôi mới | Người nhận |
| Yêu cầu được đồng ý / bị từ chối | Người gửi |
| Sắp tới mốc Sự kiện (3 ngày, 1 ngày) | Chủ sự kiện (web + email) |
| Được tặng sao | Người nhận |
| Giá Bí mật thay đổi | Người đọc |
| Bí mật bị mở | Người viết |
| Người kia bấm chia tay | Người còn lại |
| Cặp đôi được khôi phục | Người còn lại |
| Cặp đôi kết thúc (`ENDED`) | Cả hai |
| Yêu cầu hết hạn (`EXPIRED`) | Người gửi |
| Yêu cầu tự động hủy vì một trong hai người vừa ghép đôi (BR-PR-10) | Người gửi, trừ khi chính người gửi là một trong hai người vừa ghép đôi |

Người gửi tự hủy lời mời (BR-PR-7) thì không ai nhận thông báo. Câu chữ chia tay đã duyệt (18/12/2026): "{tên} đã bấm chia tay. Trong 3 ngày tới {tên} vẫn có thể quay lại." (gửi người kia) / "{tên} đã khôi phục, hai bạn lại bên nhau." (gửi người kia) / "Chuyện của bạn và {tên} đã khép lại. Những gì bạn giữ nằm trong Kỷ niệm." (gửi mỗi người, tên là người kia). Câu chữ ghép đôi đã duyệt (17/12/2026), chỉ có tên hiển thị (BR-PR-14): "{tên} gửi bạn lời mời ghép đôi." / "{tên} đã nhận lời ghép đôi với bạn." / "{tên} đã từ chối lời mời ghép đôi của bạn." (mỗi lời mời của "Từ chối tất cả" một thông báo) / "Lời mời ghép đôi gửi {tên} đã hết hạn." (do job chốt `EXPIRED` tạo, BR-PR-8) / "Lời mời ghép đôi gửi {tên} đã bị hủy." (không nói lý do, như BR-PR-15).

- **BR-NT-4** Thông báo chỉ chứa **loại** (`type`) và **nội dung chữ** tạo sẵn lúc phát sinh, không phụ thuộc vào dữ liệu gốc còn tồn tại hay không. Thông báo thuộc về người dùng, **được giữ lại** sau khi cặp đôi `ENDED`. Không thông báo khi Bí mật bị rút lại hoặc bị xóa.
- **BR-NT-5** Người dùng đánh dấu đã đọc **từng cái** hoặc **tất cả**; danh sách mới nhất trước, phân trang `limits.page-size`. Frontend hỏi lại số thông báo chưa đọc mỗi `notification.poll-interval` (không có push, §9). Đánh dấu lại một thông báo đã đọc không đổi gì; thông báo của người khác trả 404. "Tất cả" chỉ tới các thông báo **đang hiện** trên trang (`upToId` = id lớn nhất trong số đó): thông báo tới đúng lúc bấm vẫn chưa đọc. Chuông hiện ở mọi trang đã đăng nhập, kể cả khi chưa ghép đôi; danh sách ở trang riêng. Bấm một thông báo thì đánh dấu đã đọc rồi sang trang theo **loại** của nó (không theo dữ liệu gốc, BR-NT-4).

### 5.9. Lưu (`SavedItem`)
- **BR-SV-1** Lưu tạo một **bản sao** (tiêu đề nếu có, nội dung, tác giả, thời điểm viết) của trang nhật ký `PUBLISHED` hoặc Bí mật `OPENED` **của người kia**. Nội dung lúc đó đã đóng băng (BR-DI-3, BR-SC-10), nên bản sao luôn khớp bản gốc. Nhờ đó bản đã lưu vẫn còn khi bản gốc bị xóa (BR-SC-12) và khi cặp đôi `ENDED` (BR-BR-4). Tác giả lưu theo người dùng, hiển thị tên hiển thị hiện tại.
- **BR-SV-2** Lưu / bỏ lưu được **bất cứ lúc nào** khi cặp đôi `ACTIVE` hoặc `PAUSED`, cho cả nhật ký lẫn Bí mật. Sau `ENDED` không thay đổi được nữa. Mỗi mục chỉ lưu được một lần.
- **BR-SV-3** Bỏ lưu một mục mà bản gốc đã bị xóa thì mục đó **mất hẳn**; giao diện phải hỏi xác nhận trước.

**Hoàn thành khi:**
- [ ] Không lưu được dữ liệu của chính mình, trang `EDITABLE` hay Bí mật chưa mở.
- [ ] Bản đã lưu vẫn đọc được sau khi bản gốc bị xóa.

## 6. Cấu hình

Các giá trị dưới đây đặt trong `application.yml` (hoặc tương đương), đổi được mà không sửa code.

| Khóa | Giá trị | Dùng ở |
|---|---|---|
| `star.daily-limit` | 10 | BR-SG-2 |
| `diary.edit-window` | 5 phút | BR-DI-2 |
| `status.max-length` | 60 ký tự | BR-ST-1 |
| `status.ttl` | 24 giờ | BR-ST-2 |
| `pair.request.ttl` | 72 giờ | BR-PR-8 |
| `pair.request.daily-limit` | 10 | BR-PR-6 |
| `pair.request.resend-cooldown` | 24 giờ | BR-PR-12 |
| `pair.request.expiry-check-interval` | 10 phút | BR-PR-8 (chu kỳ job chốt `EXPIRED`) |
| `pair.code-change-daily-limit` | 5 | BR-PC-3 |
| `auth.max-failed-logins` | 5 | BR-AC-5 |
| `auth.lockout-duration` | 15 phút | BR-AC-5 |
| `auth.remember-me.duration` | 30 ngày | BR-AC-6 |
| `auth.remember-me.rotation-grace` | 1 phút | BR-AC-6 |
| `server.servlet.session.timeout` | 30 phút | BR-AC-6 |
| `breakup.pause-duration` | 72 giờ | BR-BR-3 |
| `breakup.end-check-interval` | 10 phút | BR-BR-4 (chu kỳ job chốt `ENDED`) |
| `event.reminder-days-before` | 3, 1 | BR-EV-7 |
| `event.reminder-time` | 08:00 | BR-EV-9 |
| `event.day-milestone-step` | 100 ngày | BR-EV-3 |
| `notification.poll-interval` | 30 giây | BR-NT-5 |
| `app.timezone` | `Asia/Ho_Chi_Minh` | mọi phép tính ngày |
| `limits.email` | 254 ký tự | BR-AC-3 |
| `limits.password` | 8–64 ký tự | BR-AC-3 |
| `limits.display-name` | 50 ký tự | BR-AC-1 |
| `limits.event-name` | 100 ký tự | BR-EV-2 |
| `limits.events-per-user` | 100 | BR-EV-8 |
| `limits.diary-content` | 5.000 ký tự | BR-DI-1 |
| `limits.star-message` | 200 ký tự | BR-SG-1 |
| `limits.secret-title` | 100 ký tự | BR-SC-2 |
| `limits.secret-content` | 10.000 ký tự | BR-SC-1 |
| `limits.secret-max-price` | 1000 | BR-SC-2 |
| `limits.page-size` | 20 | BR-DI-6, BR-NT-5 và mọi danh sách |

Độ dài `pairCode` (8) **không** nằm trong cấu hình vì là một phần của định dạng mã (BR-PC-1). Giới hạn 72 byte của mật khẩu cũng vậy, vì là giới hạn của thuật toán BCrypt (BR-AC-3).

Mọi nội dung văn bản bắt buộc phải khác rỗng (sau khi bỏ khoảng trắng hai đầu) và không vượt giới hạn trên; kiểm tra ở cả frontend lẫn backend (backend là nơi quyết định). Frontend **ghi thẳng** các giới hạn này trong HTML (`data-max`, câu gợi ý như "Từ 8 đến 64 ký tự") chỉ để đếm ký tự và gợi ý: đổi một giới hạn ở `application.yml` thì sửa thêm HTML của các trang dùng nó; nếu quên, server vẫn chặn đúng và trả lỗi theo ô. **Cách đếm độ dài:** bỏ khoảng trắng hai đầu (gồm cả khoảng trắng Unicode như NBSP), chuẩn hóa chuỗi về dạng **NFC** rồi đếm theo **code point**: chữ tiếng Việt gõ dạng tổ hợp không bị đếm thừa; emoji đơn (😀) tính 1 ký tự, emoji ghép (❤️, 👍🏽, 👨‍👩‍👧…) có thể tính nhiều ký tự. Frontend và backend đếm giống nhau. CSDL dùng bộ ký tự `utf8mb4`.

## 7. Yêu cầu phi chức năng

### 7.1. Bảo mật & riêng tư
- Mật khẩu băm BCrypt. Bản đồ án chạy local nên dùng HTTP; khi triển khai thật **bắt buộc HTTPS** và bật cờ `Secure` cho cookie session.
- **Phân quyền ở mọi API**: người gọi phải là thành viên cặp đôi sở hữu dữ liệu, và dữ liệu phải hiển thị được với họ theo luật (đặc biệt BR-EV-1, BR-DI-2, BR-SC-1, BR-SC-2).
- **Không lộ sự tồn tại**: dữ liệu người gọi không được phép thấy trả **404**, giống hệt dữ liệu không tồn tại (ví dụ Bí mật `PRIVATE` của người kia, trang `EDITABLE` hoặc `DRAFT` của người kia, Sự kiện của người kia). Chỉ trả **403** khi người gọi thấy được dữ liệu nhưng không được làm thao tác đó (ví dụ sửa trang nhật ký của người kia).
- **Chống XSS**: frontend chèn dữ liệu người dùng vào trang chỉ bằng `textContent` (hoặc tương đương), không bao giờ dùng `innerHTML` với dữ liệu người dùng.
- Bản đầu **chưa mã hóa nội dung** trong CSDL; người vận hành CSDL đọc được nội dung. Đây là hướng phát triển sau, ghi rõ trong báo cáo.

### 7.2. Xử lý đồng thời
Mỗi tình huống sau phải cho kết quả đúng luật và có test đồng thời:

| Nhóm | Tình huống | Kết quả đúng |
|---|---|---|
| Ghép đôi | A gửi cho B và B gửi cho A cùng lúc | Tối đa một yêu cầu được tạo |
| Ghép đôi | Người nhận đồng ý hai yêu cầu cùng lúc | Chỉ một cặp được tạo |
| Ghép đôi | Đồng ý đúng lúc người gửi hủy / yêu cầu hết hạn / người gửi vừa có cặp | Chỉ một kết cục xảy ra; không cặp sai luật |
| Tặng sao | Hai lượt tặng cùng lúc làm vượt giới hạn ngày | Lượt vượt bị từ chối |
| Bí mật | Bấm mở hai lần liên tiếp | Trừ sao đúng một lần |
| Bí mật | Mở hai Bí mật cùng lúc với số dư chỉ đủ một | Chỉ một được mở; `balance` không âm |
| Bí mật | Mở đúng lúc người viết đổi giá / rút lại / xóa | Theo BR-SC-8; không trừ sao khi không mở được |
| Chia tay | Khôi phục đúng lúc hết 3 ngày | Chỉ một trong `ACTIVE` hoặc `ENDED` |
| Nhật ký | Sửa đúng lúc hết 5 phút | Server quyết theo thời điểm nhận yêu cầu |
| Nhật ký | Sửa / thu hồi / viết lại nhận trước lúc người viết bấm đăng ngay (tab khác) nhưng chờ khóa sau nó | Bị từ chối như trang đã `PUBLISHED`: thao tác không được tính là xảy ra trước lần thay đổi trang gần nhất (BR-DI-3) |
| Lưu | Lưu đúng lúc người viết sửa / thu hồi / viết lại trang vừa hết 5 phút | Chỉ một kết cục: hoặc lưu thành công và việc sửa / thu hồi / viết lại bị từ chối, hoặc sửa / thu hồi / viết lại xong trước rồi mới lưu (lưu bản đã sửa, hoặc bị từ chối vì trang đã bị thu hồi hay đã về `DRAFT`); bản lưu luôn khớp bản gốc. Cơ chế (chốt ở lát 5): khóa dòng `diary_entry`, sửa / thu hồi / viết lại khóa ghi, lưu khóa đọc |

**Tình huống bổ sung — phân tích chi tiết (cơ chế khóa, test) khi làm lát tương ứng:**

| Nhóm | Tình huống | Kết quả đúng |
|---|---|---|
| Lưu | Lưu Bí mật đúng lúc người viết xóa | Hoặc lưu trước (người đọc giữ bản sao), hoặc xóa trước (lưu bị từ chối); không có bản lưu "nửa vời" |
| Lưu | Lưu đúng lúc `PAUSED` → `ENDED` | Hoặc được lưu và có trong `Archive`, hoặc bị từ chối; không mất dữ liệu đã lưu thành công. Cơ chế (chốt ở lát 10): lưu khóa chia sẻ dòng `couple`; kịch bản `ENDED` bắt đầu bằng `UPDATE` có điều kiện dòng đó (khóa ghi tới lúc commit) rồi đọc dữ liệu ở `READ_COMMITTED` |
| Chia tay | Một thao tác ghi (tặng sao, mở Bí mật, viết nhật ký, đổi Status…) đúng lúc người kia bấm chia tay | Thao tác hoặc hoàn tất trước khi `PAUSED`, hoặc bị từ chối với `COUPLE_PAUSED`. Cơ chế (chốt ở lát 4): mọi thao tác ghi khóa chia sẻ dòng `couple` rồi mới kiểm tra `ACTIVE`, trong cùng transaction với lệnh ghi |
| Chia tay | Hai người cùng bấm chia tay | Chỉ một lần chuyển `PAUSED`, ghi đúng một người bấm. Cơ chế (chốt ở lát 10): `UPDATE … WHERE status = 'ACTIVE'` không lấy khóa đọc trước (tránh hai bên cùng chờ nâng khóa); người sau nhận 0 dòng → `COUPLE_PAUSED` |
| Chia tay | `ENDED` chạy hai lần cùng lúc (job và lúc người dùng mở trang) | Mỗi người đúng một `Archive`, mỗi người một thông báo. Cơ chế (chốt ở lát 10): `UPDATE` có điều kiện `status = 'PAUSED' AND paused_at <= :cutoff`, bên thua nhận 0 dòng và dừng; UNIQUE(`couple_id`, `owner_id`) của `archive` là hàng rào cuối |
| Sự kiện | Tạo sự kiện thứ 100 ở hai tab cùng lúc (đang có 99) | Đúng một lượt thành công, lượt kia `EVENT_LIMIT_REACHED`; không bao giờ có 101. Cơ chế (chốt ở lát 6): khóa chia sẻ dòng `couple`, rồi khóa dòng `users` của chủ (`FOR UPDATE`), rồi mới đếm, ở `READ_COMMITTED` |
| Sự kiện | Job nhắc chạy hai lần (kể cả song song); chạy đúng lúc chủ sự kiện sửa / xóa sự kiện; đúng lúc chia tay | Mỗi bộ (sự kiện, mốc, số ngày trước) nhắc tối đa một lần; nhắc theo ngày gốc sau khi sửa, không nhắc sự kiện vừa xóa; cặp vừa `PAUSED` thì không nhắc (và không nhắc bù). Cơ chế (chốt ở lát 6): mỗi lượt nhắc một transaction `READ_COMMITTED`, khóa chia sẻ dòng `couple` → khóa dòng `event` rồi tính lại mốc → kiểm tra `event_reminder` → chèn `event_reminder` + `notification`; UNIQUE là hàng rào cuối |
| Thông báo | Hai lượt đồng ý cùng lúc hủy chung một lời mời (X→Y, T→X, W→T; Y đồng ý X trong khi T đồng ý W) | Cả hai thành công; mỗi thông báo có đúng khi thay đổi gây ra nó được commit. Cơ chế (chốt ở lát 9): thông báo chèn trong cùng transaction với `UPDATE` có điều kiện mà nó thắng; bảng `notification` không có khóa ngoại tới `users` nên không khóa ngầm dòng của người được báo |
| Ghép đôi | Đổi `pairCode` đúng lúc có người gửi yêu cầu bằng mã cũ | Yêu cầu dùng mã cũ hoặc tới trước khi đổi, hoặc thất bại theo BR-PR-5 |

### 7.3. Tác vụ định kỳ
Cần job chạy nền cho: hết hạn `PairRequest` (BR-PR-8), chuyển `PAUSED` → `ENDED` và tạo `Archive` (BR-BR-4), gửi nhắc Sự kiện (BR-EV-7, BR-EV-9).

**Mọi trạng thái phụ thuộc thời gian được suy ra từ dấu thời gian** (`createdAt + ttl`, `pausedAt + duration`, …) ở mọi kiểm tra nghiệp vụ; job **chỉ chốt** trạng thái vào CSDL (và tạo `Archive`, gửi thông báo), không phải nơi quyết định. Nhờ vậy job chạy trễ không làm sai luật. Job phải **chạy lại được an toàn** (idempotent): chạy hai lần không tạo hai `Archive` hay hai thông báo.

### 7.4. Gửi email
- Gửi qua **Gmail SMTP** (`smtp.gmail.com`, cổng 587, STARTTLS) bằng một **tài khoản Gmail riêng cho ứng dụng**, xác thực bằng **App Password** 16 ký tự (yêu cầu tài khoản bật xác minh 2 bước).
- Địa chỉ Gmail và App Password đọc từ **biến môi trường** (`MAIL_USERNAME`, `MAIL_PASSWORD`), không bao giờ commit vào repo.
- Gửi **bất đồng bộ** (`@Async`); lỗi gửi email chỉ ghi log, không làm hỏng nghiệp vụ. Thông báo trong web vẫn được tạo bình thường.
- Gửi qua một interface `EmailSender` để đổi nhà cung cấp sau này mà không sửa nghiệp vụ. Ở profile `dev`, cài đặt mặc định chỉ **ghi email ra log** thay vì gửi thật.
- Gmail cá nhân giới hạn khoảng 500 email/ngày, đủ cho quy mô đồ án.
- **Cách gửi (chốt ở lát 11):** loại thông báo nào được gửi email khai báo ở một chỗ (`NotificationType`, BR-NT-2). Email được gửi **sau khi** transaction tạo thông báo commit (rollback thì không có email; job chạy lại không chèn được `event_reminder` nên không gửi lần hai), trên một nhóm luồng riêng 2 luồng, hàng đợi 500 (`app.mail.*`): nhiều kết nối SMTP cùng lúc từ một tài khoản Gmail sẽ bị từ chối. Hàng đợi đầy thì bỏ email đó và ghi log. Gửi lỗi không thử lại; app tắt giữa lúc commit và lúc gửi thì mất email đó (thông báo trong web vẫn còn). SMTP có timeout (5 giây kết nối, 10 giây đọc/ghi) và bắt buộc STARTTLS.
- **Chọn cách gửi** bằng `MAIL_DELIVERY` (`app.mail.delivery`): `smtp` (mặc định, cần `MAIL_USERNAME`, `MAIL_PASSWORD`, thiếu thì app không khởi động) hoặc `log` (mặc định của profile `dev`). Ở chế độ `log`, log ghi tiêu đề và nội dung chữ của email, địa chỉ đã che (`l***@gmail.com`): ngoại lệ có chủ ý của luật "không log email, nội dung người dùng viết", vì chỉ dùng khi không gửi thật. Biến môi trường có thể đặt trong file `.env` ở thư mục gốc (đã nằm trong `.gitignore`).
- **Nội dung email nhắc** (câu chữ duyệt 19/12/2026): tiêu đề là câu thông báo bỏ dấu chấm cuối (vd. "Ngày mai là “Ngày yêu nhau” tròn 500 ngày"); thân thư "{tên} ơi," → câu thông báo → nút "Xem sự kiện" (mở trang Sự kiện, địa chỉ gốc `app.public-url`) → chân thư "Thư nhắc từ LoveSecret". Có bản HTML và bản chữ thường; mọi dữ liệu người dùng trong bản HTML được escape (tên sự kiện, tên hiển thị).
- **Giao diện email** (mẫu "Thư niêm sáp", chọn 19/12/2026): xem DESIGN-SYSTEM §9.
- **Rủi ro đã chấp nhận (ghi trong báo cáo):** bản đồ án không xác minh email (§9), nên nếu ai đó đăng ký bằng địa chỉ của người khác thì email nhắc của tài khoản đó tới chủ thật của địa chỉ. Thư chỉ có tên hiển thị, tên sự kiện và số ngày tới mốc, không có nội dung nhật ký hay Bí mật. Hướng phát triển: chỉ gửi thư nhắc tới địa chỉ đã xác minh.

## 8. Thứ tự cài đặt đề xuất

1. Khung dự án, kết nối MySQL, cấu hình (mục 6), múi giờ.
1a. **Mô hình dữ liệu tổng thể** (`docs/DATA-MODEL.md`): ERD và lý do thiết kế cho toàn bộ spec. Entity JPA và migration Flyway vẫn viết theo từng lát.
1b. **Hệ thống thiết kế** (làm một lần, trước giao diện lát 2): chọn hướng thị giác từ 2–3 bản phác, font hỗ trợ đầy đủ tiếng Việt (tự host), design token, component dùng chung, khung trang, trang styleguide.

Từ lát 2, mỗi lát gồm: **backend + test BR → file `http/<chức-năng>.http` để thử API → giao diện hoàn chỉnh** cho chức năng đó, chỉ ghép từ token/component của bước 1b, đủ các trạng thái rỗng / đang tải / lỗi / bị khóa khi `PAUSED`.
2. Tài khoản: đăng ký, đăng nhập, đăng xuất, đổi tên, đổi mật khẩu, khóa đăng nhập (5.1 BR-AC).
3. Ghép đôi (5.1) kèm test đồng thời.
4. Status (5.4) — lát đơn giản để dựng khung cho dữ liệu của cặp đôi.
5. Nhật ký (5.3) và Lưu (5.9) cho nhật ký.
6. Sự kiện (5.2) kèm bảng test tính mốc.
7. Tặng sao (5.5).
8. Bí mật (5.6) kèm test đồng thời.
9. Thông báo trong web (5.8), bổ sung dần vào các lát trên. Phần **ghi** (bảng `notification`, `NotificationApi.notify`) đã làm sớm ở lát 6 cho nhắc Sự kiện; lát 9 làm danh sách, chuông, đánh dấu đã đọc và nối các điểm phát còn lại.
10. Chia tay & Kỷ niệm (5.7).
11. Email nhắc Sự kiện.

## 9. Ngoài phạm vi
Ứng dụng di động; vai trò quản trị viên; mã hóa nội dung / mã hóa đầu-cuối; khóa web bằng PIN; nhắn tin, bình luận, thả cảm xúc; ảnh hoặc tệp đính kèm (mọi nội dung là văn bản); khôi phục dữ liệu cũ khi ghép đôi lại; thông báo đẩy (push) trên trình duyệt; **xác minh email (hệ quả với email nhắc: §7.4); quên / đặt lại mật khẩu; xóa tài khoản**; triển khai lên server thật (HTTPS).

## 10. Nhật ký quyết định

Ghi lại các quyết định đã chốt với người phát triển (dùng cho báo cáo đồ án). Quyết định mới thêm dòng mới; quyết định bị thay đổi thì ghi dòng mới và tham chiếu dòng cũ.

| Ngày | Chủ đề | Quyết định | Luật liên quan |
|---|---|---|---|
| 17/11/2026 | Giả định ban đầu | Xác nhận: đăng ký bằng email + mật khẩu; mốc theo ngày mỗi 100 ngày; Bí mật có tiêu đề hiển thị khi `SEALED`; được sửa/xóa Bí mật chưa mở; `PAUSED` vẫn đọc được và tạm dừng nhắc Sự kiện; được bỏ lưu và xóa Status | BR-AC-1, BR-EV-3, BR-SC-2/3/13, BR-BR-2, BR-DI-4, BR-ST-2 |
| 17/11/2026 | Hạn thời gian | Suy ra từ dấu thời gian, job chỉ chốt trạng thái; "3 ngày" = 72 giờ; giới hạn theo ngày dùng ngày lịch HCM | §5, BR-PR-8, BR-BR-3, §7.3 |
| 17/11/2026 | Phạm vi cần cặp đôi | Tài khoản, ghép đôi, thông báo, `Archive` không cần cặp; một người có thể có nhiều `Archive` | §5, BR-BR-7 |
| 17/11/2026 | Lưu | `SavedItem` là bản sao; lưu/bỏ lưu bất cứ lúc nào khi `ACTIVE`/`PAUSED`; Bí mật bị người viết xóa không vào `Archive` của người viết | 5.9, BR-SC-12, BR-BR-4 |
| 17/11/2026 | Đồng thời | Thêm 5 tình huống vào §7.2; cơ chế khóa phân tích khi làm từng lát | §7.2 |
| 17/11/2026 | Chống dò mã & quấy rối | Đếm cả lần gửi thất bại; chờ 24h sau khi bị từ chối; công tắc không nhận yêu cầu; giới hạn đổi mã 5 lần/ngày | BR-PR-6, BR-PR-12, BR-PR-13, BR-PC-3 |
| 17/11/2026 | Phân quyền | 404 cho dữ liệu không được thấy, 403 cho thao tác không được phép; bảng HTTP status ở §2 | §2, §7.1 |
| 17/11/2026 | Ví sao | Chỉ xem ví của mình; người tặng xem lịch sử đã tặng và số sao còn tặng được hôm nay | BR-SG-7 |
| 17/11/2026 | Tài khoản | Validate email/mật khẩu; thêm đăng xuất, đổi tên, đổi mật khẩu; khóa đăng nhập sau 5 lần sai; xác minh email, quên mật khẩu, xóa tài khoản ngoài phạm vi | BR-AC-3…5, §9 |
| 17/11/2026 | Sự kiện | Ngày gốc 1900 → hôm nay; tối đa 100/người; nhắc lúc 08:00, đúng D-3/D-1, không nhắc bù, không nhắc trùng | BR-EV-8, BR-EV-9 |
| 17/11/2026 | Bí mật | Giá tối đa 1000; tiêu đề tùy chọn, sửa được trước khi mở; được sửa nội dung khi `SEALED` | BR-SC-2/3/14 |
| 17/11/2026 | Thông báo | Thêm thông báo `ENDED`, yêu cầu hết hạn / tự hủy; thông báo chỉ chứa chữ, giữ lại sau `ENDED`; hỏi lại mỗi 30 giây | 5.8, BR-NT-4/5 |
| 17/11/2026 | Độ dài văn bản | Chuẩn hóa NFC, đếm code point; `utf8mb4`; bỏ `pair.code-length` khỏi cấu hình | §6 |
| 17/11/2026 | Môi trường | Chạy local (HTTP), email ở `dev` ghi ra log; HTTPS khi triển khai thật | §2, §7.1 |
| 17/11/2026 | Công nghệ | Thêm Flyway (migration SQL viết tay); Testcontainers MySQL cho test đồng thời; frontend HTML/CSS/JS tĩnh | §2 |
| 17/11/2026 | Đếm emoji | Giữ cách đếm theo code point; emoji ghép có thể tính nhiều ký tự (không đếm theo grapheme) | §6 |
| 17/11/2026 | Giao diện | Làm hệ thống thiết kế một lần (bước 1b); mỗi lát: API + test → file `.http` → giao diện hoàn chỉnh dùng component chung | §8 |
| 21/11/2026 | Mô hình dữ liệu | Thêm bước 1a (`docs/DATA-MODEL.md`). `Archive` sao chép nội dung, không tham chiếu bản gốc; rút lại Bí mật thì xóa giá; `SavedItem`/`Archive` lưu tác giả theo id, hiển thị tên hiện tại; ba giới hạn theo ngày dùng chung bảng đếm `daily_quota` | §8, BR-SC-5, BR-SV-1, BR-BR-4, BR-PR-6, BR-PC-3, BR-SG-2 |
| 24/11/2026 | Tài khoản (lát 2) | Đang khóa trả `LOGIN_LOCKED` kèm số phút (chấp nhận lộ email có tồn tại vì đăng ký vốn đã lộ; chấp nhận rủi ro người kia cố tình khóa 15 phút); mật khẩu ≤ 72 byte, không trim, NFC; email ASCII; đăng ký xong đăng nhập luôn; đổi mật khẩu đăng xuất mọi phiên/thiết bị khác, sai mật khẩu cũ tính vào bộ đếm khóa | BR-AC-1, BR-AC-3…5 |
| 24/11/2026 | Duy trì đăng nhập | Không dùng refresh token kiểu JWT; giữ session cookie 30 phút không hoạt động + "ghi nhớ đăng nhập" 30 ngày bằng token xoay vòng, lưu băm, phát hiện dùng lại | BR-AC-6, §6 |
| 24/11/2026 | Quy ước API | URL REST (`/api/users`, `/api/sessions`); module gọi nhau qua `<module>.api`; lỗi chia hai nhóm message, `fields` cho mọi lỗi gắn ô nhập, `traceId` cho 5xx; danh sách phân trang bằng con trỏ; không bọc response thành công | §2 |
| 24/11/2026 | Giới hạn độ dài ở giao diện | Frontend ghi thẳng giới hạn (`data-max`, câu gợi ý) trong HTML, không có API cấu hình công khai; server là nơi quyết định, giao diện lệch thì vẫn bị chặn đúng ở server | §6, BR-AC-3 |
| 24/11/2026 | Ghép đôi (lát 3) | Lần gửi sai định dạng hoặc bị chặn vì trạng thái của chính người gửi (BR-PR-1/2/3) không tính vào giới hạn ngày; "Từ chối tất cả" = từ chối từng lời mời (đều bị chờ 24h); người gửi thấy tên người nhận khi gửi thành công, không ai thấy email; lời mời quá hạn trả về `EXPIRED`, danh sách chỉ gồm lời mời còn hạn; job chốt `EXPIRED` mỗi 10 phút; thông báo ghép đôi nối vào ở lát 9; lần gửi mà trạng thái người gửi đổi ngay giữa chừng vẫn bị đếm (race hiếm, chấp nhận) | BR-PR-6, BR-PR-8, BR-PR-12, BR-PR-14, §6 |
| 24/11/2026 | Thông báo cho người dùng | Thông báo phải nói đúng trường hợp đang xảy ra; chỉ gộp nhiều trường hợp vào một câu khi một luật bảo mật/riêng tư yêu cầu (BR-AC-5, BR-PR-5, 404). Mã ghép đôi sai định dạng nêu rõ các ký tự bị loại; lời mời không còn chờ trả lời báo đúng trạng thái, riêng "đã bị hủy" không nói lý do | BR-PC-1, BR-PR-15 |
| 01/12/2026 | Status (lát 4) | Chuẩn hóa như §6, chỉ khoảng trắng bị từ chối; đặt lại tính lại 24h; hết hạn thì cả hai người đều không thấy; xóa lũy đẳng, bị chặn khi `PAUSED`; Status ở trang chủ, là mây suy nghĩ trên tên mỗi người (chữ nằm giữa mây), không có trang riêng; xóa Status không hỏi lại (không phải nội dung có giá trị); mọi thao tác ghi dữ liệu cặp đôi khóa chia sẻ dòng `couple` trước khi kiểm tra `ACTIVE` | BR-ST-1…3, BR-BR-2, §2, §7.2 |
| 01/12/2026 | Nhật ký & Lưu (lát 5) | Người viết thấy trang `EDITABLE` của mình trên dòng thời gian kèm thời gian còn sửa (theo giờ server); sửa/thu hồi trang người kia: 404 khi còn `EDITABLE`, `NOT_AUTHOR` khi đã `PUBLISHED`; thêm mã `DIARY_EDIT_WINDOW_CLOSED`, `ALREADY_SAVED`, `CANNOT_SAVE_OWN`; lưu đúng lúc sửa/thu hồi được chặn bằng khóa dòng `diary_entry` (thêm một dòng §7.2), lưu/bỏ lưu vẫn khóa chia sẻ dòng `couple` nhưng chấp nhận cả `PAUSED`; trang Đã lưu sắp mới lưu gần nhất trước; điều hướng chỉ hiện trang đã có; icon mới của lát lấy từ thư viện giấy phép MIT/Apache | BR-DI-2…4, BR-SV-1…3, BR-BR-2, §2, §7.2 |
| 01/12/2026 | Nhật ký: sửa sau khi người kia đã lưu (lát 5) | Sửa/thu hồi bị từ chối vì người kia vừa lưu trang thì thông báo nói đúng lý do đó, không nói "đã qua 5 phút". Nhật ký là phần công khai giữa hai người (khác Bí mật), nên người viết biết trang đã được lưu không lộ gì cần giữ kín | BR-DI-3 |
| 01/12/2026 | Icon và hình nhật ký (lát 5) | Người phát triển chọn bằng ảnh so sánh: `i-quill` từ Tabler (MIT), `i-undo` từ Lucide (ISC, tương đương MIT nên cũng được dùng), `i-book-open` từ Oreo Doodle (MIT, nét vẽ tay); hình sổ nhật ký còn trắng tự sinh bằng hình học (Icons8 chỉ có tranh phẳng nhiều màu, không hợp nét mực). Giấy phép ghi ở `img/LICENSE-icons.txt` | §8 |
| 04/12/2026 | Nhật ký: đăng ngay và viết lại (sửa lát 5) | Thêm nút **Đăng ngay** (bỏ qua thời gian còn lại, `PUBLISHED` luôn; bấm khi đã `PUBLISHED` vẫn thành công) và **Viết lại** (trang về trạng thái mới `DRAFT`: dừng đếm giờ, chỉ người viết thấy, sửa bao lâu cũng được). Đăng lại từ `DRAFT` cho 5 phút mới, thời điểm viết đổi thành lúc đăng lại (trang lên đầu dòng thời gian); trang `DRAFT` ghim ở khu "Đang viết" trên dòng thời gian. Trạng thái suy ra từ một mốc `publishAt` thay vì `createdAt + 5 phút`; một thao tác không được coi là xảy ra trước lần thay đổi trang gần nhất | §3, §4.3, BR-DI-2, BR-DI-3, BR-DI-6…8, BR-BR-2, §7.1, §7.2 |
| 05/12/2026 | Nhật ký: lưu nháp từ ô viết (sửa lát 5) | Cạnh nút Viết có nút **Lưu nháp**: tạo thẳng trang `DRAFT` bằng `POST /api/diary-entries/drafts`, không ghép "viết rồi viết lại" thành hai request (nếu request thứ hai lỗi, trang kẹt ở `EDITABLE` và tự hiện cho người kia sau 5 phút). Kiểm tra nội dung, khóa cặp đôi và `PAUSED` như viết | BR-DI-8, BR-BR-2 |
| 05/12/2026 | Sự kiện (lát 6) | Làm luôn job nhắc + thông báo trong web ở lát 6 (phần ghi của `notification` làm sớm; chuông, danh sách, đã đọc để lát 9; email để lát 11). Thêm cách đếm **Sinh nhật** (`BIRTHDAY`). Luật hiển thị BR-EV-10: con dấu ghi thời gian đã qua (số đã tròn tính theo chính các mốc), dòng dưới ghi số ngày còn tới mốc tiếp theo; `MONTH`/`YEAR` chưa tròn 1 đơn vị thì đếm ngày. Danh sách xếp mốc gần nhất trước. Ô ngày gốc gồm ba ô ngày / tháng / năm. Giọng văn ngọt ngào, trang trọng, ít chữ, không liệt kê kiểu "quen nhau từ ngày 20/12". Thêm mã `EVENT_LIMIT_REACHED`; giá trị sai kiểu trong JSON (cách đếm không có, ngày không có thật) báo lỗi theo ô | BR-EV-2, BR-EV-8…10, BR-NT-1, §2, §8 |
| 05/12/2026 | Đồng thời Sự kiện (lát 6) | Tạo sự kiện khóa dòng `users` của chủ trước khi đếm (thứ tự `couple` → `users`); job nhắc mỗi lượt một transaction, khóa `couple` → `event`, tính lại mốc từ dòng mới nhất, UNIQUE `event_reminder` là hàng rào cuối; không dùng `INSERT … ON DUPLICATE KEY` vì Connector/J báo 1 dòng cả khi trùng nên không biết có cần tạo thông báo hay không. Thêm hai dòng vào §7.2 | BR-EV-8, BR-EV-9, BR-BR-2, §7.2, §7.3 |
| 05/12/2026 | Tặng sao (lát 7) | Ví sao tạo bằng `INSERT … ON DUPLICATE KEY UPDATE` ở lượt nhận đầu tiên, không tạo lúc ghép đôi (tránh `pairing` phụ thuộc `star`, không cần migration bù ví); chưa có ví = 0 sao. Chỉ lượt tặng thành công được tính vào 10 sao/ngày (tiêu quota chung transaction với lượt tặng); thông báo 429 nói số sao còn lại. Lịch sử có hai tab "Nhận được" / "Đã tặng"; giao diện ở trang Bí mật (tên hiển thị đồng bộ tiếng Việt, đường dẫn vẫn `/secret/secret.html`), xem chi tiết một lượt tặng trong modal có nền mờ (modal dùng chung, lát 8 dùng cho Bí mật). Thêm mã `STAR_DAILY_LIMIT`; tham số query sai kiểu (vd. `direction`) báo lỗi theo ô; ô số nguyên nhận số thập phân (vd. 2.7 sao) thì báo lỗi theo ô, không tự làm tròn | BR-SG-1…8, §2 |
| 06/12/2026 | Bí mật (lát 8) | Mở lại Bí mật đã mở thì thành công, trả nội dung, không trừ sao; Bí mật của người kia xếp theo lúc đặt giá (thêm cột `sealed_at`), của mình theo lúc viết; đặt giá lần đầu không thông báo. Đề xuất được đồng ý cùng kế hoạch: người viết không biết người đọc đã lưu hay chưa; đổi sang đúng giá cũ không làm gì, không thông báo; rút lại khi đã `PRIVATE` vẫn thành công; thời điểm viết của bản lưu / `Archive` là lúc viết. Mở khóa dòng `secret` rồi kiểm tra trên dòng đã khóa (thay cho `UPDATE` có điều kiện) để thông báo nói đúng lý do; thứ tự khóa `couple` → `secret` → `star_wallet` → `saved_item`. Thêm mã `NOT_ENOUGH_STARS`, `SECRET_ALREADY_OPENED`, `SECRET_NOT_OPENED`; `NOT_AUTHOR` dùng chung cho nhật ký và Bí mật nên câu chữ thành chung | BR-SC-2…12, BR-SV-1, §2, §7.2 |
| 17/12/2026 | Thông báo (lát 9) | Danh sách thông báo ở trang riêng; bấm một thông báo thì đánh dấu đã đọc rồi sang trang theo loại. Lời mời tự hủy (BR-PR-10) chỉ báo cho người gửi ngoài cặp vừa ghép; người gửi tự hủy thì không ai nhận. "Đã đọc hết" nhận `upToId` để thông báo vừa tới không bị đánh dấu khi chưa thấy. Bỏ khóa ngoại `notification.user_id → users` (V16): chèn thông báo cho người thứ ba lúc đồng ý từng làm hai lượt đồng ý cùng lúc deadlock (khóa đọc ngầm dòng `users` sau khóa `pair_request`); thêm một dòng vào §7.2. Duyệt năm câu thông báo ghép đôi. Giao diện chọn hướng "Sổ tay" trong 2 bản phác: danh sách chia "Hôm nay" / "Trước đó", mỗi dòng có hình theo chức năng và chấm mực khi chưa đọc; trạng thái rỗng "Chưa có thông báo nào" | BR-NT-3, BR-NT-5, BR-PR-10, §7.2 |
| 18/12/2026 | Chia tay & Kỷ niệm (lát 10) | Nút "Chia tay" ở trang Tài khoản; `Archive` hiện tên "Kỷ niệm"; mỗi kho hai tab "Nhật ký" / "Bí mật", cũ trước. Thêm mã `RESTORE_NOT_ALLOWED` (403), `RESTORE_WINDOW_CLOSED` (409); khôi phục khi đã `ACTIVE` thành công, không đổi gì. Cặp `PAUSED` quá 72 giờ coi như `ENDED` ở mọi kiểm tra; việc ghi `ENDED` (tạo kho, xóa dữ liệu) chạy ở các điểm vào chưa mở transaction (mở trang, danh sách Kỷ niệm, gửi/đồng ý lời mời) thay vì bên trong `CoupleAccessService`, để không bao giờ chạy lồng trong transaction đang giữ khóa. Thêm cấu hình `breakup.end-check-interval` (10 phút). Duyệt ba câu thông báo chia tay | BR-BR-3, BR-BR-9, §3, §6, §7.2, §7.3 |
| 19/12/2026 | Email nhắc Sự kiện (lát 11) | Email gửi sau commit qua `@TransactionalEventListener(AFTER_COMMIT)` + `@Async` trên nhóm luồng riêng (2 luồng, hàng đợi 500), lỗi chỉ ghi log, không thử lại, không dùng bảng outbox (§7.4). Chỉ gửi email, không thêm gì trên giao diện web. Chạy thử bằng cách đặt `EVENT_REMINDER_TIME`, không thêm endpoint chỉ cho `dev`, không có file `.http`. Chế độ `log` ở `dev` ghi tiêu đề + nội dung, che địa chỉ. Câu chữ thư theo §7.4 | BR-EV-7, BR-NT-2, §7.4 |
| 19/12/2026 | Giao diện email nhắc (lát 11 bước C) | Chọn mẫu "Thư niêm sáp" trong 2 mẫu (mẫu kia là "Bưu thiếp"): ruy băng ngang với dấu sáp ở giữa, tên "LoveSecret" viết tay, mọi chữ canh giữa. Kích thước theo token. Phần viết tay là ảnh PNG đính kèm trong thư (`cid:`), vì email không có web font. Không dùng Georgia vì font này thiếu dấu chồng (ắ, ế) | §7.4, DESIGN-SYSTEM §9 |
| 18/12/2026 | Chia tay & Kỷ niệm – giao diện (lát 10) | Chọn hướng "Ruy băng lỏng, bó thư" (từ 2 bản phác): khi tạm ngưng ruy băng thành nét đứt, banner dưới dấu cặp đôi; mỗi kho Kỷ niệm là một bó thư; Bí mật trong kho là phong thư như trang Bí mật. Tab "Nhật ký" / "Bí mật" không ghi số mục; icon và chữ canh giữa cùng dòng | BR-BR-9 |
| 06/12/2026 | Bí mật – giao diện (lát 8) | Khung phong thư hướng "Sáp hoa và tem sao" (chọn từ 3 bản phác); hai tab "Của {tên}" / "Của bạn" trên trang Bí mật; giá mặc định 10 sao; hỏi lại trước khi mở, không hỏi lại khi rút lại; bấm phong thư của mình thì sửa, không có nút "Sửa" riêng; trang chủ báo có Bí mật đang chờ mở, không đếm; trang Đã lưu trống đổi thành "Chưa lưu gì" | BR-SC-15 |
| 19/12/2026 | Duyệt cuối: email chưa xác minh | Giữ "xác minh email" ngoài phạm vi (§9); ghi rõ rủi ro email nhắc có thể tới người không phải chủ tài khoản, nội dung thư giới hạn ở tên hiển thị, tên sự kiện, số ngày | §7.4, §9 |
| 22/12/2026 | Tài liệu API | Thêm Swagger UI để xem và gọi thử API khi bảo vệ đồ án, chỉ bật ở profile `dev` vì tài liệu liệt kê toàn bộ API. Dùng springdoc 3.2.0 vì bản này xây trên đúng Spring Boot 4.1.2 (3.3.0 cần 4.2.0). Tài liệu có chuỗi filter bảo mật riêng, không nới luật "từ chối mặc định" của chuỗi chính. Endpoint nhóm theo module; đăng xuất khai báo thêm bằng tay vì do filter của Spring Security xử lý | §2 |
