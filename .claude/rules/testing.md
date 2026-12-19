---
paths:
  - "src/test/**"
---

# Test

- **Tên test bắt đầu bằng mã luật:** `BR_AC_5_fifthFailureLocks`. Test kỹ thuật không gắn luật thì đặt tên theo hành vi: `login_changesSessionId`. Mỗi `BR-…` của lát có ít nhất một test.
- **Test thuần** (không Spring) cho logic trong entity và hàm tính toán: nhanh, chạy nhiều trường hợp biên.
- **Test tích hợp** chỉ gắn `@IntegrationTest` (MySQL thật qua Testcontainers, `MutableClock`, MockMvc, CSDL được xóa sạch trước mỗi test). Không thêm `@SpringBootTest`, `@MockitoBean`, `@TestPropertySource`… riêng cho từng lớp: mỗi cấu hình khác tạo thêm một context và một container.
- Gửi CSRF bằng `RealCsrf.csrf()`, **không** dùng `SecurityMockMvcRequestPostProcessors.csrf()` (làm hỏng repository CSRF dùng chung).
- Thời gian: `MutableClock.set(...)` / `advance(...)`. Không `Thread.sleep` để chờ hết hạn.
- Biên thời gian kiểm tra cả ba điểm: trước 1 µs, đúng biên, sau 1 µs.
- Dữ liệu test tạo qua helper ở `support/` (vd. `TestAccounts`), không phụ thuộc thứ tự chạy test.
- Assert bằng AssertJ (`assertThat`). Cấu trúc given / when / then, ngăn bằng dòng trống.
- Kiểm tra lỗi API bằng `status()` **và** `jsonPath("$.code")`; với luật "không lộ thông tin" kiểm tra thêm `message` giống hệt nhau giữa các trường hợp.
- Luật kiểm tra tự động (ArchUnit, quét frontend) phải có test chứng minh nó bắt được vi phạm (`ArchitectureRulesSelfTest`). Điều kiện tự viết dùng với `classes().should(…)`, không với `noClasses()` (ArchUnit đảo ngược điều kiện).
- **Test đồng thời** theo mẫu của skill `concurrency-patterns`: các luồng cùng chờ một `CountDownLatch` rồi chạy, `ExecutorService` có timeout, assert trên trạng thái CSDL cuối cùng (không chỉ trên response).
