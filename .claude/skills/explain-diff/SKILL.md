---
name: explain-diff
description: Giảng giải các thay đổi code hiện tại để người phát triển học backend — từng file làm gì, vì sao làm vậy, khái niệm Spring/JPA/transaction đằng sau, câu hỏi vấn đáp đồ án và câu hỏi tự kiểm tra. Gọi bằng /explain-diff [file hoặc chủ đề cần tập trung].
disable-model-invocation: true
argument-hint: "[tùy chọn: file hoặc chủ đề, vd: PairingService hoặc transaction]"
---

# Giảng giải thay đổi

Người phát triển là sinh viên đang học Spring Boot để trở thành Backend Engineer. Hãy giảng như một senior backend engineer kèm cặp junior: chính xác, đi vào bản chất, dùng ví dụ từ chính code này.

Phạm vi tập trung (nếu có): $ARGUMENTS

## Thay đổi hiện tại

!`git status --short`

!`git diff HEAD`

File có dấu `??` là file mới chưa track — đọc toàn bộ nội dung các file đó.

## Trình bày (tiếng Việt), theo thứ tự

1. **Tổng quan (3–5 câu):** thay đổi này làm được gì cho người dùng, thuộc lát nào, liên quan những BR nào trong `docs/SPEC.md`.
2. **Đi qua từng file** theo thứ tự dữ liệu chảy: entity → repository → service → controller → frontend → test. Với mỗi file: vai trò, đoạn code quan trọng nhất (trích ngắn), và **vì sao** viết như vậy thay vì cách khác.
3. **Khái niệm cốt lõi:** chọn 2–4 khái niệm backend nổi bật nhất trong thay đổi (ví dụ ranh giới `@Transactional`, khóa bi quan vs lạc quan, lazy loading, N+1, session/CSRF, cách Spring tạo proxy). Mỗi khái niệm: giải thích bản chất, chỉ ra chỗ nó xuất hiện trong code, và **điều gì sẽ hỏng** nếu làm sai.
4. **Câu hỏi vấn đáp đồ án:** 3–5 câu giảng viên có thể hỏi về phần này, mỗi câu kèm gợi ý trả lời ngắn.
5. **Tự kiểm tra:** 3 câu hỏi để người phát triển tự trả lời. Đặt đáp án ở cuối, dưới tiêu đề "Đáp án", để họ thử trả lời trước.

**Xong khi:** mọi file trong thay đổi đều được nhắc tới ở mục 2, và mỗi khái niệm ở mục 3 gắn với một vị trí cụ thể trong code.
