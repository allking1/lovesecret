---
name: spring-boot-4
description: Quy ước và các điểm khác biệt của Spring Boot 4.1 / Spring Framework 7 / Security 7 / Jackson 3 / Hibernate 7 / Testcontainers 2 trong LoveSecret. Dùng khi viết hoặc sửa code Java, pom.xml, cấu hình Spring, hoặc test.
user-invocable: false
paths:
  - "**/*.java"
  - "pom.xml"
  - "src/main/resources/**"
---

# Spring Boot 4 trong LoveSecret

Dự án dùng **Java 25, Spring Boot 4.1.2**. Phần lớn ví dụ trên mạng (và thói quen cũ) là Spring Boot 3 — luôn viết theo phiên bản 4. Không chắc một API → tra tài liệu chính thức đúng phiên bản (docs.spring.io/spring-boot/4.1.x) trước khi viết.

## Phiên bản & build
- Giữ Spring Boot 4.1.x, Java 25, Maven 3.9.x (cả trong `.mvn/wrapper/maven-wrapper.properties`). Muốn đổi phiên bản nào → hỏi người phát triển trước.
- Starter của Spring Boot 4 đã tách module: web dùng `spring-boot-starter-webmvc`; mỗi starter có starter test riêng (`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, …). Thêm chức năng mới → thêm cặp starter tương ứng.
- Annotation test tự cấu hình (MockMvc, DataJpaTest…) đã chuyển package theo module mới — để IDE/compiler xác định import đúng, đừng chép import từ ví dụ Spring Boot 3.

## JSON — Jackson 3
- Package lõi là `tools.jackson.*` (ví dụ `tools.jackson.databind.ObjectMapper`, `JsonMapper`).
- Annotation vẫn ở `com.fasterxml.jackson.annotation.*` (`@JsonProperty`, `@JsonIgnore`…).
- DTO là `record`; ưu tiên để Spring tự serialize, tránh tự tạo `ObjectMapper`.

## Bảo mật — Spring Security 7
- Cấu hình bằng bean `SecurityFilterChain` với lambda DSL (`http.authorizeHttpRequests(auth -> …)`); không dùng `WebSecurityConfigurerAdapter` hay chuỗi `.and()`.
- Xác thực bằng session (SPEC §2); CSRF bật, token đặt trong cookie để JS đọc và gửi lại qua header.
- `/api/**` cần đăng nhập, trừ đăng ký / đăng nhập. File tĩnh được phục vụ công khai.
- API trả 401/403 dạng JSON `{"code","message"}`, không redirect sang trang login.

## JPA — Hibernate 7
- Namespace `jakarta.persistence.*`.
- Quan hệ mặc định `FetchType.LAZY`; tránh N+1 bằng `JOIN FETCH` hoặc `@EntityGraph` khi cần.
- Entity không đi ra khỏi tầng service — controller chỉ thấy DTO.
- Optimistic lock dùng `@Version`; pessimistic lock dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên phương thức repository. Chọn cơ chế theo skill `concurrency-patterns`.

## Test
- Mock bean trong test Spring: `@MockitoBean` / `@MockitoSpyBean` (`@MockBean` đã bị gỡ).
- Test cần DB dùng MySQL thật qua Testcontainers 2 + `spring-boot-testcontainers`:
  - Dependency có tiền tố `testcontainers-`: `org.testcontainers:testcontainers-mysql`, `org.testcontainers:testcontainers-junit-jupiter`.
  - Lớp container: `org.testcontainers.mysql.MySQLContainer`, image `mysql:8.4`.
  - Nối datasource bằng `@ServiceConnection`, không tự set `spring.datasource.url`.
  - Dùng chung một container cho mọi test (khai báo trong một lớp cấu hình test dùng lại) để test chạy nhanh.
- Test logic phụ thuộc thời gian: thay bean `Clock` bằng `Clock.fixed(...)` hoặc một clock tua được, để kiểm tra cửa sổ 5 phút, 24h, 3 ngày mà không phải chờ.
