# LoveSecret — Hệ thống thiết kế

Tài liệu cho bước 1b (SPEC §8). Mọi giao diện từ lát 2 trở đi **chỉ ghép từ token và component ở đây**. Xem trực tiếp, kèm HTML mẫu để copy: `/styleguide.html` (chạy app rồi mở `http://localhost:8080/styleguide.html`).

## 1. Hướng thị giác: "Thư tình và mai anh đào"

- **Nền và màu:** mỗi trang là một lá thư. Tờ giấy hồng có dòng kẻ rất mờ, đặt trên nền bàn hồng đậm hơn.
- **Màu mực:** hồng mận, dùng cho tiêu đề, link và nút chính.
- **Mai anh đào:** nhành hoa vắt qua góc tờ thư, logo bông hoa 5 cánh, cánh hoa trước tiêu đề mục.
- **Motif theo chức năng:**
  - Bí mật là phong thư đóng dấu sáp in hoa;
  - ví sao là con tem;
  - bộ đếm mốc sự kiện là dấu bưu điện.
- **Trang trí chỉ ở trang chủ (`index.html`):** nhành hoa (`.sheet--branch`), cánh hoa trước tiêu đề (`.section-title__petal`) và hình minh họa Romeo & Juliet (`img/romeo-juliet.svg`) chỉ dùng ở đó. Mọi trang khác (đăng nhập, đăng ký, tài khoản, các trang chức năng) để trơn; motif theo chức năng ở trên (phong thư, con tem, dấu bưu điện) vẫn dùng vì chúng là nội dung.
- **Ít chữ:** chỉ có tiêu đề, nhãn ô, nút, gợi ý ràng buộc thật (vd. "8–64 ký tự") và lỗi từ server. Không viết dòng giới thiệu dưới tiêu đề hay giải thích hệ quả của thao tác.

Hướng này được người phát triển chốt ngày 21/11/2026, sau 3 vòng bản phác. Ngày 24/11/2026 chốt thêm: ít chữ, trang trí chỉ ở trang chủ, trang chào là hình minh họa đôi tình nhân thay cho chữ.

## 2. Nhúng vào một trang

```html
<!doctype html>
<html lang="vi">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Nhật ký – LoveSecret</title>
  <link rel="icon" href="/img/favicon.svg" type="image/svg+xml">
  <link rel="stylesheet" href="/css/tokens.css">
  <link rel="stylesheet" href="/css/components.css">
  <script type="module" src="/diary/diary.js"></script>
</head>
<body>
<main id="main" class="sheet sheet--branch">
  <img class="sheet__branch" src="/img/branch.svg" alt="">
  …
</main>
</body>
</html>
```

```js
// diary/diary.js
import { mountShell } from '/js/shell.js';
const shell = mountShell({ variant: 'app', active: 'diary', user: { displayName: me.displayName } });
```

- Mỗi trang nằm trong thư mục của module backend tương ứng, JS của trang đặt ngay cạnh: `static/auth/login.html` + `static/auth/login.js`, `static/pairing/pair.html` + `pair.js`, `static/diary/diary.html` + `diary.js`… Chỉ `index.html` (JS ở `js/pages/home.js`) và `styleguide.html` ở gốc. CSS, ảnh, font và module JS dùng chung giữ ở `css/`, `img/`, `fonts/`, `js/`; JS của trang import chúng bằng đường dẫn tuyệt đối (`/js/api.js`).
- `SecurityConfig` chỉ mở `/*.html`, `/*/*.html`, `/*/*.js` (đúng một cấp thư mục), `/css/**`, `/js/**`, `/fonts/**`, `/img/**`; thư mục sâu hơn bị chặn.
- Trang đăng nhập và đăng ký dùng `variant: 'auth'`: chỉ có logo, không có thanh điều hướng.
- `index.html` vừa là trang chào (chưa đăng nhập) vừa là trang chủ (đã đăng nhập); `js/pages/home.js` hiện một trong hai.
- Chưa ghép đôi thì `mountShell({ …, nav: false, bell: false })`: chưa hiện điều hướng tới các trang cần cặp đôi, chưa hiện chuông (trang thông báo đến ở lát 9).
- Trang cần đăng nhập gọi `requireUser()` (`js/session.js`). Nút gửi form để `disabled` trong HTML và chỉ bật sau khi JS gắn listener `submit`: trước lúc đó, nhấn Enter sẽ gửi form kiểu GET và đưa mật khẩu lên URL.

## 3. Luật dùng token

1. **Không tự đặt màu, cỡ chữ, khoảng cách hay bo góc** trong trang hoặc trong component mới. Mọi giá trị đều là `var(--…)` lấy từ `css/tokens.css`.
2. **Thuộc tính `style` trong HTML** chỉ dùng để chỉnh biến của component, ví dụ `style="--cluster-gap: var(--space-6)"`. Thiếu kiểu dáng nào thì thêm class vào `components.css`, kèm ví dụ trong styleguide.
3. **Màu trang trí** (`--color-petal`, `--color-ribbon`, `--color-branch`, `--color-wax…`, `--color-border`) không bao giờ dùng cho chữ.
4. **Mốc màn hình duy nhất là 640px.** Dưới mốc này: tờ thư bỏ lề, thanh điều hướng chuyển xuống đáy màn hình.

### Màu và tương phản

Tỉ lệ đo trên tờ thư `--color-paper`, trừ khi ghi khác. Chữ cần ≥ 4.5 : 1, viền ô nhập và các phần của control cần ≥ 3 : 1.

| Token | Màu | Dùng cho | Tương phản |
|---|---|---|---|
| `--color-desk` | #F4E2E5 | nền bàn | – |
| `--color-paper` | #FBEFF0 | tờ thư, thanh dưới | – |
| `--color-surface` | #FFFAFA | ô nhập, thẻ | – |
| `--color-envelope` | #F6E1E4 | phong thư, banner, nhãn | – |
| `--color-text` | #4A3036 | nội dung | 10.6 |
| `--color-text-muted` | #765A61 | chữ phụ, bộ đếm, chữ gợi ý | 5.5 (4.9 trên phong thư) |
| `--color-ink` | #9A3A5C | tiêu đề, link, nút chính | 6.0 (5.4 trên nền bàn) |
| `--color-ink-strong` | #8A3453 | hover, chữ trên nhãn | 6.2 trên phong thư |
| `--color-on-ink` | #FFFFFF | chữ trên nút chính | 6.7 trên mực |
| `--color-danger` | #A3263F | lỗi, nút xóa | 6.4 |
| `--color-border-field` | #A87283 | viền ô nhập, bộ tăng giảm, nhóm lựa chọn | 3.5 (3.1 trên nền bàn) |

### Chữ

- **Dancing Script** (`--font-script`): chỉ cho chữ ngắn như tên hai người, tiêu đề, ngày viết tay, con số. Không dùng cho đoạn văn.
- **Lora** (`--font-body`): mọi nội dung, cỡ 17px, giãn dòng 1.75. Độ dài dòng tối đa là `--measure` (64ch).
- **Font tự host** trong `static/fonts/`, mỗi kiểu chữ chia 2 bộ `latin` + `vietnamese`. Giấy phép SIL OFL 1.1, xem `OFL-*.txt`. Không gọi Google Fonts.
- **Thang cỡ chữ:** `--text-xs` 13 · `sm` 14 · `md` 15 · `base` 17 · `lg` 20 · `xl` 24 · `2xl` 28 · `3xl` 32 · `4xl` 42 · `display` 46–72.

### Khoảng cách, bo góc

- **Bề rộng:** tờ thư `--sheet-width` 880px; tờ thư hẹp `--sheet-width-narrow` 544px (`.sheet--narrow`) cho trang chỉ có form ngắn.
- **Khoảng cách:** `--space-1` … `--space-9` = 4 / 8 / 12 / 16 / 20 / 24 / 32 / 48 / 64px. Khoảng giữa các phần tử dùng `.stack` (dọc) hoặc `.cluster` (ngang, tự xuống dòng) cùng `gap`, không đặt margin lẻ.
- **Bo góc** theo loại vật thể: `--radius-paper` 4 (giấy), `--radius-envelope` 6 (phong thư, hộp thoại), `--radius-field` 8 (ô nhập), `--radius-button` 10 (nút, thẻ, banner), `--radius-pill` (nhãn, chuông).
- **Vùng chạm** tối thiểu `--tap` 44px.

## 4. Component (`css/components.css`)

Quy ước tên: `.khoi`, `.khoi__phan`, `.khoi--bien-the`. HTML mẫu của từng component có trong styleguide.

| Nhóm | Class |
|---|---|
| Bố cục | `.sheet` (`--branch`, `--narrow`, `__branch`), `.stack` (`--sm` `--lg` `--xl` `--center`), `.cluster` (`--center` `--end` `--between` `--top` `--nowrap`), `.push`, `.section`, `.grid-auto` |
| Chữ | `.display-title`, `.section-title` (`--center` `--sm`, `__petal`), `.subheading`, `.prose`, `.meta`, `.countdown`, `.script`, `.text-muted` `.text-sm` `.text-xs` `.text-strong` `.text-ink`, `.visually-hidden` |
| Khung trang | `.app-header`, `.brand`, `.nav` / `.nav__link[aria-current="page"]`, `.header-actions`, `.skip-link` (đều do `mountShell()` dựng) |
| Nút | `.btn` + `--primary` `--secondary` `--quiet` `--danger` `--icon` `--block`; `disabled`, `aria-busy="true"`; `.bell` + `.bell__count`; `.avatar`; `.load-more` |
| Form | `.field` (`__label` `__hint` `__error` `__footer`), `.input`, `.password-field` (`__toggle`), `.textarea` (`--lined`), `.counter` (`--over`), `.segmented`, `.switch`, `.stepper`, `.pair-code`, `.code-input`, `.lockable` + `.locked-note` |
| Nội dung | `.card`, `.summary` (`__header` `__more`), `.entry` (`--editable`, `__header` `__date` `__body` `__footer` `__signature`), `.badge` (`--muted`), `.milestone` + `.postmark`, `.stamp`, `.envelope` (`--locked`, `__seal` `__title`) |
| Thông báo | `.banner` (`--error`, `__icon` `__body` `__title`), `.toast-region` + `.toast` (`--error`), `.dialog`, `.notice-list` + `.notice` (`--unread`) |
| Trạng thái | `.empty` (`__art` `__title` `__text`), `.skeleton` (`--title` `--line` `--block`), `.error-state` |
| Hình | `.illustration` (hình minh họa lớn giữa trang chào, có alt mô tả) |
| Tab trong trang | `.tabs` + `.tabs__tab[aria-selected]` (role `tablist` / `tab`) |

**Thêm component mới:**
1. Viết vào `components.css`, chỉ dùng token.
2. Thêm ví dụ vào `styleguide.html` trong một `.sg-example`; ô HTML mẫu được sinh tự động từ ví dụ.
3. Ghi tên class vào bảng trên.

## 5. Icon và hình

- **`img/icons.svg`:** sprite tự vẽ trên lưới 24, nét 1.6, màu `currentColor`.
  - Trong HTML: `<svg class="icon" aria-hidden="true"><use href="/img/icons.svg#i-bell"></use></svg>`.
  - Trong JS: `icon('i-bell')`.
  - Danh sách đầy đủ ở styleguide.
- **Symbol nhiều màu** trong cùng sprite:
  - `logo`;
  - `petal` (cánh hoa trước tiêu đề);
  - `seal` (dấu sáp, màu sáp lấy theo `color`);
  - `sprig` (cành hoa trên tem).
- **File riêng:** `branch.svg` (nhành hoa), `romeo-juliet.svg` (trang chào), `empty-envelope.svg` (trạng thái rỗng), `wave.svg` (gạch dưới tab đang chọn), `postmark-waves.svg`, `favicon.svg`.
- **Icon luôn có `aria-hidden="true"`.** Nút chỉ có icon phải có `aria-label`. Hình trang trí đặt `alt=""`.
- **Khi sửa file SVG:** chú thích `<!-- … -->` **không được chứa `--`** (ví dụ `var(--color-ink)`). XML coi đó là lỗi, trình duyệt bỏ phần còn lại của sprite.

## 6. JS dùng chung (`static/js/`)

| Module | Dùng cho |
|---|---|
| `api.js` | gọi `/api/**`, tự gắn CSRF, ném `ApiError {status, code, message, fields}` |
| `text.js` | đếm độ dài như backend (bỏ khoảng trắng hai đầu, NFC, code point) |
| `dom.js` | `el(tag, props, ...children)` (chữ luôn vào text node), `icon(name)`, `clear`, `$`, `$$` |
| `format.js` | `formatPairCode`/`normalizePairCode` (BR-PC-1), `formatDate`, `formatTime`, `formatDateTime`, `formatLocalDate`, `formatLetterDate` ("21 tháng 11, 20:41"), `formatRelative` ("5 phút trước"), `formatRemaining` ("3:42", "14 giờ", "2 ngày 5 giờ"), `formatNumber`; luôn theo giờ `Asia/Ho_Chi_Minh` |
| `form.js` | `attachCounters()` cho ô có `data-max`, `attachPasswordToggles()` + `hidePasswords(form)` cho `.password-field`, `showFieldErrors(form, apiError)` theo `name`, `clearFieldErrors`, `withBusy(button, label, task)` |
| `dialog.js` | `confirmDialog({title, message, confirmLabel, danger, confirmIcon})` trả về `Promise<boolean>` |
| `toast.js` | `toast(message, {type: 'success'|'error'})` |
| `shell.js` | `mountShell({variant, active, user, nav, bell})` trả về `{setUnread, setUser}`; `NAV_ITEMS` |
| `session.js` | `getCurrentUser()` (401 → `null`), `requireUser()` (chưa đăng nhập → `/auth/login.html?next=…`), `redirectIfSignedOut(error)` cho 401 giữa chừng, `safeNext(value)` (chỉ nhận đường dẫn nội bộ) |

- **Dữ liệu người dùng chỉ vào trang bằng `textContent`** (qua `el()`). Không dùng `innerHTML`, không đưa dữ liệu người dùng vào `href`/`src`.
- **Định dạng chỉ để hiển thị:** mọi trạng thái phụ thuộc thời gian vẫn do server quyết định (SPEC §7.3).

## 7. Quy ước giao diện từng lát

- **Trang chủ chỉ hiện tóm tắt chọn lọc.** Mỗi chức năng là một khối `.summary`, gồm vài mục nổi bật và link "Xem tất cả" sang trang đầy đủ. Trang chủ không cố hiện hết mọi thứ.
- **Mỗi danh sách có đủ 4 trạng thái:**
  - đang tải (`.skeleton` trong vùng `aria-busy="true"`);
  - rỗng (`.empty`, mời làm việc tiếp theo);
  - lỗi (`.error-state` kèm "Thử lại");
  - bị khóa khi `PAUSED` (`fieldset.lockable[disabled]` + `.locked-note`, banner `PAUSED`).
- **Lỗi validate từ API** hiện cạnh đúng ô, qua `showFieldErrors`. Toast chỉ báo kết quả của thao tác vừa làm.
- **Thao tác không lấy lại được** thì hỏi lại bằng `confirmDialog`, ví dụ bỏ lưu khi bản gốc đã bị xóa (BR-SV-3), xóa Bí mật, chia tay.
- **Chữ trên nút** nói đúng điều sẽ xảy ra ("Tặng 3 sao"), và toast dùng lại đúng động từ đó ("Đã tặng 3 sao cho Khoa."). Nút không bấm được thì chữ trên nút nói lý do ("40 sao, cần thêm 16 sao").
- **Mỗi màn hình tối đa một nút `--primary`.**

## 8. Những điều không làm

- Gradient loang làm nền, thẻ kính mờ, bóng xám `rgba(0,0,0,.1)`, icon emoji, chữ IN HOA làm nhãn, viền trái tô màu.
- Bỏ viền focus. `:focus-visible` luôn hiện viền mực.
- Animation trang trí tự chạy. Chỉ có chuyển động đáp lại thao tác (toast, công tắc, vòng xoay đang gửi, khung xương đang tải) và tất cả tắt khi `prefers-reduced-motion`.
- Dùng Dancing Script cho đoạn văn hoặc chữ nhỏ dưới 20px.
- Thêm thư viện CSS hoặc JS, bước build, hay font từ CDN.
