# LoveSecret — Đặc tả chức năng cho cài đặt

> **Tài liệu này là nguồn sự thật duy nhất về chức năng của LoveSecret.**
> Khi cài đặt: làm đúng các luật nghiệp vụ (`BR-…`) và tiêu chí hoàn thành ở đây. Gặp chỗ mơ hồ hoặc mâu thuẫn → dừng lại và hỏi người phát triển, rồi cập nhật tài liệu này. Mọi chức năng nằm ngoài tài liệu đều thuộc mục **9. Ngoài phạm vi** cho đến khi được thêm vào đây.

---

## 1. Bối cảnh

**Sản phẩm.** LoveSecret là web app riêng tư cho **cặp đôi**. Hai người ghép đôi bằng mã, rồi dùng 4 chức năng: **Sự kiện** (đếm ngày, nhắc kỷ niệm — riêng tư từng người), **Nhật ký** (dòng thời gian chung, viết là vĩnh viễn), **Status** (một dòng trạng thái 24h), **Secret** (tặng sao cho điều tốt người kia làm; dùng sao để mở Bí mật của người kia). Khi chia tay có 3 ngày tạm ngưng, sau đó mỗi người còn lại một kho sao lưu chỉ đọc.

**Tinh thần sản phẩm.** Chậm, chân thành, tích cực: sao chỉ được tặng, không bị trừ; điều giận dỗi được viết vào Bí mật; những gì người ta trân trọng *lưu lại* thì còn mãi, phần còn lại đi theo mối quan hệ.

**Bối cảnh dự án.** Đồ án môn Project 1 (HCMUS), một người làm, khoảng 4–5 tuần (bắt đầu 10/11/2026). Người phát triển là sinh viên đang học Java Spring Boot, hướng tới vị trí Backend Engineer; mục tiêu kèm theo là hiểu sâu backend (thiết kế CSDL, transaction, xử lý đồng thời) để đưa vào CV.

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
| CSDL | **MySQL** |
| Frontend | **File tĩnh HTML/CSS/JS, render phía client (CSR)**, gọi REST API bằng `fetch`. Đặt trong `src/main/resources/static/`, do chính ứng dụng Spring Boot phục vụ → cùng origin với API, không cần CORS |
| API | REST, JSON, mọi endpoint dưới `/api/**` |
| Xác thực | **Session cookie** của Spring Security (HttpOnly), đăng nhập qua API JSON; bật CSRF với token trong cookie để JS gửi kèm header. Lý do: frontend cùng origin nên session đơn giản và an toàn hơn JWT lưu ở `localStorage` |
| Mật khẩu | Băm bằng BCrypt |
| Gửi email | Gmail SMTP qua `spring-boot-starter-mail` (`JavaMailSender`) — chi tiết ở mục 7.4 |
| Múi giờ nghiệp vụ | **`Asia/Ho_Chi_Minh`** cho mọi phép tính "ngày" (giới hạn sao theo ngày, đếm sự kiện, nhắc nhở) |

Các con số nghiệp vụ nằm ở **cấu hình** (mục 6), không viết cứng trong code. Java 25 / Spring Boot 4.1.2 có thể hạ phiên bản nếu một dependency không tương thích — hỏi người phát triển trước khi đổi.

**Lưu ý Spring Boot 4** (khác nhiều ví dụ Spring Boot 3 trên mạng; kiểm tra tài liệu chính thức khi không chắc):
- Jackson 3 là mặc định: package `tools.jackson.*` thay cho `com.fasterxml.jackson.*` (riêng annotation vẫn ở `com.fasterxml.jackson.annotation`).
- Hibernate 7, Spring Security 7, Jakarta EE 11 (`jakarta.*`).
- Test: dùng `@MockitoBean` thay cho `@MockBean`.

**Định dạng lỗi API** thống nhất, để frontend hiển thị được: HTTP status phù hợp + body `{"code": "SECRET_PRICE_CHANGED", "message": "<câu tiếng Việt cho người dùng>"}`. `code` là hằng số ổn định cho từng lỗi nghiệp vụ.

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
| Status | `Status` | Một dòng chữ ngắn của một người, hết hạn sau 24h |
| Sao | `star` | Đơn vị tặng cho người kia; dùng để mở Bí mật |
| Lượt tặng sao | `StarGift` | Một lần tặng: số sao + lời nhắn |
| Ví sao | `StarWallet` | Số dư sao (`balance`) và tổng sao từng nhận (`totalReceived`) của một người trong cặp |
| Bí mật | `Secret` | Nội dung viết trong chức năng Secret, ẩn với người kia cho đến khi được mở |
| Giá | `price` | Số sao cần tiêu để mở một `Secret` |
| Lưu | `SavedItem` | Một người giữ lại một `DiaryEntry` hoặc một `Secret` đã mở **của người kia** |
| Tạm ngưng | `Couple.PAUSED` | 3 ngày sau khi một người bấm chia tay |
| Sao lưu | `Archive` | Kho **chỉ đọc** còn lại cho mỗi người sau khi cặp đôi `ENDED` |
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
(viết) → EDITABLE ──(hết 5 phút)──→ PUBLISHED   (vĩnh viễn: không sửa, không xóa)
         EDITABLE ──(người viết thu hồi)──→ bị xóa hẳn
```

### 4.4. `Secret`
```
(viết) → PRIVATE ──(đặt giá)──→ SEALED ──(người kia tiêu đủ sao)──→ OPENED
                  ←─(rút lại)──
```
Ở mọi trạng thái, người viết có thể xóa (xem BR-SC-11 đến BR-SC-13 cho hậu quả với người đọc).

## 5. Chức năng

Mỗi chức năng gồm: luật nghiệp vụ (`BR-…`) và tiêu chí hoàn thành. **Mọi chức năng 5.2–5.7 chỉ dùng được khi người dùng thuộc một `Couple` `ACTIVE`** (riêng `PAUSED` theo luật 5.7). Mọi truy cập dữ liệu phải kiểm tra người gọi là thành viên của cặp đôi sở hữu dữ liệu đó.

### 5.1. Tài khoản & ghép đôi

**Tài khoản**
- **BR-AC-1** Đăng ký bằng email + mật khẩu + tên hiển thị; đăng nhập bằng email + mật khẩu. Email là duy nhất (cần cho email nhắc sự kiện).
- **BR-AC-2** Khi tạo tài khoản, sinh `pairCode`.

**Mã ghép đôi**
- **BR-PC-1** `pairCode` gồm 8 ký tự lấy từ bảng chữ in hoa + số, **bỏ các ký tự dễ nhầm** `0 O 1 I L`; sinh bằng `SecureRandom`; duy nhất toàn hệ thống. Hiển thị dạng `K7M2-QX9P`; khi nhập, chấp nhận có/không dấu gạch, không phân biệt hoa thường.
- **BR-PC-2** Người dùng có thể **đổi mã mới**; mã cũ hết hiệu lực ngay.

**Gửi yêu cầu** — chỉ thành công khi **tất cả** điều kiện sau đúng:
- **BR-PR-1** Người gửi không thuộc `Couple` `ACTIVE`/`PAUSED`.
- **BR-PR-2** Người gửi không có `PairRequest` gửi đi nào đang `PENDING`.
- **BR-PR-3** Người gửi không có `PairRequest` gửi đến mình nào đang `PENDING` (phải xử lý hết trước; có nút **"Từ chối tất cả"**).
- **BR-PR-4** Mã tồn tại, không phải mã của chính mình, và chủ mã không thuộc `Couple` `ACTIVE`/`PAUSED`.
- **BR-PR-5** Khi BR-PR-4 thất bại, chỉ trả về một thông báo chung **"Không thể gửi yêu cầu tới mã này"**, để không lộ việc mã có tồn tại hay người đó đã có cặp.
- **BR-PR-6** Giới hạn số lần gửi yêu cầu mỗi ngày cho mỗi người (cấu hình `pair.request.daily-limit`), chống dò mã.

**Xử lý yêu cầu**
- **BR-PR-7** Người gửi được **hủy** yêu cầu `PENDING` của mình.
- **BR-PR-8** Yêu cầu `PENDING` quá **3 ngày** → `EXPIRED`.
- **BR-PR-9** Người chưa có cặp có thể nhận **nhiều** yêu cầu cùng lúc; đồng ý hoặc từ chối từng cái.
- **BR-PR-10** Đồng ý → tạo `Couple` `ACTIVE`; **mọi `PairRequest` `PENDING` khác liên quan đến một trong hai người** (gửi đi hoặc gửi đến) chuyển `CANCELLED`.
- **BR-PR-11** Lúc đồng ý, kiểm tra lại toàn bộ điều kiện trong cùng transaction: yêu cầu vẫn `PENDING`, cả hai người vẫn chưa có cặp.

**Hoàn thành khi:**
- [ ] Hai tài khoản mới ghép đôi được qua mã; mỗi người thuộc đúng một `Couple`.
- [ ] Mọi điều kiện BR-PR-1…6 bị vi phạm đều bị từ chối, với thông báo đúng BR-PR-5.
- [ ] Các tình huống đồng thời ở mục 7.2 (ghép đôi) có test và không bao giờ tạo hai cặp cho một người.

### 5.2. Sự kiện (`Event`)
- **BR-EV-1** Mỗi `Event` thuộc **một người** và **chỉ người đó thấy** (giữ bất ngờ).
- **BR-EV-2** Trường: tên, ngày gốc, cách đếm `countType` ∈ {`DAY`, `MONTH`, `YEAR`}. Người tạo được sửa, xóa.
- **BR-EV-3** **Đếm theo ngày:** ngày gốc là **ngày 1**. Ngày thứ N hôm nay = `ChronoUnit.DAYS.between(ngàyGốc, hômNay) + 1`. Mốc là mỗi **100 ngày** (`event.day-milestone-step`): mốc 100 ngày = ngày gốc + 99 ngày.
- **BR-EV-4** **Đếm theo tháng / năm:** mốc thứ n = `ngàyGốc.plusMonths(n)` / `ngàyGốc.plusYears(n)`, **luôn tính từ ngày gốc**, không cộng nối tiếp từ mốc trước.
- **BR-EV-5** Tháng đích không có ngày đó → **ngày cuối tháng** (hành vi mặc định của `LocalDate.plusMonths/plusYears`).
- **BR-EV-6** "Hôm nay" tính theo `Asia/Ho_Chi_Minh`.
- **BR-EV-7** Nhắc **trước 3 ngày và trước 1 ngày** mỗi mốc (`event.reminder-days-before`): tạo `Notification` trong web **và** gửi **email**.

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
- **BR-DI-2** Trong **5 phút** đầu (`diary.edit-window`) trang ở trạng thái `EDITABLE`: người viết được **sửa** hoặc **thu hồi** (xóa hẳn); **chỉ người viết thấy**.
- **BR-DI-3** Hết 5 phút → `PUBLISHED`: hiện cho người kia; **không ai sửa hay xóa được nữa**. Trạng thái được suy ra từ thời điểm tạo; mọi thao tác sửa/thu hồi kiểm tra thời gian ở phía server.
- **BR-DI-4** Người đọc có nút **lưu** (`SavedItem`) cho trang `PUBLISHED` của người kia; có thể bỏ lưu khi cặp đôi còn `ACTIVE`/`PAUSED`.
- **BR-DI-5** Nhật ký chỉ có viết và đọc: không bình luận, không thả cảm xúc, không chat.

**Hoàn thành khi:**
- [ ] Sửa/thu hồi thành công trong 5 phút và bị từ chối sau 5 phút.
- [ ] Người kia không thấy trang `EDITABLE` qua bất kỳ API nào.

### 5.4. Status
- **BR-ST-1** Chữ tự do, tối đa **60 ký tự** (`status.max-length`).
- **BR-ST-2** Hiển thị cho người kia; **hết hạn sau 24h** (`status.ttl`) kể từ lúc đặt. Đặt status mới thay status cũ; người dùng có thể xóa status của mình.
- **BR-ST-3** Không lưu lịch sử: chỉ tồn tại status hiện tại.

**Hoàn thành khi:**
- [ ] Status quá 24h không còn hiển thị; status dài hơn 60 ký tự bị từ chối.

### 5.5. Secret — tặng sao (`StarGift`, `StarWallet`)
- **BR-SG-1** Một người tặng sao **cho người kia** trong cặp, mỗi lần gồm **số sao ≥ 1** và **lời nhắn bắt buộc**.
- **BR-SG-2** Tổng sao một người tặng trong một ngày (theo `Asia/Ho_Chi_Minh`) **≤ 10** (`star.daily-limit`). Số chưa tặng hết **không cộng dồn**.
- **BR-SG-3** Tặng sao cộng vào `balance` **và** `totalReceived` của người nhận.
- **BR-SG-4** Sao chỉ được tặng; không có thao tác trừ hay lấy lại sao.
- **BR-SG-5** Người nhận xem được lịch sử các lượt tặng kèm lời nhắn.
- **BR-SG-6** Người nhận được `Notification` khi được tặng sao.

**Hoàn thành khi:**
- [ ] Tặng vượt giới hạn ngày bị từ chối, kể cả khi hai lượt tặng gửi cùng lúc (mục 7.2).

### 5.6. Secret — Bí mật (`Secret`)

**Viết & đặt giá**
- **BR-SC-1** Mỗi người tự viết `Secret` (văn bản). Mới tạo là `PRIVATE`: **người kia không biết nó tồn tại**.
- **BR-SC-2** Đặt **giá** (số nguyên ≥ 1) → `SEALED`: người kia thấy Bí mật tồn tại, thấy tiêu đề (nếu có) và giá, **không thấy nội dung**.

**Trước khi mở**
- **BR-SC-3** Người viết được sửa nội dung khi `PRIVATE` hoặc `SEALED`.
- **BR-SC-4** Người viết được **đổi giá** (tăng hoặc giảm) khi `SEALED`; người kia nhận `Notification`.
- **BR-SC-5** Người viết được **rút lại**: `SEALED` → `PRIVATE`.

**Mở**
- **BR-SC-6** Người kia mở được khi `balance ≥ price`. Mở là **ngay lập tức**, không cần người viết duyệt.
- **BR-SC-7** Mở là một thao tác nguyên tử: trừ `balance` đúng bằng giá, chuyển `OPENED`, ghi thời điểm mở. `totalReceived` giữ nguyên.
- **BR-SC-8** Yêu cầu mở mang theo **giá người đọc đã thấy**; nếu giá hiện tại khác (vừa bị đổi) hoặc Bí mật không còn `SEALED` → từ chối, người đọc thấy trạng thái mới.
- **BR-SC-9** Người viết nhận `Notification` khi Bí mật bị mở.

**Sau khi mở**
- **BR-SC-10** Nội dung **không sửa được nữa**. Sao đã tiêu không hoàn lại trong mọi trường hợp.
- **BR-SC-11** Người đọc chọn **lưu** (`SavedItem`) hoặc không.
- **BR-SC-12** Người viết vẫn **xóa** được. Nếu người đọc **đã lưu** → người đọc vẫn đọc được bản của mình mãi. Nếu **chưa lưu** → Bí mật biến mất với cả hai.
- **BR-SC-13** Xóa Bí mật `PRIVATE` hoặc `SEALED` thì biến mất hẳn.

**Hoàn thành khi:**
- [ ] Người kia không đọc được nội dung `PRIVATE`/`SEALED`, và không biết `PRIVATE` tồn tại, qua bất kỳ API nào.
- [ ] Mở trừ đúng số sao một lần, kể cả khi bấm mở hai lần liên tiếp hoặc đổi giá đúng lúc mở (mục 7.2).
- [ ] Kịch bản BR-SC-12 (lưu rồi bị xóa / chưa lưu rồi bị xóa) có test.

### 5.7. Chia tay & sao lưu (`Couple.PAUSED`, `Archive`)
- **BR-BR-1** **Một người** bấm chia tay là đủ, có bước xác nhận → `PAUSED`, ghi người bấm. Người kia nhận `Notification`.
- **BR-BR-2** Khi `PAUSED`: hai người vẫn **đọc** được dữ liệu hiện có; thao tác **duy nhất** được phép là **lưu** (`SavedItem`) trang nhật ký / Bí mật đã mở của người kia. Mọi thao tác ghi khác bị từ chối (viết, sửa, tặng sao, mở Bí mật, đổi giá, đổi Status, sửa Sự kiện). Nhắc Sự kiện tạm dừng.
- **BR-BR-3** Trong 3 ngày (`breakup.pause-duration`), **chỉ người bấm chia tay** được **khôi phục** → `ACTIVE`; người kia nhận `Notification`.
- **BR-BR-4** Đủ 3 ngày → `ENDED`. Mỗi người nhận một `Archive` **chỉ đọc** gồm:
  - mọi `DiaryEntry` và `Secret` **do chính mình viết** (mọi trạng thái);
  - mọi `DiaryEntry` và `Secret` **của người kia mà mình đã lưu**.
- **BR-BR-5** Mọi dữ liệu khác của cặp đôi bị **xóa**: `Event`, `StarWallet` (số dư và tổng), `StarGift`, `Status`, phần nhật ký và Bí mật không thuộc BR-BR-4.
- **BR-BR-6** Sau `ENDED`, hai người lại tự do ghép đôi (với nhau hoặc người khác) như tài khoản mới; cặp đôi mới bắt đầu dữ liệu trống. `Archive` cũ vẫn đọc được.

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

## 6. Cấu hình

Các giá trị dưới đây đặt trong `application.yml` (hoặc tương đương), đổi được mà không sửa code.

| Khóa | Giá trị | Dùng ở |
|---|---|---|
| `star.daily-limit` | 10 | BR-SG-2 |
| `diary.edit-window` | 5 phút | BR-DI-2 |
| `status.max-length` | 60 ký tự | BR-ST-1 |
| `status.ttl` | 24 giờ | BR-ST-2 |
| `pair.code-length` | 8 | BR-PC-1 |
| `pair.request.ttl` | 3 ngày | BR-PR-8 |
| `pair.request.daily-limit` | *đề xuất 10* | BR-PR-6 |
| `breakup.pause-duration` | 3 ngày | BR-BR-3 |
| `event.reminder-days-before` | 3, 1 | BR-EV-7 |
| `event.day-milestone-step` | 100 ngày | BR-EV-3 |
| `app.timezone` | `Asia/Ho_Chi_Minh` | mọi phép tính ngày |
| `limits.display-name` | 50 ký tự | BR-AC-1 |
| `limits.event-name` | 100 ký tự | BR-EV-2 |
| `limits.diary-content` | 5.000 ký tự | BR-DI-1 |
| `limits.star-message` | 200 ký tự | BR-SG-1 |
| `limits.secret-title` | 100 ký tự | BR-SC-2 |
| `limits.secret-content` | 10.000 ký tự | BR-SC-1 |

Mọi nội dung văn bản bắt buộc phải khác rỗng (sau khi bỏ khoảng trắng hai đầu) và không vượt giới hạn trên; kiểm tra ở cả frontend lẫn backend (backend là nơi quyết định).

## 7. Yêu cầu phi chức năng

### 7.1. Bảo mật & riêng tư
- HTTPS; mật khẩu băm BCrypt.
- **Phân quyền ở mọi API**: người gọi phải là thành viên cặp đôi sở hữu dữ liệu, và dữ liệu phải hiển thị được với họ theo luật (đặc biệt BR-EV-1, BR-DI-2, BR-SC-1, BR-SC-2).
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

### 7.3. Tác vụ định kỳ
Cần job chạy nền cho: hết hạn `PairRequest` (BR-PR-8), chuyển `PAUSED` → `ENDED` (BR-BR-4), gửi nhắc Sự kiện (BR-EV-7). Trạng thái phụ thuộc thời gian (`EDITABLE`/`PUBLISHED`, Status hết hạn) nên được suy ra từ dấu thời gian thay vì chờ job.

### 7.4. Gửi email
- Gửi qua **Gmail SMTP** (`smtp.gmail.com`, cổng 587, STARTTLS) bằng một **tài khoản Gmail riêng cho ứng dụng**, xác thực bằng **App Password** 16 ký tự (yêu cầu tài khoản bật xác minh 2 bước).
- Địa chỉ Gmail và App Password đọc từ **biến môi trường** (`MAIL_USERNAME`, `MAIL_PASSWORD`), không bao giờ commit vào repo.
- Gửi **bất đồng bộ** (`@Async`); lỗi gửi email chỉ ghi log, không làm hỏng nghiệp vụ. Thông báo trong web vẫn được tạo bình thường.
- Gửi qua một interface `EmailSender` để đổi nhà cung cấp sau này mà không sửa nghiệp vụ. Ở profile `dev`, cài đặt mặc định chỉ **ghi email ra log** thay vì gửi thật.
- Gmail cá nhân giới hạn khoảng 500 email/ngày, đủ cho quy mô đồ án.

## 8. Thứ tự cài đặt đề xuất

1. Khung dự án, kết nối MySQL, cấu hình (mục 6), múi giờ.
2. Tài khoản: đăng ký, đăng nhập.
3. Ghép đôi (5.1) kèm test đồng thời.
4. Status (5.4) — lát đơn giản để dựng khung cho dữ liệu của cặp đôi.
5. Nhật ký (5.3).
6. Sự kiện (5.2) kèm bảng test tính mốc.
7. Tặng sao (5.5).
8. Bí mật (5.6) kèm test đồng thời.
9. Thông báo trong web (5.8), bổ sung dần vào các lát trên.
10. Chia tay & sao lưu (5.7).
11. Email nhắc Sự kiện.

## 9. Ngoài phạm vi
Ứng dụng di động; vai trò quản trị viên; mã hóa nội dung / mã hóa đầu-cuối; khóa web bằng PIN; nhắn tin, bình luận, thả cảm xúc; ảnh hoặc tệp đính kèm (mọi nội dung là văn bản); khôi phục dữ liệu cũ khi ghép đôi lại; thông báo đẩy (push) trên trình duyệt.

## 10. Giả định đã dùng (cần người phát triển xác nhận)
- Đăng ký bằng email + mật khẩu (BR-AC-1).
- Mốc đếm theo ngày là mỗi 100 ngày (BR-EV-3).
- Bí mật có thể có tiêu đề hiển thị khi `SEALED` (BR-SC-2).
- Người viết được sửa nội dung khi Bí mật còn `PRIVATE`/`SEALED` (BR-SC-3), và được xóa Bí mật chưa mở (BR-SC-13).
- Trong `PAUSED`, hai người vẫn đọc được dữ liệu và nhắc Sự kiện tạm dừng (BR-BR-2).
- Người dùng được bỏ lưu và được xóa Status của mình (BR-DI-4, BR-ST-2).
