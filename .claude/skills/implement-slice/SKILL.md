---
name: implement-slice
description: Cài đặt trọn một lát dọc (vertical slice) của LoveSecret theo docs/SPEC.md §8 — từ đọc spec, lập kế hoạch, viết test theo mã BR, cài đặt đến khi test xanh. Gọi bằng /implement-slice <số hoặc tên lát>.
disable-model-invocation: true
argument-hint: "[số hoặc tên lát, vd: 3 hoặc ghép đôi]"
---

# Cài đặt lát: $ARGUMENTS

Đi lần lượt từng bước. Mỗi bước chỉ xong khi đạt tiêu chí "Xong khi".

## 1. Khoanh phạm vi
Tìm lát `$ARGUMENTS` trong `docs/SPEC.md` §8. Đọc các mục spec của lát: thuật ngữ §3, vòng đời §4, luật `BR-…` ở §5.x, cấu hình §6, các dòng của lát trong bảng đồng thời §7.2. Đọc phần code hiện có mà lát sẽ chạm tới.

**Xong khi:** liệt kê được đầy đủ mã BR và các dòng §7.2 thuộc lát.

## 2. Kế hoạch — trình bày rồi dừng chờ duyệt
Trình bày kế hoạch gồm:
- **Dữ liệu:** bảng / entity, cột, khóa ngoại, ràng buộc `UNIQUE`, index.
- **API:** từng endpoint — method, path, DTO request/response, mã lỗi `code` có thể trả về.
- **Đồng thời:** với mỗi dòng §7.2 của lát, chọn cơ chế theo skill `concurrency-patterns` và nêu ranh giới `@Transactional`.
- **Test:** bảng `BR → tên test`; mỗi BR có ít nhất một test.
- **Câu hỏi:** chỗ spec mơ hồ hoặc mâu thuẫn.

Dừng ở đây và chờ người phát triển duyệt hoặc sửa kế hoạch.

**Xong khi:** người phát triển đã duyệt kế hoạch và mọi câu hỏi đã có câu trả lời.

## 3. Test trước (red)
Viết test theo kế hoạch. Tên test bắt đầu bằng mã BR, ví dụ `BR_PR_3_rejectsSendWhenIncomingRequestPending`. Test tầng service/domain là chính; test đồng thời §7.2 theo mẫu trong skill `concurrency-patterns`. Chạy test.

**Xong khi:** các test mới chạy được và đỏ vì chưa có cài đặt (không đỏ vì lỗi biên dịch hay cấu hình).

## 4. Cài đặt (green)
Cài đặt đến khi `./mvnw test` xanh toàn bộ. Sửa tận gốc nguyên nhân. Test chỉ được sửa khi chính test sai so với SPEC — khi đó nêu rõ test nào, sai luật nào.

**Xong khi:** `./mvnw test` báo `BUILD SUCCESS`.

## 5. Giao diện (nếu lát có)
Trang HTML/CSS/JS tĩnh trong `src/main/resources/static/`, gọi API bằng `fetch`, gửi kèm CSRF token, hiển thị `message` khi API trả lỗi. Chạy app và đi thử luồng chính.

**Xong khi:** luồng chính chạy được trên trình duyệt.

## 6. Tự review
Chạy skill `spec-review`. Sửa mọi lỗ hổng ảnh hưởng tới tính đúng hoặc độ khớp với SPEC, rồi chạy lại `./mvnw test`.

**Xong khi:** `spec-review` không còn báo lỗ hổng về tính đúng và test vẫn xanh.

## 7. Báo cáo cho người phát triển
1. Bảng `BR → test → kết quả`.
2. Dán phần cuối output của `./mvnw test` (dòng `Tests run:` và `BUILD SUCCESS`).
3. **Ghi chú học tập:** 2–4 quyết định backend quan trọng nhất của lát (thiết kế bảng, ranh giới transaction, cơ chế khóa) — mỗi cái 2–3 câu: đã chọn gì, vì sao, nếu làm khác thì hỏng thế nào.
4. Đề xuất commit message (tiếng Anh, dạng `feat(pairing): …`) và chờ người phát triển đồng ý rồi mới commit.
