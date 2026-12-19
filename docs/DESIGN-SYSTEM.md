# LoveSecret — Hệ thống thiết kế

Tài liệu cho bước 1b (SPEC §8). Mọi giao diện từ lát 2 trở đi **chỉ ghép từ token và component ở đây**. Xem trực tiếp, kèm HTML mẫu để copy: `/styleguide.html` (chạy app rồi mở `http://localhost:8080/styleguide.html`).

## 1. Hướng thị giác: "Thư tình và mai anh đào"

- **Nền và màu:** mỗi trang là một lá thư. Tờ giấy hồng trơn (không dòng kẻ: dòng kẻ chỉ có trên trang nhật ký, lá thư và ô viết), đặt trên nền bàn hồng đậm hơn.
- **Màu mực:** hồng mận, dùng cho tiêu đề, link và nút chính.
- **Mai anh đào:** nhành hoa vắt qua góc tờ thư, logo bông hoa 5 cánh, cánh hoa trước tiêu đề mục.
- **Motif theo chức năng:**
  - Bí mật là phong thư đóng dấu sáp in hoa;
  - ví sao là con tem; sao luôn là **sao vàng bóng** (symbol `star`), không dùng icon một màu;
  - bộ đếm mốc sự kiện là dấu bưu điện;
  - ghép đôi là thư từ qua lại: mã của mình là tấm vé mời xé đôi, lời mời đi là thư máy bay, lời mời đến là thư niêm sáp, ghép xong là hai cái tên nối ruy băng vào hình đôi nam nữ sắp hôn nhau;
  - Status là **mây suy nghĩ vẽ tay** trên tên mỗi người trong dấu cặp đôi, chữ viết tay nằm giữa lòng mây, bong bóng chỉ xuống tên người đó. Mực (chữ và nét mây) phai theo ngày; không hiện giờ, đồng hồ đếm ngược hay chữ "hết hạn"; hết 24 giờ thì chữ bay hơi, còn lại mây nhạt.
- **Trang trí chỉ ở trang chủ (`index.html`):** nhành hoa (`.sheet--branch`), cánh hoa trước tiêu đề (`.section-title__petal`) và hình minh họa Romeo & Juliet (`img/romeo-juliet.svg`) chỉ dùng ở đó. Trang chào (chưa đăng nhập) còn có hai link viết tay "Đăng nhập" và "Tạo tài khoản" không khung, nằm trên hình minh họa, chữ hiện dần từng ký tự, và cánh hoa rơi liên tục (chốt ngày 05/12/2026). Mọi trang khác (đăng nhập, đăng ký, tài khoản, các trang chức năng) để trơn; motif theo chức năng ở trên (phong thư, con tem, dấu bưu điện) vẫn dùng vì chúng là nội dung.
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
- Chưa ghép đôi thì `mountShell({ …, nav: false })`: chưa hiện điều hướng tới các trang cần cặp đôi. Trang chỉ biết đã ghép đôi hay chưa sau khi tải (trang Tài khoản, trang Thông báo, hai trang Kỷ niệm) thì gọi `shell.showNav()`.
- **Kỷ niệm** (lát 10) không nằm trong thanh điều hướng vì đọc được cả khi chưa ghép đôi: vào từ trang Tài khoản (mục "Kỷ niệm"), từ khối tóm tắt trên trang chủ khi chưa ghép đôi, và từ thông báo kết thúc. Danh sách ở `breakup/archives.html`, một kho ở `breakup/archive.html?id=N`.
- **Chuông** hiện ở mọi trang đã đăng nhập, kể cả khi chưa ghép đôi (người chưa ghép đôi vẫn nhận lời mời, BR-NT-5). `mountShell` tự hỏi `GET /api/notifications/unread-count` ngay khi dựng, rồi mỗi `pollIntervalMs` (server gửi, từ `notification.poll-interval`) khi tab đang hiện; gặp 401 thì thôi hỏi. Bấm chuông sang trang `notification/notifications.html`. Styleguide tắt việc hỏi bằng `poll: false`.
- Điều hướng chỉ liệt kê trang đã có (`NAV_ITEMS`: Trang chủ, Nhật ký, Sự kiện, Bí mật, Đã lưu). Trang **Bí mật** (`secret/secret.html`) có phần tặng sao từ lát 7; lát 8 thêm các Bí mật vào cùng trang. Thanh dưới trên điện thoại tự chia đều theo số mục.
- Trang cần đăng nhập gọi `requireUser()` (`js/session.js`). Nút gửi form để `disabled` trong HTML và chỉ bật sau khi JS gắn listener `submit`: trước lúc đó, nhấn Enter sẽ gửi form kiểu GET và đưa mật khẩu lên URL.

## 3. Luật dùng token

1. **Không tự đặt màu, cỡ chữ, khoảng cách hay bo góc** trong trang hoặc trong component mới. Mọi giá trị đều là `var(--…)` lấy từ `css/tokens.css`.
2. **Thuộc tính `style` trong HTML** chỉ dùng để chỉnh biến của component, ví dụ `style="--cluster-gap: var(--space-6)"`. Thiếu kiểu dáng nào thì thêm class vào `components.css`, kèm ví dụ trong styleguide.
3. **Màu trang trí** (`--color-petal`, `--color-ribbon`, `--color-branch`, `--color-wax…`, `--color-star…`, `--color-border`) không bao giờ dùng cho chữ.
4. **Mốc màn hình duy nhất là 640px.** Dưới mốc này: tờ thư bỏ lề, thanh điều hướng chuyển xuống đáy màn hình. Ngoại lệ duy nhất là dấu cặp đôi: nó xếp dọc theo bề rộng của chính nó (container query, hẹp hơn 36rem), vì hai mây suy nghĩ đặt cạnh nhau cần mỗi mây rộng ≥ 284px.

### Canh lề và canh chữ

Chữ phải khớp với khung chứa nó, không lệch khung, nhìn gọn mắt. Kiểm tra bằng mắt ở 1280px và 375px, và đo mép trái bằng `getBoundingClientRect()` khi nghi ngờ.

1. **Tiêu đề và khối bên dưới chung một mép trái.** Tiêu đề mục, nhãn ô và khung điền (ô nhập, tấm vé, thẻ, phong thư) phía dưới bắt đầu ở cùng một vạch. Khung điền rộng tràn cột (có thể giới hạn bằng `max-width`, như `.invite-card__ticket` và `.code-entry__input` cùng 26rem). Không để khung hẹp nằm giữa cột dưới một tiêu đề canh trái.
2. **Hai cột cạnh nhau dùng cùng một khuôn:** tiêu đề → khối chính tràn cột → hàng điều khiển nhỏ (nút, chấm tiến độ, dòng lỗi). Hàng điều khiển nhỏ được canh giữa dưới khối chính, như chân tấm vé và nút "Gửi lời mời".
3. **Chữ trong khung một dòng nằm giữa theo chiều dọc.** Ô nhập chữ cỡ lớn (từ `--text-xl` trở lên) không được kế thừa giãn dòng 1.75 của chữ thân bài: đặt chiều cao cố định, bỏ đệm trên/dưới (`padding-block: 0`) và `line-height: var(--leading-tight)`, để trình duyệt tự canh giữa dù font nào đang hiển thị (kể cả font dự phòng lúc Lora chưa tải xong).
4. **Chữ giãn ký tự (`letter-spacing`) canh giữa thì bù `text-indent` bằng đúng khoảng giãn**, nếu không cả chuỗi lệch sang trái một khoảng (xem `.invite-card__half`, `.code-entry__input`).
5. **Chữ đi kèm icon** (nút, `.meta`, `.expiry`, `.field__error`) dùng `display: inline-flex; align-items: center`. Khi chữ có thể xuống nhiều dòng thì dùng `flex-start` và đẩy icon xuống bằng đơn vị `em` cho khớp dòng đầu (như `.field__error .icon`), không chỉnh bằng số px lẻ.

### Màu và tương phản

Tỉ lệ đo trên tờ thư `--color-paper`, trừ khi ghi khác. Chữ cần ≥ 4.5 : 1, viền ô nhập và các phần của control cần ≥ 3 : 1.

| Token | Màu | Dùng cho | Tương phản |
|---|---|---|---|
| `--color-desk` | #F4E2E5 | nền bàn | – |
| `--color-paper` | #FBEFF0 | tờ thư, thanh dưới | – |
| `--color-surface` | #FFFAFA | ô nhập, thẻ | – |
| `--color-letter` | #FDF0EA | giấy viết thư màu mơ hồng (`.letter-paper`: trang nhật ký, ô viết, modal đọc và viết); `--color-letter-line` #F0D2D4 là dòng kẻ trên đó | – |
| `--color-envelope` | #F6E1E4 | phong thư, banner, nhãn | – |
| `--color-text` | #4A3036 | nội dung | 10.6 |
| `--color-text-muted` | #765A61 | chữ phụ, bộ đếm, chữ gợi ý | 5.5 (4.9 trên phong thư) |
| `--color-ink` | #9A3A5C | tiêu đề, link, nút chính | 6.0 (5.4 trên nền bàn) |
| `--color-ink-strong` | #8A3453 | hover, chữ trên nhãn | 6.2 trên phong thư |
| `--color-ink-faded` | #85646E | mực đã phai: Status gần hết 24 giờ | 4.6 (5.0 trên ô nhập) |
| `--color-on-ink` | #FFFFFF | chữ trên nút chính | 6.7 trên mực |
| `--color-danger` | #A3263F | lỗi, nút xóa | 6.4 |
| `--color-border-field` | #A87283 | viền ô nhập, bộ tăng giảm, nhóm lựa chọn | 3.5 (3.1 trên nền bàn) |

Nền phía sau hộp thoại và modal: `--color-backdrop`. Modal làm nhòe thêm trang phía sau bằng `--backdrop-blur` (6px); khung modal vẫn là giấy đặc, không trong suốt.

### Chữ

- **Dancing Script** (`--font-script`): chỉ cho chữ ngắn như tên hai người, tiêu đề, ngày viết tay, con số. Không dùng cho đoạn văn.
- **Lora** (`--font-body`): mọi nội dung, cỡ 17px, giãn dòng 1.75. Độ dài dòng tối đa là `--measure` (64ch).
- **Lá thư** (`.letter-paper`, mọi chỗ có nhật ký): giãn dòng cố định `--ruled-pitch` 32px = khoảng cách dòng kẻ; `--ruled-offset` -7px đặt dòng kẻ khoảng 2px dưới chân chữ Lora 17px. Đổi cỡ chữ trang thì đo lại `--ruled-offset` ở styleguide.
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
| Form | `.field` (`__label` `__hint` `__error` `__footer`), `.input`, `.password-field` (`__toggle`), `.textarea` (`--lined`), `.counter` (`--over`), `.segmented` (cách đếm: Ngày · Tháng · Năm · Sinh nhật), `.date-input` (`fieldset.field` mang `name` của trường, `__box` `__part[data-part=day|month|year]` `__slash`; ngày gõ thành ba ô, dựng bằng `js/date-input.js`), `.switch`, `.stepper`, `.lockable` + `.locked-note` |
| Nội dung | `.card`, `.summary` (`__header` `__more`), `.badge` (`--muted`), `.milestone` + `.postmark` (`--today`: chữ "Hôm nay" thay số), `.stamp` (ví sao: `__inner` `__value` `__icon` `__sprig`, chỉ có con số và ngôi sao, không ghi chữ; tên đọc được nằm trong `aria-label` "N sao trong ví"; `--sm`: con tem nhỏ ở trang chủ), `.secret` (mục Bí mật bên dưới) |
| Ghép đôi | `.invite-card` (vé mời: `__ticket` `__code` `__half` `__perforation` `__footer` `__copy` `__quota`; `--copied` `--busy` `--compact`), `.code-entry` (`__input` `__progress` `__dot` `__dot--filled`; `--complete`), `.expiry` (`--soon`: còn dưới 12 giờ), `.airmail` (lời mời đang gửi: `__body` `__to` `__name` `__footer`), `.letter` (lời mời đến: `__seal` `__body` `__name` `__footer`; `--leaving`) + `.letter-stack`, `.couple-seal` (`__names` `__person` `__signature` `__name` `__ribbon` `__emblem` `__count` `__day` `__since`; `--just-paired`) |
| Status | `.postscript` (mây suy nghĩ: `__cloud` (nút khi là mây của mình) `__art` `__body` `__text` `__ink` `__prompt` `__note` `__when` `__corner` `__form` `__input`; `--mine` `--empty` `--editing` `--locked` `--loading` (trang chủ: mây nhạt + hai `.skeleton--line` khi đang tải); chuyển động `--opening` `--drying` `--fading` `--writing` `--erasing` `--evaporating`; biến `--postscript-age`, `--postscript-mirror`), `.counter[data-from]`. Không tải được Status: `.error-state.couple-seal__error` thay chỗ hai mây, dấu cặp đôi vẫn hiện. Mây tỉ lệ 320 : 276, rộng ≥ 284px thì 60 ký tự ở 20px nằm gọn trong lòng mây |
| Nhật ký | `.letter-paper` (lá thư, dùng chung cho mọi chỗ có nhật ký: giấy `--color-letter`, dòng kẻ `--color-letter-line` chỉ trong vùng chữ, cách nhau `--ruled-pitch` tính từ mép trên phần chữ và nâng lên `--ruled-offset` cho sát chân chữ, ren vỏ sò `--color-petal-light` trên và dưới (`::before` `::after`), viền 1.5px trong suốt, bóng `--shadow-sheet`; mọi khối bên trong cao đúng bội số của `--ruled-pitch` nên chữ nào cũng ngồi trên dòng kẻ), `.composer` (ô viết trang mới: một nút `.letter-paper` chứa `__text` (ba dòng đầu của chữ đang viết dở, `--draft`, hoặc chữ gợi ý), bấm vào thì mở modal viết; `__footer` có gợi ý "5 phút để sửa" hoặc `.locked-note`; khi `PAUSED` bọc trong `fieldset.lockable[disabled]`), khu "Đang viết" (`section.stack--lg` gồm `h2.section-title--sm` + `ol.timeline`, giữa ô viết và dòng thời gian, chỉ hiện khi có trang `DRAFT`), `.timeline` (`<ol>`, mỗi trang một `<li>`; `--compact` cho trang chủ), `.entry` (là một `.letter-paper`, không hoa lá; thân cắt 4 dòng, bỏ dòng trống khi bị cắt; `--readable` bấm vào trang mở modal đọc; `--editable` viền đứt nét của trang `EDITABLE`, `--draft` cùng viền cho trang `DRAFT` ở khu "Đang viết" (không đồng hồ), `--compact` cắt 3 dòng không nút; `__header` `__date` (`<time>`, ngày viết tay cùng cỡ chữ trang) `__time` (giờ, ẩn kiểu `.visually-hidden`, hiện dần khi rê chuột vào trang hoặc trang có focus; trang có `tabindex="-1"` nên chạm vào trang trên màn cảm ứng cũng hiện) `__title` `__body` `__more` ("Đọc tiếp", chỉ khi thân bị cắt) `__actions` `__footer` `__signature` `__save` (`aria-pressed`) `__private` (nhãn, đồng hồ, nút chỉ có khi `EDITABLE`); mỗi hàng nút cao đúng hai dòng kẻ; chuyển động `--drying` (hết 5 phút: viền đứt nét nhạt dần), `--fresh` (vừa ghi: mực khô), `--arriving` (trang mới của người ấy hiện từ trên xuống), `--leaving` (thu hồi, bỏ lưu), `__save--marking` (dấu trang rơi xuống)). Dựng bằng `mountEntry()`. Modal đọc và viết: `.modal--diary` (mặt bàn `--color-envelope` chấm bi) + `.diary-reader` (`__page` là một `.letter-paper` rộng hơn với `__vine` nhành lá leo mép phải (ẩn trên điện thoại) và `__roses` chùm hoa hồng góc dưới phải; chữ lấp đủ `--diary-lines` (12) dòng, lá thư như nhau ở mọi trang; `__text` `__title` `__body` `__signature` (đọc: chỉ ở trang cuối; góc dưới trái, đối xứng với chùm hồng qua `--letter-corner`, tâm chữ ngang tâm hai bông hồng) `__measure` (bản sao ẩn để đo) `__bar` `__pager` (Trang trước, "1 / 3", Trang sau) `__count`; lật trang `__page--next` `__page--prev`), dựng bằng `openDiaryReader()`; modal viết thêm `.diary-writer` (`__field` `__page` `__viewport` (khung cao đúng một trang, cuộn theo từng trang) `__input` (ô chữ trong suốt, cao theo chữ) `__spacer` `__mirror` (bản sao ẩn để biết con trỏ ở dòng nào) `__actions`; viền focus và viền lỗi vẽ quanh cả lá thư), dựng bằng `openDiaryWriter()` |
| Sự kiện | `.event-list` (`<ol>` trên trang Sự kiện, `<ul>` ở khối tóm tắt trang chủ; màn hẹp thì chữ xuống dưới con dấu), `.event-card` (`.card` gồm `.milestone` + `__actions` với Sửa / Xóa `btn--quiet`; `__body` `__name` `__origin` (`<time>`) `__next`; đúng ngày mốc thì `__next` thành `.badge` có `i-gift`; sửa tại chỗ thì thẻ thay bằng `.card.event-form`: tên, `.date-input`, `fieldset.field` "Cách đếm" chứa `.segmented`). Dựng bằng `eventMilestone()` |
| Tặng sao | `.star-desk` (ví cạnh form tặng; màn hẹp thì ví thành một hàng trên form), `.wallet` (`__total`: "Đã nhận N sao" dưới con tem), form tặng là `.card` có `.give-form__amount` (`.stepper` + gợi ý "Hôm nay còn tặng được N sao"; `input[type=hidden][name=amount]` để lỗi của server hiện đúng dưới số sao), `.gift-list` + `.gift` (một lượt tặng: `__stars` sao vàng và con số viết tay, `__body` `__message` cắt 2 dòng, `__when`; là nút mở modal, hoặc khối thường khi không mở được), `.gift-letter` (lượt tặng đọc trong modal: `__stars` đúng chừng ấy ngôi sao lệch nhẹ như tem dán tay, `__message`, `__footer` `__signature` `__when`), `.star-summary` (`__side`: khối Bí mật ở trang chủ). Dựng bằng `js/star-gift.js` |
| Bí mật | `.secret` (một phong thư nhìn từ mặt sau, BR-SC-15: `__envelope` (khung theo tỉ lệ ảnh, là nút khi bấm được: đọc hoặc sửa; tiêu đề co theo bề rộng bằng `cqi`) `__art` (`img/secret-envelope.svg` khi đóng, `secret-envelope-open.svg` khi nắp mở) `__seal` (dấu sáp `seal` ở mũi nắp) `__stamp` (`.stamp--xs`: con tem giá) `__broken` (`img/seal-broken.svg`, sáp nứt đôi) `__title` (`--empty`: "Không có tiêu đề") `__note` (chữ phụ "Chỉ mình bạn thấy", "Mở ngày 06/12" trong một `.badge`, nổi trên mép trên phong thư, chỉ hiện khi rê chuột vào thẻ hoặc thẻ có focus) `__actions`; `--sealed` `--open` (`PRIVATE`) `--opened` `--dim` (chưa đủ sao: sáp, tem nhạt); chuyển động `--cracking` (vừa mở: sáp vỡ rồi modal đọc mở) `--leaving`), `.secret-grid` (2 cột, điện thoại 1, canh đỉnh: khung `__envelope` luôn là thân phong thư 400 : 250, mọi thẻ chừa phía trên `margin-top: 15%` cho nắp mở vươn lên, nên thân phong thư mọi trạng thái ngang hàng), `.secret-composer` (ô "Viết Bí mật mới" viền đứt nét), `.skeleton--envelope`, `.secret-waiting` (trang chủ: phong thư nhỏ + "{tên} có Bí mật đang chờ bạn mở"), `.price-picker` (con tem + `.stepper` có `.stepper__input` gõ được, `name="price"`), `.modal--price` + `.price-form` (modal "Niêm phong" / "Đổi giá"). Đọc và viết dùng lại modal nhật ký: `.diary-reader__page--secret` (sáp nứt `.diary-reader__seal` ở mép trên, tiêu đề viết tay), `.diary-reader__note` ("Mở ngày 06/12"), `.diary-writer__title` (ô tiêu đề cao hai dòng kẻ), `.diary-writer--priced` (giá đứng đầu thanh dưới lá thư; lật trang thành hàng riêng `.diary-writer__pages`; điện thoại: hai nút xếp dọc). Bản lưu trên trang Đã lưu: `.entry--secret` + `.entry__seal`. Dựng bằng `js/secret-card.js`, trang ở `secret/secrets.js` |
| Chia tay & Kỷ niệm | `.couple-seal--paused` (ruy băng nét đứt, hình cặp đôi và tên nhạt đi; ngay dưới là `.banner` không có `role`, dòng thời gian còn lại là `role="timer"`, nút "Khôi phục" chỉ cho người bấm), `.couple-row` (mục "Cặp đôi" ở trang Tài khoản: `__who` `__name` `__note`, nút bên phải), `.keepsake-grid` (`<ul>` tự chia cột, bó thư rộng ≥ 17rem) + `.keepsake` (link một kho: `__bundle` gồm `__sheet` `__sheet--back` (xoay quanh tâm nên chỉ ló ở hai góc) `__ribbon--down` `__ribbon--across` `__seal` (symbol `seal`) `__names` ("Bạn và Lan" viết tay); `__dates`), `.archive-head` (`__back` link "Kỷ niệm" lùi sang trái để nét mũi tên thẳng mép tiêu đề, `__dates`). Trong một kho: `.tabs` "Nhật ký" / "Bí mật" không ghi số; trang nhật ký là `.entry` không nút, `--draft` + nhãn "Chưa đăng" cho trang chưa từng đăng, nhãn "Đã lưu" cho bản đã lưu của người kia; Bí mật là `.secret` trong `.secret-grid`, dòng trạng thái là `.badge--muted` trong `__actions` (luôn hiện) |
| Thông báo | `.banner` (`--error`, `__icon` `__body` `__title`; nút trong banner xuống dòng trên màn hẹp thì thẳng mép chữ, không thẳng mép icon), `.toast-region` + `.toast` (`--error`), `.dialog`, `.modal` (`__header` `__title` `__close` `__body`; `--closing` khi đang đóng), `.notice-group` (nhóm "Hôm nay" / "Trước đó" trên trang Thông báo: `h3.section-title--sm` + `.notice-list`), `.notice-list` (`<ol>`, mỗi thông báo một `<li>`, ngăn bằng vạch `--color-paper-line`), `.notice` (link sang trang của chức năng: `__motif` vòng tròn chứa hình theo chức năng, `--star` `--seal` `--couple`…; `__body` `__text` `__time` (`<time>`, "5 phút trước") `__dot` (chấm mực bên phải); `--unread`: chữ đậm, chấm mực; đã đọc: chữ phụ; nền `--color-envelope` khi rê chuột, tràn ra hai bên `--space-3` để chữ vẫn thẳng mép tiêu đề nhóm). Dựng bằng `js/notice.js` |
| Trạng thái | `.empty` (`__art` `__title` `__text`), `.skeleton` (`--title` `--line` `--block`), `.error-state` |
| Hình | `.illustration` (hình minh họa lớn giữa trang chào, có alt mô tả) |
| Trang chào | `.welcome-links` (hai link cách nhau `.welcome-links__petal`), `.welcome-link` (link viết tay không khung, nét lượn sóng `wave.svg` vẽ ra dưới chữ khi chữ hiện đủ, theo biến `--type-in-done`), `.type-in__char` (một ký tự hiện dần, biến `--type-in-delay`), `.petal-fall` (lớp cánh hoa rơi phủ cửa sổ, `__petal` rơi / `__sway` lắc ngang và xoay / `__art` lật, `__art--light` cánh nhạt; biến `--petal-x` `--petal-size` `--petal-fall` `--petal-delay` `--petal-sway` `--petal-sway-time` `--petal-spin` `--petal-flip-time`). Chỉ dùng ở trang chào |
| Tab trong trang | `.tabs` + `.tabs__tab[aria-selected]` (role `tablist` / `tab`) |

**Thêm component mới:**
1. Viết vào `components.css`, chỉ dùng token.
2. Thêm ví dụ vào `styleguide.html` trong một `.sg-example`; ô HTML mẫu được sinh tự động từ ví dụ.
3. Ghi tên class vào bảng trên.

## 5. Icon và hình

- **`img/icons.svg`:** sprite trên lưới 24, nét 1.6, màu `currentColor`. Hầu hết tự vẽ; từ lát 5 icon mới lấy từ thư viện giấy phép MIT/ISC rồi chỉnh về nét 1.6: `i-quill` (Tabler "feather"), `i-undo` (Lucide "undo-2"), `i-book-open` (Oreo Doodle "book-open", nét vẽ tay). Nguồn và nguyên văn giấy phép ở `img/LICENSE-icons.txt`; thêm icon từ thư viện thì ghi thêm vào đó và vào chú thích đầu sprite. Không dùng bộ CC-BY (phải ghi công trên giao diện) hay GPL.
  - Trong HTML: `<svg class="icon" aria-hidden="true"><use href="/img/icons.svg#i-bell"></use></svg>`.
  - Trong JS: `icon('i-bell')`.
  - Danh sách đầy đủ ở styleguide.
- **Symbol nhiều màu** trong cùng sprite:
  - `logo`;
  - `petal` (cánh hoa trước tiêu đề);
  - `petal-fall` (cánh hoa rơi ở trang chào: ruột theo `currentColor`, viền hồng nhạt như cánh rơi trên nhành hoa);
  - `seal` (dấu sáp, màu sáp lấy theo `color`);
  - `sprig` (cành hoa trên tem);
  - `star` (sao vàng bóng: mọi chỗ nói tới sao, kể cả trong nút; màu theo `--color-star…`);
  - `couple` (người đàn ông và người phụ nữ nhìn nghiêng, đối mặt sắp hôn, trong vòng tròn; nét mực, ba trái tim màu ruy băng; giữa dấu cặp đôi);
  - `thought-cloud` (mây suy nghĩ chứa Status: gợn mây nét cọ dày giữa, thon hai đầu, móc vào trong ở chỗ nối, hai bong bóng góc dưới trái; nét theo `currentColor`, nền màu giấy; viewBox 320 × 276). Hình được sinh bằng hình học (đường tròn cho từng gợn, nét cọ là đa giác thon), không vẽ tay từng điểm.
- **File riêng:** `branch.svg` (nhành hoa), `romeo-juliet.svg` (trang chào), `empty-envelope.svg` (trạng thái rỗng), `letter-roses.svg` (hai bông hồng, lá, tim, hoa vàng nhỏ: góc dưới phải lá thư nhật ký) và `letter-vine.svg` (nhành lá leo có tim và hoa nhỏ: mép phải lá thư), sinh bằng hình học (hồng là khối gợn sóng + nét xoắn ốc Archimedes đứt quãng, lá là hai đường cong bậc hai dọc một thân bezier), màu ghi thẳng trong file vì `<img>` không đọc được biến CSS; `empty-diary.svg` (sổ nhật ký còn trắng: sổ mở, bút lông vừa viết dòng đầu, trái tim, ruy băng ở gáy; sinh bằng hình học, mỗi nét mực là một nét cọ thon hai đầu như `thought-cloud`), `secret-envelope.svg` / `secret-envelope-open.svg` (phong thư Bí mật nhìn từ mặt sau: nắp đóng / nắp mở có giấy lót chấm bi và lá thư thò lên) và `seal-broken.svg` (dấu sáp nứt đôi), sinh bằng hình học như `letter-roses.svg`; `wave.svg` (gạch dưới tab đang chọn), `postmark-waves.svg`, `favicon.svg`.
- **Icon luôn có `aria-hidden="true"`.** Nút chỉ có icon phải có `aria-label`. Hình trang trí đặt `alt=""`.
- **Khi sửa file SVG:** chú thích `<!-- … -->` **không được chứa `--`** (ví dụ `var(--color-ink)`). XML coi đó là lỗi, trình duyệt bỏ phần còn lại của sprite.

## 6. JS dùng chung (`static/js/`)

| Module | Dùng cho |
|---|---|
| `api.js` | gọi `/api/**`, tự gắn CSRF, ném `ApiError {status, code, message, fields}` |
| `text.js` | đếm độ dài như backend (bỏ khoảng trắng hai đầu, NFC, code point) |
| `dom.js` | `el(tag, props, ...children)` (chữ luôn vào text node), `icon(name)`, `clear`, `$`, `$$` |
| `format.js` | `formatPairCode`/`normalizePairCode`, `PAIR_CODE_ALPHABET`, `PAIR_CODE_LENGTH` (BR-PC-1), `formatDate`, `formatTime`, `formatDateTime`, `formatLocalDate`, `formatLetterDate` ("21 tháng 11, 20:41"), `formatDayMonth` ("06/12", khác năm thì thêm năm: ngày mở Bí mật), `formatRelative` ("5 phút trước"), `isSameDay(value, now)` (nhóm "Hôm nay"), `formatRemaining` ("3:42", "14 giờ", "2 ngày 5 giờ"), `formatWrittenAt` ("viết lúc 08:12", "viết lúc 20:41 hôm qua"), `formatNumber`; luôn theo giờ `Asia/Ho_Chi_Minh` |
| `form.js` | `attachCounters()` cho ô có `data-max` (thêm `data-counter-from="10"` thì bộ đếm chỉ hiện khi còn ≤ 10 ký tự), `attachPasswordToggles()` + `hidePasswords(form)` cho `.password-field`, `showFieldErrors(form, apiError, {focus})` theo `name` (mặc định focus ô lỗi đầu tiên), `clearFieldErrors`, `withBusy(button, label, task)` |
| `dialog.js` | `confirmDialog({title, message, confirmLabel, danger, confirmIcon})` trả về `Promise<boolean>` |
| `modal.js` | `openModal({title, content, className, closeLabel, titleHidden, onClose})` (`titleHidden`: tiêu đề chỉ cho trình đọc màn hình) trả về `{dialog, close()}`: `<dialog class="modal">` + `showModal()` (giữ focus bên trong, Esc đóng), bấm ra nền mờ cũng đóng (chỉ khi cả lúc nhấn lẫn lúc thả đều ở nền, để kéo chọn chữ ra ngoài không đóng), trang nền không cuộn, đóng có chuyển động ngắn rồi trả focus về chỗ đã mở. Nội dung là node dựng bằng `el()` |
| `diary-reader.js` | `openDiaryReader(entry, {now, action, privateNote, secret, signature, note})` (`secret`: Bí mật đã mở, có sáp nứt, tiêu đề viết tay, modal chỉ có tên đọc được; `note`: dòng chữ trái thanh dưới) mở một trang nhật ký (hoặc bản đã lưu, có `title` thì tiêu đề ở dòng đầu trang 1) trong modal; tiêu đề modal là ngày giờ viết tay. Chia trang bằng đo thật sau `document.fonts.ready`: bản sao ẩn cùng bề rộng, tìm nhị phân đoạn dài nhất vừa `--diary-lines` dòng, cắt ở khoảng trắng / xuống dòng (không có thì cắt trong từ quá dài), không bao giờ cắt giữa một chữ có dấu (`Intl.Segmenter`), bỏ khoảng trắng ở chỗ cắt. Đổi bề rộng thì chia lại, giữ đoạn đang đọc. Lật bằng nút, ← → hoặc vuốt ngang; số trang báo qua `aria-live`. `action()` trả về nút dưới trang (Lưu / Bỏ lưu), modal chỉ đọc. Trả về `{dialog, close()}` |
| `diary-writer.js` | `openDiaryWriter({title, label, text, placeholder, hint, note, signature, maxLength, titleField, extra, hideTitle, actions, onClose})` (Bí mật: `titleField` thêm ô tiêu đề, `extra` là bộ chọn giá; `run(text, button, {title})`) mở modal viết trên cùng lá thư với modal đọc: ô chữ cao theo chữ nằm trong khung đúng một trang (`--diary-lines` dòng); khung cuộn theo từng trang tới trang có con trỏ (đo dòng của con trỏ trên một bản sao ẩn), nên viết quá dòng cuối thì tự sang trang mới, đưa con trỏ về trước thì về trang đó; "Trang trước" / "Trang sau" chỉ để xem, tới khi con trỏ di chuyển. `actions` là các nút dưới lá thư (`{label, icon, variant, role, submit, run(text, button)}`, mỗi lần chạy một nút; `submit` chạy khi Ctrl+Enter). `onClose(text)` nhận chữ còn lại khi đóng (người gọi giữ làm bản nháp). Trả về `{dialog, form, input, close(), text(), setNote(node), setActions(list), showErrors(apiError), clearErrors()}`. Bộ đếm chỉ hiện khi còn ≤ 500 ký tự (`COUNTER_FROM`); `DIARY_MAX_LENGTH` = `limits.diary-content` |
| `star-gift.js` | `giftRow(gift, {onOpen})` dựng một `.gift` từ `StarGiftResponse` (có `onOpen` thì là nút); `openGiftLetter(gift, {me, partner})` mở lượt tặng trong modal: tiêu đề "Khoa tặng bạn" / "Bạn tặng Khoa", chừng ấy ngôi sao, lời nhắn đầy đủ, chữ ký người tặng và ngày |
| `toast.js` | `toast(message, {type: 'success'|'error'})`; vùng toast là một popover thủ công (top layer), mở lại mỗi lần có toast nên hiện cả trên modal đang mở |
| `shell.js` | `mountShell({variant, active, user, nav, poll, onUnread})` trả về `{setUnread, refreshUnread, setUser, showNav}`; chuông tự hỏi số chưa đọc theo `pollIntervalMs` (`onUnread(count)` nhận mỗi lần có số mới; `refreshUnread()` hỏi ngay, sau khi đánh dấu đã đọc); `NAV_ITEMS` |
| `session.js` | `getCurrentUser()` (401 → `null`), `requireUser()` (chưa đăng nhập → `/auth/login.html?next=…`), `redirectIfSignedOut(error)` cho 401 giữa chừng, `safeNext(value)` (chỉ nhận đường dẫn nội bộ), `getCurrentCouple()` (403 `NOT_IN_COUPLE` → `null`), `JUST_PAIRED_KEY` (cờ `sessionStorage` để trang chủ chạy `.couple-seal--just-paired` một lần) |
| `pair-code-input.js` | `attachPairCodeInput(input)` cho `.code-entry__input`: tự in hoa, tự chèn gạch sau 4 ký tự, bỏ khoảng trắng, dấu gạch và dấu câu (giữ mọi chữ và số để server báo lỗi định dạng), nhận "k7m2 qx9p" khi dán, tô chấm tiến độ; trả về `{getCode, isComplete, clear}` |
| `invite-card.js` | `attachInviteCopy(card, getCode)`: nút sao chép của `.invite-card` (chép dạng `K7M2-QX9P`, dấu tích 2 giây, báo qua `role="status"`, lỗi clipboard → toast) |
| `postscript.js` | `mountPostscript(root, {mine, name, status, now, locked, onSave, onClear, onError})` dựng một mây suy nghĩ; trả về `{update(status, now), lock(bool), edit(text, {focus}), showErrors(error, {focus}), isEditing()}`. Mây của mình là một nút (bấm để viết hoặc sửa), nút xóa ở góc trên phải. `update` tự chọn chuyển động (chữ khác: viết mới; mất: bay hơi; chỉ đổi tuổi: đổi độ phai), không chạm mây đang viết; Enter lưu, Esc hủy; rời ô khi chưa sửa thì đóng, đã sửa thì giữ. `STATUS_MAX_LENGTH` = `status.max-length` |
| `diary-entry.js` | `mountEntry(entry, {now, receivedAt, compact, locked, arriving, fresh, onEdit, onWithdraw, onPublish, onRedraft, onSubmit, onMoved, onToggleSave, onUnsave, onCopyToDraft, onPublished, onRemoved, onError, reader})` dựng một `.entry` từ `DiaryEntryResponse`, `SavedItemResponse` (nhận ra bằng `savedAt`) hoặc trang nhật ký của `ArchiveItemResponse` (nhận ra bằng `origin`: chỉ đọc, không nút, nhãn "Chưa đăng" / "Đã lưu"); trả về `{node, update(entry, now, receivedAt), lock(bool), edit(text), isEditing(), open()}`. Bấm vào trang (trừ nút, hoặc khi vừa bôi đen chữ) hay Enter khi trang có focus thì mở `openDiaryReader()` (tắt bằng `reader: false`); nút Lưu / Bỏ lưu trong modal dùng chung code với nút trên trang nên hai nút luôn khớp, Bỏ lưu thành công thì đóng modal rồi trang trượt ra. Trang `EDITABLE` của mình: nhãn "Chỉ mình bạn thấy", đồng hồ "còn 3:42 để sửa" tính từ `editRemainingMs` + `performance.now()` (một bộ đếm giây chung cho mọi trang trên màn hình, không dùng giờ máy người dùng), Đăng ngay (`i-send`, khung khô lại ngay), Sửa (mở `openDiaryWriter()` có nhãn và đồng hồ; Lưu thay đổi, Ctrl+Enter; đóng modal thì chữ chưa lưu được giữ cho lần Sửa sau), Viết lại (`i-quill`: trang trượt ra, `onMoved` đưa nó sang khu "Đang viết" và mở modal viết), Thu hồi (hỏi lại). Trang `DRAFT` của mình (`.entry--draft`, nhãn "Chỉ mình bạn thấy", không đồng hồ): Đăng (5 phút mới, trang trượt ra rồi `onMoved` đặt lên đầu dòng thời gian), Sửa (modal viết có Lưu nháp và Đăng — Ctrl+Enter), Thu hồi. Hết giờ khi đang sửa thì giữ chữ, đồng hồ thành "hết giờ sửa"; server từ chối thì hiện lỗi dưới lá thư và nút "Chép vào trang mới" (đóng modal, `onCopyToDraft` mở modal viết trang mới với chữ đó). Khi `locked` (`PAUSED`) trang `EDITABLE` hoặc `DRAFT` của mình vẫn có nhãn "Chỉ mình bạn thấy" nhưng không có đồng hồ và nút. Trang của người ấy: Lưu / Đã lưu. Bản đã lưu: Bỏ lưu (hỏi lại khi bản gốc đã bị xóa, BR-SV-3). Toast dùng lại động từ của nút. Mỗi trang là một `<article>` có tên đọc được (ngày + chữ ký). Xuất lại `DIARY_MAX_LENGTH` và `COUNTER_FROM` của `diary-writer.js` |
| `date-input.js` | `createDateInput({id, legend, name})` dựng và gắn một `.date-input`; `mountDateInput(fieldset)` gắn vào markup sẵn có. Chỉ nhận số, đủ số thì sang ô sau (ngày bắt đầu bằng 4–9, tháng bắt đầu bằng 2–9 là đủ ngay), gõ `/` `.` `-` hoặc dấu cách cũng sang ô sau, Backspace ở đầu ô lùi về ô trước, dán "14/02/2000", "2000-02-14" hay "14022000" thì điền đủ ba ô. Trả về `{value(), set(iso), focus()}`: `value()` cho `{iso}` (`iso: null` khi cả ba ô trống, để server báo thiếu), hoặc `{error}` khi thiếu ô hay ngày không có thật. Ngày có nằm trong khoảng cho phép không do server quyết. `showFieldErrors` đặt lỗi dưới cả nhóm và focus ô đầu |
| `event-card.js` | `eventMilestone(event, {id, heading})` dựng `.milestone` của một `EventResponse` (con dấu = `elapsed`, tên, ngày gốc, dòng mốc tiếp theo); `nextMilestoneText(event)` ("Còn 88 ngày nữa là tròn 500 ngày", "Ngày mai tròn 100 ngày", "Hôm nay tròn 500 ngày", "Sinh nhật vào ngày 14/02/2027, còn 71 ngày", "Hôm nay là sinh nhật"); `isMilestoneToday(event)` theo `nextMilestone.daysUntil === 0` (không theo con dấu); `COUNT_TYPES` (Ngày · Tháng · Năm · Sinh nhật). Mọi con số do server tính |
| `type-in.js` | `typeIn(nodes, {start, step})`: chữ của từng phần tử hiện dần từng ký tự (tách theo grapheme, chữ có dấu là một ký tự), lần lượt từng phần tử; tên đọc cho trình đọc màn hình vẫn là cả chữ (`aria-label`). Không làm gì khi `prefers-reduced-motion` |
| `falling-petals.js` | `mountFallingPetals(layer)`: đổ cánh hoa vào `.petal-fall` (khoảng 1 cánh mỗi 80px bề ngang, 8–18 cánh, vị trí và nhịp ngẫu nhiên, đã rơi sẵn giữa chừng khi mở trang) rồi hiện lớp. Không làm gì khi `prefers-reduced-motion` |
| `secret-card.js` | `secretCard(secret, {partnerName, balance, paused, onOpen, onRead, onToggleSave, onEdit, onSeal, onChangePrice, onWithdraw, onDelete})` dựng một `.secret` theo góc nhìn (`mine`) và trạng thái; `secretEnvelope(secret, {label, onClick})` chỉ phong thư (trang chủ; không có `price` thì không có tem); `archivedSecretCard(item, {partnerName, onRead})` một Bí mật trong kho Kỷ niệm, `archivedNote(item, partnerName)` dòng dưới phong thư ("Chưa niêm phong", "Lan chưa mở", "Lan đã mở", "Đã lưu") |
| `keepsake.js` | `keepsake(archive)` dựng một `a.keepsake` (bó thư) từ `ArchiveSummaryResponse`, link sang `archiveUrl(id)`; `archiveSpan(archive)` ("12/03/2026 – 18/12/2026"); `ARCHIVES_PAGE` |
| `price-picker.js` | `pricePicker({value, onChange})` (con tem + bộ tăng giảm gõ được, 1–`SECRET_MAX_PRICE`, mặc định `DEFAULT_PRICE` 10); `openPriceModal({title, value, current, label, run})` (chọn đúng giá đang có: nút "Chọn giá khác") |
| `refresh.js` | `everyWhileVisible(task, ms)`: chạy `task` mỗi `ms` khi tab đang hiện và ngay khi quay lại tab, không chạy chồng; trả về hàm dừng. Dùng cho trang Ghép đôi, trang chủ, mục "Cặp đôi" ở trang Tài khoản và chuông |
| `notice.js` | `noticeRow(notice, {now, onOpen})` dựng một `a.notice` từ `NotificationResponse` (hình theo loại, chữ của server, giờ tương đối); `markRowRead(link)`; `NOTICE_TARGETS` (loại → trang: sao và Bí mật → `/secret/secret.html`, nhắc Sự kiện → `/event/events.html`, lời mời mới, bị từ chối, hết hạn, bị hủy → `/pairing/pair.html`, được đồng ý → `/`, chia tay (tim vỡ `i-heart-break`) và khôi phục (`couple`) → `/`, kết thúc (dấu sáp `seal`) → `/breakup/archives.html`; loại chưa có trong bảng → `/`), `noticeTarget(type)` |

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
- **Thao tác không lấy lại được** thì hỏi lại bằng `confirmDialog`, ví dụ bỏ lưu khi bản gốc đã bị xóa (BR-SV-3), xóa Bí mật, chia tay. Chỉ hỏi khi mất **nội dung có giá trị**: xóa Status (vài chữ sống 24 giờ, gõ lại được ngay) không hỏi lại, nét gạch xóa là phản hồi.
- **Chữ trên nút** nói đúng điều sẽ xảy ra ("Tặng 3 sao"), và toast dùng lại đúng động từ đó ("Đã tặng 3 sao cho Khoa."). Nút không bấm được thì chữ trên nút nói lý do ("40 sao, cần thêm 16 sao").
- **Mỗi màn hình tối đa một nút `--primary`.**
- **Xem trọn một nội dung** (một lượt tặng sao, một trang nhật ký, một Bí mật) thì mở bằng modal (`openModal()`), không sang trang khác hay mở rộng tại chỗ.

## 8. Những điều không làm

- Gradient loang làm nền, thẻ kính mờ, bóng xám `rgba(0,0,0,.1)`, icon emoji, chữ IN HOA làm nhãn, viền trái tô màu.
- Bỏ viền focus. `:focus-visible` luôn hiện viền mực.
- Animation trang trí tự chạy. Ngoại lệ duy nhất là trang chào (chưa đăng nhập): hai link hiện dần từng ký tự một lần và cánh hoa rơi liên tục (§1). Ngoài trang chào chỉ có chuyển động đáp lại thao tác (toast, công tắc, vòng xoay đang gửi, khung xương đang tải, thư vừa trả lời trượt ra, hình cặp đôi hiện ra và nảy nhẹ một lần khi vừa ghép đôi; mây suy nghĩ: mây phồng nhẹ khi bắt đầu viết, mực ướt khô lại khi lưu, chữ của người ấy hiện ra theo nét mực khi vừa đổi, nét gạch khi xóa, bay hơi khi hết hạn, bộ đếm hiện ra khi gần chạm giới hạn; nhật ký: khung đứt nét khô thành trang thường khi hết 5 phút, mực khô khi vừa ghi, trang mới của người ấy hiện từ trên xuống, trang trượt ra khi thu hồi hoặc bỏ lưu, dấu trang rơi xuống khi bấm Lưu; modal: khung hiện lên nhẹ và nền mờ dần khi mở, lùi xuống nhanh hơn khi đóng; modal đọc nhật ký: trang mới trượt vào khi lật) và tất cả tắt khi `prefers-reduced-motion`.
- Dùng Dancing Script cho đoạn văn hoặc chữ nhỏ dưới 20px.
- Thêm thư viện CSS hoặc JS, bước build, hay font từ CDN.

## 9. Email (`resources/mail/`)

Email nhắc Sự kiện (SPEC §7.4) theo mẫu **"Thư niêm sáp"** (chọn ngày 19/12/2026): tờ thư buộc ruy băng, dấu sáp ở giữa, mọi chữ canh giữa.

- **Template:** `mail/notification.html` (+ bản chữ thường `notification.txt`), dựng bằng Thymeleaf trong `NotificationEmailComposer`.
- **Giới hạn của email client:** không có `<style>`, biến CSS, web font, SVG hay media query; ảnh từ `localhost` không tải được. Vì vậy dùng layout bảng và `style` nội tuyến. Token được ghi thẳng giá trị nhưng giữ đúng thang:
  - tờ thư như `.sheet`: giấy `--color-paper`, rộng `--sheet-width-narrow` 544px, bo `--radius-paper`, bóng `--shadow-sheet`, đặt trên nền bàn `--color-desk`;
  - nút như `.btn--primary`: cao `--tap` 44px, bo `--radius-button`;
  - chữ 17px (lời chào), 20px (câu nhắc, màu mực), 13px (chân thư, chữ phụ);
  - khoảng cách theo bậc 4px.

  Mọi mã màu phải có trong `tokens.css`; `NotificationEmailComposerTest` kiểm tra điều này.
- **Font:** `'Palatino Linotype', 'Book Antiqua', 'Times New Roman', serif`. Không dùng Georgia: font này thiếu dấu chồng (ắ, ế…) nên trình duyệt vẽ dấu lệch ra cạnh chữ.
- **Phần viết tay** (ruy băng `--color-ribbon` 8px như `.keepsake__ribbon`, dấu sáp `seal` màu `--color-wax` với bóng `--shadow-stamp`, chữ "LoveSecret" Dancing Script `--text-4xl`):
  - là ảnh `mail/images/header.png`, vẽ gấp đôi kích thước (1090 × 290 cho khung 544 × 144) để nét sắc trên màn hình dày điểm;
  - được đính kèm trong thư với `Content-ID` `lovesecret-header` (`InlineImage`), nên client hiện ngay mà không phải tải ảnh từ mạng;
  - có `alt="LoveSecret"` cho client chặn ảnh.

  Đổi hình thì vẽ lại bằng symbol `seal` và font Dancing Script tự host, rồi chụp nền trong suốt ở tỉ lệ 2×.
