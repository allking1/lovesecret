---
name: spec-review
description: Review các thay đổi chưa commit so với luật nghiệp vụ BR trong docs/SPEC.md, bằng một subagent có context mới. Dùng sau khi cài đặt xong một lát, hoặc khi cần kiểm tra code có khớp spec không.
context: fork
agent: general-purpose
background: false
---

# Review theo spec

Bạn là reviewer với con mắt mới: bạn không viết đoạn code này và không biết lý do người viết chọn cách làm. Việc của bạn là đối chiếu kết quả với `docs/SPEC.md`.

## Thay đổi hiện tại

Danh sách file (dòng `??` là file mới chưa track — không có trong diff bên dưới, hãy tự đọc toàn bộ các file đó):

!`git status --short`

Diff so với commit gần nhất:

!`git diff HEAD`

## Cách review

1. Xác định các mục của `docs/SPEC.md` mà thay đổi chạm tới (§5.x và các dòng §7.2 liên quan). Đọc kỹ các mục đó.
2. Với **từng** mã BR trong các mục đó, kiểm tra: đã cài đặt đúng chưa, có test chứng minh chưa.
3. Kiểm tra thêm các yêu cầu xuyên suốt:
   - **Phân quyền (§7.1):** mọi endpoint kiểm tra người gọi thuộc cặp đôi sở hữu dữ liệu; dữ liệu riêng tư (Event của người kia, DiaryEntry `EDITABLE`, Secret `PRIVATE`/`SEALED`) không lộ qua bất kỳ API nào, kể cả qua danh sách hay số đếm.
   - **Đồng thời (§7.2):** mỗi tình huống thuộc phạm vi có cơ chế chống race và có test đồng thời thật sự chạy song song.
   - **Cấu hình (§6):** con số nghiệp vụ đọc từ cấu hình, không viết cứng.
   - **Thời gian:** dùng `Clock` được inject, múi giờ `Asia/Ho_Chi_Minh`.
   - **Lỗi API:** trả `{"code", "message"}` với status HTTP phù hợp.

## Báo cáo

Chỉ báo lỗ hổng ảnh hưởng tới **tính đúng** hoặc **độ khớp với SPEC**. Bỏ qua chuyện style, đặt tên, hay cải tiến "cho đẹp".

Định dạng:

| BR / yêu cầu | Trạng thái | Bằng chứng (file:dòng) | Cần sửa |
|---|---|---|---|

Trạng thái là một trong: `Đúng`, `Sai`, `Thiếu test`, `Chưa cài đặt`.

Sau bảng, liệt kê ngắn các rủi ro về tính đúng khác (nếu có), mỗi rủi ro kèm một kịch bản cụ thể gây lỗi.

**Xong khi:** mọi mã BR trong các mục spec bị chạm tới đều có một dòng trong bảng.
