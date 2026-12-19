---
name: concurrency-patterns
description: Cách chống race condition với Spring Data JPA + MySQL (InnoDB) và cách viết test đồng thời, kèm lời giải cho từng tình huống ở docs/SPEC.md §7.2 của LoveSecret (ghép đôi, tặng sao, mở Bí mật, chia tay). Dùng khi thiết kế hoặc cài đặt thao tác có thể chạy song song, hoặc khi viết test đồng thời.
---

# Chống race condition trong LoveSecret

Tên bảng/cột dưới đây theo `docs/DATA-MODEL.md`. Lát nào làm khác thì cập nhật cả hai file.

## Nguyên tắc
1. **Kiểm tra rồi ghi (check-then-act) trong cùng transaction vẫn không an toàn.** MySQL InnoDB mặc định chạy ở `REPEATABLE READ`: lệnh `SELECT` thường đọc snapshot, nên hai transaction có thể cùng đọc "còn đủ sao" rồi cùng trừ. Muốn an toàn thì phải để **CSDL** quyết định, bằng một trong bốn cơ chế dưới đây.
2. **Luật ở tầng CSDL là hàng rào cuối:** ràng buộc `UNIQUE`, `CHECK`, khóa ngoại.
3. Mỗi thao tác nghiệp vụ là **một** `@Transactional` ở tầng service. Mọi bước kiểm tra và ghi nằm trong đó; thất bại thì ném exception nghiệp vụ và rollback toàn bộ.
4. **Trạng thái phụ thuộc thời gian được suy ra, không chờ job** (SPEC §7.3). Câu điều kiện luôn kèm mốc cắt thời gian. Thao tác gặp dữ liệu "đã hết hạn nhưng chưa được chốt" phải xử lý theo trạng thái suy ra (xem phần Ghép đôi và Chia tay).

## Bốn cơ chế: chọn theo tình huống

| Cơ chế | Khi nào dùng | Cách làm |
|---|---|---|
| **Ràng buộc UNIQUE** | Chặn bản ghi trùng | `UNIQUE` trong schema; `DataIntegrityViolationException` thành lỗi nghiệp vụ (xem bẫy rollback-only bên dưới) |
| **UPDATE có điều kiện (atomic)** | Đổi một dòng nếu nó còn ở trạng thái mong đợi; cộng/trừ số có giới hạn | `@Modifying @Query("update … set … where id = :id and <điều kiện>")` trả về số dòng bị ảnh hưởng. `0` nghĩa là điều kiện không còn đúng, ném lỗi |
| **Khóa bi quan** (`SELECT … FOR UPDATE`) | Phải đọc nhiều thứ rồi mới quyết định, liên quan nhiều dòng | Repository: `@Lock(LockModeType.PESSIMISTIC_WRITE)`; khóa xong mới kiểm tra điều kiện |
| **Khóa lạc quan** (`@Version`) | Xung đột hiếm, chấp nhận báo "dữ liệu vừa thay đổi, thử lại" | Thêm cột `@Version`; bắt `ObjectOptimisticLockingFailureException` và đổi thành lỗi nghiệp vụ |

**Vì sao UPDATE có điều kiện an toàn:** trong InnoDB, `UPDATE` luôn đọc bản commit mới nhất và khóa dòng đó (current read), bất kể snapshot của transaction. Lưu ý với JPA: query `@Modifying` đi thẳng xuống CSDL, bỏ qua persistence context. Dùng `@Modifying(clearAutomatically = true)` hoặc load lại entity nếu cần đọc tiếp trong cùng transaction.

**"Chèn nếu chưa có" rồi UPDATE:** dùng `INSERT … ON DUPLICATE KEY UPDATE col = col`, **không** dùng `INSERT IGNORE`. Hai lý do:
- Chèn trùng khóa bằng `IGNORE` đặt khóa **đọc (S)** lên dòng đã có. Hai transaction cùng giữ khóa S rồi cùng xin khóa ghi (X) để UPDATE, nên deadlock. `ON DUPLICATE KEY UPDATE` lấy thẳng khóa X, nên các bên chỉ xếp hàng.
- `IGNORE` biến cả lỗi CHECK, FK, NOT NULL thành cảnh báo, che mất lỗi code.

**Bẫy rollback-only:** khi Hibernate ném lỗi CSDL (trùng UNIQUE, …) bên trong `@Transactional`, transaction đã bị đánh dấu rollback-only. Bắt lỗi ngay bên trong rồi chạy tiếp cũng không được: lúc commit vẫn bị rollback. Có hai cách: để lỗi bung ra và đổi thành lỗi nghiệp vụ ở ngoài transaction (trong `@RestControllerAdvice`), hoặc tách phần có thể trùng thành transaction riêng.

**Chống deadlock khi khóa nhiều dòng:** luôn khóa theo thứ tự cố định.
- Trong một bảng: tăng dần theo `id` (`… WHERE id IN (:a, :b) ORDER BY id FOR UPDATE`).
- Giữa các bảng: `couple` trước `users`; `secret` trước `star_wallet`. Đang giữ khóa `users` thì không khóa dòng `couple` đã có.
- Không lấy khóa đọc (`FOR SHARE`) rồi mới nâng lên khóa ghi trên cùng một dòng. Hai transaction cùng làm vậy sẽ deadlock; cần ghi thì lấy `FOR UPDATE` hoặc UPDATE có điều kiện ngay.

**Bẫy snapshot của `REPEATABLE READ` khi dùng khóa bi quan:** snapshot của transaction được chốt ở lệnh `SELECT` thường **đầu tiên**. Nếu transaction đã đọc thường trước khi lấy khóa (kể cả khi Hibernate tự load một entity), các `SELECT` thường sau khi có khóa vẫn đọc dữ liệu cũ, dù transaction kia đã commit. Ngoài ra, khóa một entity **đã nằm trong persistence context** không làm mới các trường của nó. Cách tránh, chọn một:
- Lấy khóa (`FOR UPDATE`) là lệnh đọc **đầu tiên** của transaction; hoặc
- Đặt `@Transactional(isolation = Isolation.READ_COMMITTED)` cho các phương thức service dùng khóa bi quan, để mỗi `SELECT` đọc bản commit mới nhất. Trường nào quyết định kết quả thì đọc lại sau khi có khóa.

`INSERT … SELECT` và `UPDATE`/`DELETE` luôn đọc bản mới nhất; `SELECT` thường qua JPA thì không. Bước nào phải "thấy hết những gì đã commit" (ví dụ chép dữ liệu vào Archive) thì viết bằng `INSERT … SELECT`.

**Thời gian trong câu điều kiện:** tính mốc cắt (`cutoff = now - duration`) trong Java bằng `Clock`, rồi truyền vào query dưới dạng tham số. Không làm phép trừ thời gian trong JPQL.

## Lời giải cho SPEC §7.2

### Ghép đôi
- **Chốt muộn `ENDED` trước:** nếu người gửi hoặc người nhận còn `current_couple_id` trỏ tới cặp `PAUSED` đã quá `pausedAt + pauseDuration`, chạy kịch bản `ENDED` (idempotent) trong **transaction riêng** trước. Sau đó mới vào transaction ghép đôi, để giữ đúng thứ tự khóa `couple` → `users`.
- **Gửi yêu cầu** (A gửi B, đồng thời B gửi A), `@Transactional(isolation = READ_COMMITTED)`:
  1. Tra chủ mã theo `pair_code`.
  2. Khóa bi quan **cả hai** dòng `users` theo `id` tăng dần.
  3. **Đọc lại `pair_code`** của chủ mã từ dòng đã khóa. Không còn khớp mã người gửi nhập (vừa đổi mã) thì thất bại theo BR-PR-5.
  4. Kiểm tra BR-PR-1…4 và BR-PR-12, rồi tạo `PairRequest`.

  Transaction thứ hai phải chờ khóa, sau đó thấy yêu cầu đầu tiên và bị từ chối theo BR-PR-3.
- **Đếm lượt gửi (BR-PR-6):** lần gửi thất bại cũng phải được đếm. Vì vậy bước tiêu quota `PAIR_REQUEST` chạy trong **transaction riêng, trước** transaction gửi; nếu không, rollback sẽ xóa luôn phần đã đếm.
- **Đồng ý yêu cầu**, `READ_COMMITTED`:
  1. Khóa hai `users` theo thứ tự `id`.
  2. Kiểm tra lại yêu cầu còn `PENDING`, chưa quá hạn, và cả hai chưa có cặp (BR-PR-11).
  3. Tạo `Couple` (ví sao không tạo ở đây: tạo ở lượt nhận sao đầu tiên).
  4. Hủy các yêu cầu `PENDING` còn hạn khác của hai người (BR-PR-10).

  Hàng rào CSDL: `update users set current_couple_id = :c where id in (:a, :b) and current_couple_id is null` phải trả về **2**, nếu không thì rollback.
- **Đồng ý / từ chối / hủy / hết hạn cùng lúc:** mọi chuyển trạng thái là UPDATE có điều kiện `where id = :id and status = 'PENDING'`. Bên nào cập nhật được dòng thì thắng; bên còn lại nhận `0` dòng và báo lỗi. Chuyển trạng thái **do người dùng** (kể cả tự hủy hàng loạt) thêm `and created_at > :cutoff`; job hết hạn dùng `and created_at <= :cutoff`. Lời mời đã quá hạn chỉ được thành `EXPIRED`.

### Tặng sao: giới hạn 10 sao/ngày (BR-SG-2)
Bảng đếm dùng chung `daily_quota(user_id, quota_type, quota_date, used)` với `UNIQUE(user_id, quota_type, quota_date)`, `quota_type = 'STAR_GIFT'`:
1. Bảo đảm dòng của hôm nay tồn tại: `insert into daily_quota (user_id, quota_type, quota_date, used) values (:g, 'STAR_GIFT', :d, 0) on duplicate key update used = used`. "Hôm nay" tính theo `Asia/Ho_Chi_Minh`.
2. `update daily_quota set used = used + :n where user_id = :g and quota_type = 'STAR_GIFT' and quota_date = :d and used + :n <= :limit`. `0` dòng nghĩa là vượt giới hạn.
3. Cộng `balance` và `total_received` của người nhận bằng **một câu upsert** (ví có thể chưa có dòng): `insert into star_wallet (couple_id, user_id, balance, total_received) values (:c, :receiver, :n, :n) as new on duplicate key update balance = star_wallet.balance + new.balance, total_received = star_wallet.total_received + new.total_received`. Không đọc-rồi-ghi trong Java.

Cả ba bước nằm chung một transaction `READ_COMMITTED` với việc khóa chia sẻ `couple` (trước) và chèn `star_gift`, `notification` (sau): tặng thất bại thì không bị tính. Thứ tự khóa: `couple` (S) → `daily_quota` của người tặng (X) → `star_wallet` của người nhận (X). A tặng B và B tặng A cùng lúc dùng hai dòng quota và hai dòng ví khác nhau nên không chờ nhau. Cài đặt: `StarGiftService.give`; test `StarGiftConcurrencyTest`.

### Mở Bí mật (BR-SC-6…8, chốt ở lát 8)
Một transaction `READ_COMMITTED`, thứ tự khóa cố định **`couple` (S) → `secret` (X) → `star_wallet` (X)**:
1. `CoupleApi.lockForWrite` (BR-BR-2: đang `PAUSED` thì `COUPLE_PAUSED`).
2. `SELECT … FOR UPDATE` dòng `secret`, rồi kiểm tra **trên dòng đã khóa**, theo thứ tự: không có / `PRIVATE` của người kia (bị rút lại) → 404; Bí mật của chính mình → 403; đã `OPENED` → trả về luôn, không trừ sao (quyết định 06/12/2026); `price` khác giá người đọc đã thấy → `SECRET_PRICE_CHANGED` kèm giá mới.
3. `StarWalletApi.spend`: `SELECT balance … FOR UPDATE` dòng ví (chưa có dòng = 0 sao), thiếu thì `NOT_ENOUGH_STARS` kèm số sao đang có và còn thiếu; đủ thì `update star_wallet set balance = balance - :price where … and balance >= :price` (điều kiện và `CHECK (balance >= 0)` là hàng rào cuối).
4. `secret.open(now)`, chèn thông báo cho người viết.

*Vì sao khóa dòng rồi kiểm tra trong Java thay vì một `UPDATE secret … WHERE status = 'SEALED' AND price = :seen`:* cùng an toàn như nhau (mọi thao tác đổi Bí mật đều khóa X cùng dòng nên xếp hàng), nhưng UPDATE có điều kiện chỉ trả "0 dòng", không biết là giá vừa đổi, bị rút lại hay đã mở; message phải nói đúng trường hợp.

Hai lần bấm mở liên tiếp: lần thứ hai chờ khóa dòng `secret`, rồi thấy `OPENED` và trả về như lần đầu, không trừ sao. Hai Bí mật mở cùng lúc với số dư chỉ đủ một: hai bên khóa hai dòng `secret` khác nhau rồi xếp hàng ở dòng ví; bên sau đọc số dư mới (`READ_COMMITTED`) và nhận `NOT_ENOUGH_STARS`. Tặng sao đúng lúc mở: tặng khóa `couple` → `daily_quota` → `star_wallet`, không đụng `secret`, nên hai bên chỉ xếp hàng ở dòng ví, không chờ vòng.

**Bẫy đã gặp (lát 8):** câu trừ sao chạy trong transaction của module `secret`. Nếu nó là `@Modifying(clearAutomatically = true)` thì persistence context bị xóa, entity `Secret` đã nạp bị tách ra, và `secret.open(now)` sau đó không bao giờ được ghi. Vì vậy `StarWalletRepository.debit` không `clear`, và số dư đọc bằng câu SQL trả về số (không nạp entity `StarWallet`) nên không có entity nào bị cũ. API công bố cho module khác không được xóa persistence context của nơi gọi.

Cài đặt: `SecretService.open`, `StarWalletService.spend`; test `SecretConcurrencyTest`.

### Chia tay: khôi phục đúng lúc hết 3 ngày (BR-BR-3, BR-BR-4)
Với `cutoff = now - pauseDuration`:
- Khôi phục: `update couple set status = 'ACTIVE', paused_at = null, paused_by_id = null where id = :id and status = 'PAUSED' and paused_by_id = :me and paused_at > :cutoff`.
- Kết thúc (job, hoặc chốt muộn khi có thao tác chạm vào cặp đã hết hạn): `update couple set status = 'ENDED', ended_at = :now where id = :id and status = 'PAUSED' and paused_at <= :cutoff`. Chỉ bên cập nhật được dòng mới chạy tiếp, trong cùng transaction:
  - chép Archive bằng `INSERT … SELECT`;
  - xóa dữ liệu của cặp;
  - đặt `users.current_couple_id = null`;
  - tạo thông báo.

  Thứ tự chi tiết ở `docs/DATA-MODEL.md` §6.

Hai điều kiện thời gian loại trừ nhau, nên chỉ một bên thắng. Hai người cùng bấm chia tay: `update couple … where id = :id and status = 'ACTIVE'`, nên chỉ một lần chuyển được, và `paused_by_id` ghi đúng một người.

### Nhật ký: sửa đúng lúc hết 5 phút, và lưu đúng lúc sửa/thu hồi (chốt ở lát 5)
Cửa sổ 5 phút luôn so với `now` đọc **một lần lúc nhận yêu cầu** (`DatabaseTime.now(clock)`), nên yêu cầu nhận lúc 4:59,999 vẫn sửa được dù phải chờ khóa qua mốc 5 phút.

Lưu phải đọc nội dung rồi chép sang `saved_item`, nên một `UPDATE … WHERE created_at > :cutoff` không đủ: sửa có thể chen vào giữa lúc lưu đọc và lúc lưu chèn, làm bản sao lệch bản gốc. Lời giải là **khóa dòng `diary_entry`**:
- Sửa/thu hồi, `@Transactional(isolation = READ_COMMITTED)`: `CoupleApi.lockForWrite` → `SELECT … FOR UPDATE` dòng nhật ký → kiểm tra người viết, cửa sổ 5 phút, **chưa có `saved_item`** → sửa/xóa.
- Lưu: `CoupleApi.lockForSaving` → `SELECT … FOR SHARE` dòng nhật ký → kiểm tra `PUBLISHED`, không phải trang của mình → chèn bản sao.

Lưu tới trước: sửa chờ khóa X, rồi thấy bản lưu và bị từ chối (`DIARY_EDIT_WINDOW_CLOSED`). Sửa tới trước: lưu chờ khóa S, rồi chép nội dung mới, hoặc thấy dòng đã bị thu hồi (404). `READ_COMMITTED` vì `CoupleApi` đọc `users` bằng `SELECT` thường trước khi khóa; ở `REPEATABLE READ` lệnh đó chốt snapshot và bước "chưa có `saved_item`" có thể đọc dữ liệu cũ. Thứ tự khóa: `couple` → `diary_entry` → `saved_item`.

### Tình huống bổ sung (phân tích khi làm lát tương ứng)
- **Lưu đúng lúc người viết xóa Bí mật (chốt ở lát 8):** lưu khóa `couple` (S) → `SELECT … FOR SHARE` dòng `secret` → kiểm tra (của mình → `CANNOT_SAVE_OWN`, `PRIVATE` → 404, `SEALED` → `SECRET_NOT_OPENED`) → chèn bản sao. Xóa khóa `FOR UPDATE` cùng dòng. Lưu tới trước: xóa chờ, rồi xóa xong, bản sao vẫn còn. Xóa tới trước: lưu chờ, rồi không thấy dòng (404), không có bản sao. `UNIQUE(owner_id, source_type, source_id)` chặn lưu trùng. Test: `SecretConcurrencyTest`.
- **Ghi đúng lúc chia tay / `ENDED`:** dòng `couple` là điểm khóa chung. Thao tác ghi đọc dòng `couple` bằng `FOR SHARE`, còn chia tay / khôi phục / `ENDED` đổi dòng đó bằng UPDATE có điều kiện (không lấy `FOR SHARE` trước), nên hai bên tự xếp hàng.

## Viết test đồng thời

Test tích hợp **chỉ** gắn `@IntegrationTest` (`src/test/java/com/project/lovesecret/support/`): MySQL thật qua Testcontainers, `MutableClock`, MockMvc, một context dùng chung. Không thêm `@SpringBootTest`/`@Import` riêng cho từng lớp, vì như vậy sẽ bật thêm context và container.

```java
@IntegrationTest
class OpenSecretConcurrencyTest {

    @Autowired SecretService secretService;
    @Autowired StarWalletRepository walletRepository;

    @RepeatedTest(5)
    void BR_SC_7_doubleOpenDeductsStarsOnce() throws Exception {
        // given: dựng dữ liệu bằng service/repository (đã commit, không bọc test trong transaction)
        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();                       // cho mọi luồng xuất phát cùng lúc
                try { secretService.open(readerId, secretId, price); return true; }
                catch (BusinessException e) { return false; }
            }));
        }
        start.countDown();
        long successes = 0;
        for (Future<Boolean> f : results) if (f.get(10, TimeUnit.SECONDS)) successes++;
        pool.shutdown();

        // Lần thứ hai thấy OPENED và trả về như lần đầu (không lỗi); bất biến là chỉ trừ sao một lần.
        assertThat(successes).isEqualTo(2);
        assertThat(walletRepository.findBalance(coupleId, readerId)).isEqualTo(initialBalance - price);
    }
}
```

Quy tắc cho test đồng thời:
- **Không** đặt `@Transactional` trên lớp/phương thức test: mỗi luồng phải dùng transaction riêng, và dữ liệu chuẩn bị phải được commit trước.
- Dùng `CountDownLatch` để các luồng bắt đầu cùng lúc; dùng `Future.get` có timeout để test không treo.
- Kiểm tra **bất biến** sau cùng (đúng một bên thành công, số dư không âm, không có hai cặp), không kiểm tra luồng nào thắng.
- Luồng thua có thể gặp lỗi không phải `BusinessException` (deadlock, lỗi CSDL). Nếu cơ chế đúng thì điều đó không được xảy ra, nên đừng nuốt mọi exception. Để lỗi lạ làm test đỏ.
- Mỗi test tự tạo người dùng/cặp riêng (email ngẫu nhiên), vì không có rollback tự động và mọi lớp dùng chung một CSDL.
- Tình huống "đúng lúc hết hạn" (5 phút, 72h): đặt `MutableClock` đúng ngay mốc cắt rồi chạy hai luồng. Không dùng `Thread.sleep`.
- Chạy mỗi test đồng thời vài lần khi viết lần đầu (`@RepeatedTest(5)`), để chắc nó không xanh nhờ may mắn.
