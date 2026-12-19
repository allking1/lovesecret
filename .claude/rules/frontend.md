---
paths:
  - "src/main/resources/static/**"
---

# Frontend

Giao diện: đọc `docs/DESIGN-SYSTEM.md` và xem `/styleguide.html` trước. Chỉ dùng token và component chung.

## Cấu trúc
- Mỗi trang nằm trong thư mục module: `static/<module>/<trang>.html` + `static/<module>/<trang>.js` cạnh nhau (ES module, `<script type="module" src="…">`), vd. `static/auth/login.html` + `login.js`. Ngoại lệ ở gốc: `index.html` (+ `js/pages/home.js`) và `styleguide.html`. Chỉ một cấp thư mục (`SecurityConfig` mở `/*/*.html`, `/*/*.js`). Module dùng chung ở `js/`, import bằng đường dẫn tuyệt đối (`/js/api.js`).
- **Không script nội tuyến** (`<script>…</script>` có nội dung) và không handler `on…=` trong HTML: header Content-Security-Policy `script-src 'self'` chặn chúng. Gắn sự kiện trong JS (`addEventListener`, hoặc `onClick` của `el()`).
- Gọi API chỉ qua `js/api.js`. Bắt `ApiError`: lỗi theo ô → `showFieldErrors`; lỗi chung → banner/toast với `error.message` của server. Không tự viết message lỗi thay cho server. Chữ gợi ý dưới ô nhập theo cùng luật "rõ, đúng trường hợp, nêu đủ điều kiện" ở `api-design.md`.
- Mỗi danh sách đủ 4 trạng thái: đang tải, rỗng, lỗi (có "Thử lại"), bị khóa khi `PAUSED`.

## XSS — dữ liệu không bao giờ thành mã
- Dữ liệu (từ API, URL, ô nhập) chỉ vào trang qua `el()` / `textContent` / `setAttribute` với thuộc tính an toàn.
- **Cấm:** gán `innerHTML`/`outerHTML`, `insertAdjacentHTML`, `createContextualFragment`, `document.write`, `eval`, `new Function`, `setTimeout/setInterval` với chuỗi, URL `javascript:`. (`FrontendSafetyTest` quét các mẫu này; *đọc* `innerHTML` thì vô hại.)
- Không đưa dữ liệu người dùng vào `href`, `src`, `style`, tên thuộc tính hay tên sự kiện.
- Tham số `next` khi chuyển trang chỉ chấp nhận đường dẫn nội bộ: bắt đầu bằng `/`, không bằng `//` hay `/\` (dùng `safeNext()`), chống chuyển hướng mở.

## CSRF
- Mọi request ghi (POST/PUT/PATCH/DELETE) đi qua `api.js`, nơi gắn header `X-XSRF-TOKEN` từ cookie. Không dùng `<form method="post" action="…">` gửi thẳng lên server, không tự gọi `fetch` cho request ghi.
- Form chặn gửi mặc định (`event.preventDefault()`) rồi gọi `api()`.

## Canh lề
- Chữ khớp khung, không lệch (DESIGN-SYSTEM §3 "Canh lề và canh chữ"): tiêu đề và khung điền bên dưới chung một mép trái, khung tràn cột thay vì nằm giữa cột; chữ trong ô một dòng nằm giữa theo chiều dọc (ô chữ lớn: chiều cao cố định, `padding-block: 0`, `--leading-tight`). Soát ở 1280px và 375px trước khi báo xong.

## Khác
- Trạng thái phụ thuộc thời gian (còn sửa được, hết hạn) do server quyết; frontend chỉ hiển thị.
- Đếm độ dài bằng `text.js` (giống backend). Không lưu dữ liệu nhạy cảm vào `localStorage`.
