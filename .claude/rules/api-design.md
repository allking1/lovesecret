---
paths:
  - "src/main/java/**/controller/**"
  - "src/main/java/**/dto/**"
  - "src/main/java/**/common/error/**"
  - "src/main/java/**/common/web/**"
  - "src/main/java/**/common/validation/**"
  - "http/**"
---

# Thiết kế REST API

## URL
- Mọi endpoint dưới `/api`. Tài nguyên là **danh từ số nhiều, kebab-case**: `/api/pair-requests`, `/api/diary-entries/{id}`.
- Tài nguyên của chính người gọi dùng `me` / `current`: `/api/users/me`, `/api/sessions/current`, `/api/couples/current`.
- Tài nguyên con lồng một cấp: `/api/users/me/password`, `/api/secrets/{id}/price`.
- Query string chỉ để lọc, phân trang: `?cursor=…&size=…`.
- **Chuyển trạng thái không phải CRUD** (đồng ý lời mời, mở Bí mật, khôi phục cặp đôi) dùng custom action `POST /{tài-nguyên}/{id}/{động-từ}`: `POST /api/pair-requests/{id}/accept`. *Vì sao:* mỗi chuyển trạng thái có luật riêng, cần endpoint riêng; ép thành `PATCH {status}` thì một endpoint phải chứa luật của mọi chuyển trạng thái.

## Method và status
| Method | Dùng cho | Thành công |
|---|---|---|
| GET | Đọc, không đổi gì | 200 |
| POST | Tạo tài nguyên | 201 + header `Location` + body là tài nguyên vừa tạo. Tài nguyên không đọc lại được qua API (phiên đăng nhập) thì 201 không có `Location` |
| POST | Custom action | 200 + trạng thái mới, hoặc 204 |
| PATCH | Sửa một phần (chỉ các trường gửi lên) | 200 + tài nguyên sau khi sửa |
| PUT | Thay toàn bộ tài nguyên con (vd. mật khẩu) | 200 hoặc 204 |
| DELETE | Xóa | 204 |

Lỗi dùng bảng HTTP status ở SPEC §2. Dữ liệu người gọi không được thấy trả **404** giống như không tồn tại; 403 chỉ khi thấy được nhưng không được làm thao tác đó.

## Body
- Request/response là `record` trong `dto`: `XxxRequest`, `XxxResponse`. JSON tên trường camelCase. Thời điểm là chuỗi ISO-8601 UTC (`Instant`), ngày là `yyyy-MM-dd` (`LocalDate`).
- **Không bọc** response thành công trong envelope `{success, data}`: HTTP status đã nói thành công hay thất bại.
- **Danh sách luôn trả `PageResponse<T>`** (`common.web`), phân trang bằng con trỏ: `{items, nextCursor, hasMore}`. Không trả mảng trần, không dùng `OFFSET`. *Vì sao:* dòng thời gian chèn mục mới lên đầu, phân trang theo số trang sẽ lặp/sót mục.
- Không trả trường người gọi không được thấy (vd. `content` của Bí mật `SEALED`, `email` của người kia — BR-PR-14). Dựng DTO riêng cho từng góc nhìn thay vì một DTO có trường `null`.

## Lỗi
- **Mọi lỗi có cùng một dạng `ApiError`**: `{"code", "message", "fields"?, "traceId"?}`, từ controller, filter bảo mật hay 404 file tĩnh.
  - `fields`: `{tênTrường: lỗi tiếng Việt}` cho lỗi gắn với một ô nhập (validate, email trùng, sai mật khẩu hiện tại), để giao diện hiện ngay dưới ô đó.
  - `traceId`: chỉ có ở lỗi 5xx, trùng với id trong log, để tra lỗi mà không lộ chi tiết.
- **Hai nhóm message** (`ErrorCode.Category`):
  - `CLIENT`: người dùng sửa được (dữ liệu sai, email đã dùng, hết lượt hôm nay) → message cụ thể, nói cách sửa.
  - `SYSTEM`: lỗi máy chủ, bảo mật, quyền, xung đột không lường trước → message **chung**.
- Không bao giờ đưa vào response: `exception.getMessage()` của thư viện, tên bảng, cột, ràng buộc, câu SQL, stack trace, tên lớp Java.
- Đăng nhập sai luôn chỉ một câu "Email hoặc mật khẩu không đúng" (BR-AC-5); thông báo gửi yêu cầu ghép đôi thất bại luôn một câu chung (BR-PR-5).

## Message cho người dùng: rõ, đúng trường hợp, không gộp
Áp dụng cho mọi chữ người dùng đọc khi có lỗi: `ErrorCode`, message của annotation validate (`common/validation`, `dto`), message service tự dựng.
- Message phải trả lời được hai câu **cho đúng trường hợp đang xảy ra**: chuyện gì sai, và người dùng phải làm gì. Đọc xong phải tự sửa được, không phải đoán.
- **Nêu đủ điều kiện của luật**, nhất là điều kiện không hiển nhiên. Ví dụ: "Mã ghép đôi gồm 8 ký tự, không có 0, O, 1, I, L…", không chỉ "gồm 8 ký tự". *Vì sao:* người dùng gõ đủ 8 ký tự mà có số 0 sẽ thấy câu "gồm 8 ký tự" là sai sự thật.
- **Nguyên nhân khác nhau, cách sửa khác nhau → message khác nhau** (một `ErrorCode` riêng, hoặc một message riêng trong cùng `ErrorCode`). Không gộp thành câu chung như "không hợp lệ", "không còn hiệu lực", "không thể thực hiện".
- Lỗi người dùng sửa được thì không dùng câu chung chung ("Dữ liệu không hợp lệ.") làm chỗ duy nhất người dùng đọc được: lỗi theo ô phải có `fields` nói ô nào sai và sai thế nào.
- **Chỉ được gộp khi bảo mật hoặc riêng tư đòi hỏi**, và lý do đó phải là một luật ghi trong SPEC (BR-AC-5, BR-PR-5, trả 404 cho dữ liệu không được thấy) hoặc thuộc nhóm `SYSTEM`. Khi gộp: Javadoc của `ErrorCode` ghi mã luật đó, và có test kiểm tra message giống hệt nhau giữa các trường hợp. Không có luật như vậy thì không gộp. Chưa chắc việc tách message có làm lộ thông tin không → hỏi người phát triển.
- Thêm hoặc sửa một kiểm tra thì đọc lại message với **từng nhánh** dẫn tới nó, và kiểm tra câu đó vẫn đúng với mọi nhánh.
