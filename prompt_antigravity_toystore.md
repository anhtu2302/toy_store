# VAI TRÒ
Bạn là lập trình viên full-stack Java cấp cao. Hãy xây dựng website bán đồ chơi trực tuyến **ToyStore** cho đồ án môn CSDL NoSQL, tích hợp 4 CSDL: **MongoDB, Redis, Neo4j, Cassandra**. Người dùng là sinh viên: code phải rõ ràng, dễ giải thích khi bảo vệ, chạy được trên máy cá nhân.

# 0. CÁCH LÀM VIỆC (bắt buộc)
- Trước khi code, đọc toàn bộ file `database/mongodb_init.js` trong workspace. Đây là **nguồn chuẩn** cho tên database (`ToyStoreDB`), collection, field và dữ liệu mẫu. Không tự đổi tên (dùng `toys`, `vouchers`, `inventory_logs`; không dùng `products`, `promotions`, `imports`, `suppliers`). Nếu không thấy file, dừng lại và hỏi tôi.
- Lập kế hoạch (cấu trúc thư mục, danh sách trang, API, schema 4 CSDL) và chờ tôi duyệt.
- Làm theo từng giai đoạn ở mục 9. Sau mỗi giai đoạn: build, chạy, tự kiểm thử trên trình duyệt, báo kết quả, rồi chờ tôi xác nhận.
- Không để nút chết, trang giả, TODO hay dữ liệu hard-code trong giao diện. Chức năng nào chưa làm được phải nói rõ.
- Giao diện, thông báo lỗi và README viết bằng tiếng Việt. Comment tiếng Việt ở các đoạn xử lý NoSQL.

# 1. CÔNG NGHỆ
- Java 21, Spring Boot 3.x, Maven, một project duy nhất.
- Spring MVC + Thymeleaf (layout, fragment) + Bootstrap 5 + JavaScript thuần (fetch API cho giỏ hàng, tìm kiếm gợi ý, wishlist). Không dùng React hay Node.js.
- Spring Data MongoDB, Spring Data Redis, Spring Data Neo4j (hoặc Neo4j Java Driver cho Cypher phức tạp), Spring Data Cassandra.
- Spring Security + Spring Session Redis, mật khẩu BCrypt, CSRF bật, phân quyền `ADMIN` / `STAFF` / `CUSTOMER` ở phía server.
- Docker Compose: MongoDB 7 (replica set 1 node để dùng transaction), Redis 7, Neo4j 5, Cassandra 4/5. Có healthcheck, volume và bước khởi tạo tự động. Cassandra khởi động chậm nên ứng dụng phải chờ healthcheck.
- Script MongoDB có lệnh `drop()`: chỉ nạp khi database còn trống, không chạy lại mỗi lần khởi động. Có lệnh reset dữ liệu riêng.
- Cấu hình qua biến môi trường, có `.env.example`, không ghi khóa bí mật vào code.
- Kiến trúc: controller → service → repository; DTO + Bean Validation; xử lý lỗi tập trung; trang 403/404/500.

# 2. MONGODB: dữ liệu chính (source of truth)
11 collection: `users` (embed `address`, `wishlist[]`), `wallets`, `wallet_transactions`, `categories` (cha–con qua `parent_code`, `child_categories[]`), `brands`, `toys` (embed `category`, `brand`, `specs`, `tags`, `images`, `rating_summary`), `carts`, `vouchers`, `orders` (snapshot `customer`, `items`), `reviews`, `inventory_logs`.

Liên kết bằng mã nghiệp vụ (`user_code`, `toy_code`, `order_code`...), không đổi sang tham chiếu ObjectId.

Được phép **bổ sung** (không đổi field cũ):
- Index unique: `users.email`, `toys.slug`, `wallets.wallet_code`, `wallet_transactions.txn_code`, `reviews.review_code`, `reviews {user_code, toy_code}`, `inventory_logs.log_code`.
- Field: `reviews.status` (VISIBLE/HIDDEN, thiếu thì coi là VISIBLE); `orders.cancel_reason`.
- Sinh mã mới (KH005, HD007, WTXN_007, REV006, PN003...) bằng bộ đếm nguyên tử, không dùng `count()+1`.

## 2.1. Sửa dữ liệu mẫu
- Đơn `HD005` ghi `WALLET` nhưng không có giao dịch ví và số dư KH002 không bị trừ. Đổi `payment_method` thành `COD`.
- `rating_summary` phải khớp `reviews`: TOY004, TOY006, TOY007, TOY008 chưa có đánh giá nên đặt `average: 0, review_count: 0`.
- Comment đầu script ghi chỉ có WALLET/COD: sửa thành 3 phương thức `WALLET` / `VNPAY` / `COD`.
- Mật khẩu mẫu `123` đang lưu thô: khi khởi động lần đầu, băm BCrypt các mật khẩu chưa băm (vẫn lưu ở field `password`). Tài khoản demo vẫn đăng nhập bằng `123`.
- Ảnh trong `/images/toys/` chưa tồn tại: tạo ảnh placeholder SVG tự vẽ đúng đường dẫn mà trang có thể hiển thị được, hoặc ảnh dự phòng khi lỗi; cho phép admin tải ảnh thật lên.

## 2.2. Thể hiện kỹ thuật MongoDB
CRUD, text search, lọc nhiều điều kiện, phân trang, aggregation (`$match`, `$group`, `$unwind`, `$lookup`, `$facet`), transaction, cập nhật có điều kiện, `$jsonSchema` validation cho `toys`, `orders`, `wallets`.
Tìm kiếm tiếng Việt phải ra kết quả khi gõ không dấu và gõ một phần từ (có thể thêm field `search_text` đã bỏ dấu).

# 3. REDIS: tốc độ và dữ liệu tạm
| Chức năng | Cấu trúc / key gợi ý |
|---|---|
| Phiên đăng nhập | Spring Session, có TTL |
| Cache trang chủ, chi tiết sản phẩm, cây danh mục | cache-aside `cache:toy:{toy_code}`, TTL; xóa cache khi dữ liệu đổi |
| Cache giỏ hàng | Hash `cache:cart:{user_code}`; MongoDB `carts` vẫn là bản bền vững |
| Giới hạn đăng nhập sai | `ratelimit:login:{username}:{ip}`, INCR + EXPIRE, khóa tạm sau 5 lần |
| OTP quên mật khẩu | `otp:{email}`, TTL 5 phút, giới hạn số lần thử; chế độ demo in OTP ra log server |
| Top bán chạy | Sorted Set `rank:bestseller`, khởi tạo từ `sold_count`, cộng khi đơn COMPLETED |
| Sản phẩm vừa xem | List `recent:{user_code}`, không trùng, tối đa 10 |
| Gợi ý từ khóa, từ khóa phổ biến | Sorted Set |
| Flash sale đếm ngược | giá và suất lưu key có TTL; trừ suất nguyên tử bằng Lua; admin cấu hình được |
| Chống bấm đặt hàng / nạp tiền 2 lần | `SET NX EX` làm idempotency key |

Redis lỗi thì phần cache phải tự đọc lại từ MongoDB.

# 4. NEO4J: gợi ý sản phẩm
Node: `Customer{user_code}`, `Toy{toy_code}`, `Category{category_code}`, `Brand{brand_code}`.
Quan hệ: `(Customer)-[:BOUGHT {qty, last_at}]->(Toy)` (chỉ đơn COMPLETED), `[:VIEWED {count, last_at}]`, `[:WISHLISTED]`, `[:RATED {rating}]`, `(Toy)-[:IN_CATEGORY]->(Category)`, `(Toy)-[:MADE_BY]->(Brand)`, `(Category)-[:CHILD_OF]->(Category)`.

Hiển thị trên web:
1. "Khách mua món này cũng mua" (trang chi tiết).
2. "Gợi ý cho bạn" (trang chủ, loại món đã mua).
3. "Sản phẩm tương tự" theo danh mục, thương hiệu, độ tuổi.
4. Gợi ý theo khách có wishlist hoặc lịch sử mua giống mình.

Mỗi gợi ý kèm lý do ngắn. Khi chưa đủ dữ liệu, dùng sản phẩm bán chạy. Tạo constraint unique, dùng `MERGE` để đồng bộ lặp lại không tạo trùng.

# 5. CASSANDRA: nhật ký ghi nhiều, theo thời gian
Keyspace `toystore_log`. Thiết kế bảng theo truy vấn, không dùng `ALLOW FILTERING`, đặt clustering theo thời gian giảm dần.
| Bảng | Khóa gợi ý | Màn hình sử dụng |
|---|---|---|
| `order_status_history` | ((order_code), changed_at, event_id) | Timeline đơn hàng |
| `user_activity_by_month` | ((user_code, month), event_time, event_id) | Admin xem hoạt động tài khoản |
| `product_views_by_day` | ((toy_code, day), viewed_at, event_id) | Chi tiết lượt xem sản phẩm |
| `view_counts_by_day` (counter) | ((day), toy_code) | Dashboard lượt xem; sắp xếp top ở Java |
| `search_logs_by_day` | ((day), searched_at, event_id) | Báo cáo từ khóa |

Có TTL cho log xem và tìm kiếm. Tạo timeline mẫu cho HD001–HD006.

## 5.1. Đồng bộ giữa các CSDL
MongoDB commit thành công rồi mới phát sự kiện cập nhật Redis, Neo4j, Cassandra (không có transaction chung giữa 4 CSDL). Lỗi ở CSDL phụ không được làm hỏng đơn hàng: ghi log, cho thử lại. Có nút/lệnh "Đồng bộ lại" dựng lại Neo4j và Redis từ MongoDB, chạy nhiều lần không bị cộng trùng.

# 6. GIAO DIỆN
Tham khảo **cách tổ chức** của các web đồ chơi như Mykingdom. **Không** sao chép logo, tên thương hiệu, hình ảnh, banner hay nội dung của họ; thiết kế nhận diện riêng cho ToyStore.
- Phong cách vui tươi, sáng, dễ dùng cho phụ huynh: màu chủ đạo đỏ cam, màu nhấn vàng và xanh dương, nền trắng, thẻ bo góc. Dùng CSS variables, font hỗ trợ tiếng Việt.
- Responsive cho điện thoại, tablet, máy tính; có trạng thái đang tải, trống, lỗi, toast thông báo.
- Header: thanh ưu đãi, logo, ô tìm kiếm có gợi ý, tài khoản, số dư ví, yêu thích, giỏ hàng có số lượng.
- Menu: Danh mục (mega menu cha–con), Độ tuổi, Thương hiệu, Hàng mới, Bán chạy, Khuyến mãi.
- Footer: giới thiệu, chính sách đổi trả/giao hàng/bảo mật, liên hệ (thông tin giả lập).
- Thẻ sản phẩm: ảnh, nhãn % giảm, thương hiệu, tên, giá bán, giá gốc gạch ngang, sao, nút yêu thích, thêm giỏ, trạng thái hết hàng.
- Định dạng tiền `1.250.000đ`, ngày giờ theo `Asia/Ho_Chi_Minh`.

# 7. CHỨC NĂNG

## 7.1. Khách vãng lai
- Trang chủ: banner slider, ô danh mục, chọn theo độ tuổi, flash sale đếm ngược, hàng mới, bán chạy, thương hiệu, gợi ý.
- Danh sách sản phẩm: lọc theo danh mục (chọn cha thì gồm cả con), thương hiệu, độ tuổi (từ `specs.age_range` và `min_age`), khoảng giá, còn hàng; sắp xếp mới nhất, bán chạy, giá, đánh giá; phân trang; bộ lọc giữ trên URL.
- Chi tiết (`/san-pham/{slug}`): thư viện ảnh, giá, tồn kho, bảng thông số, tags, đánh giá, các khối gợi ý, vừa xem.
- Giỏ hàng yêu cầu đăng nhập; đăng nhập xong quay lại đúng trang.

## 7.2. Tài khoản
- Đăng ký: họ tên, username, email, SĐT, mật khẩu, nhập lại mật khẩu, giới tính, năm sinh; kiểm tra trùng. Tạo user `CUSTOMER`, status `ACTIVE` và ví số dư 0 trong cùng transaction.
- Đăng nhập bằng username hoặc email, ghi nhớ đăng nhập, đăng xuất, quên mật khẩu bằng OTP, đổi mật khẩu. Tài khoản bị khóa (`LOCKED`) không đăng nhập được và bị hủy phiên.
- Hồ sơ: sửa thông tin, địa chỉ (một object `address` đúng schema), wishlist.

## 7.3. Giỏ hàng, thanh toán, đơn hàng
- Thêm, sửa số lượng, xóa; không vượt tồn kho; cập nhật không tải lại trang.
- Server tự tính lại giá, tồn kho, giảm giá, tổng tiền; không tin số liệu từ trình duyệt.
- Voucher: kiểm tra `is_active`, `end_date`, `min_order_value`, `usage_limit`; tăng `used_count` có điều kiện trong transaction.
- Phí giao hàng cho đơn mới: miễn phí khi tiền hàng từ 500.000đ, ngược lại 30.000đ (để trong cấu hình; giữ nguyên đơn mẫu cũ).
- Đặt hàng trong transaction: trừ kho có điều kiện `stock_quantity >= qty`, tạo đơn, cập nhật voucher, xóa giỏ.
  - `WALLET`: trừ ví có điều kiện `balance >= total_amount` và ghi `PAYMENT` trong cùng transaction; `PAID`.
  - `COD`: `UNPAID`, thành `PAID` khi `COMPLETED`.
  - `VNPAY`: đơn `PENDING` + `UNPAID`, giữ hàng; thành công thì `PAID`. Thất bại hoặc quá 15 phút thì `CANCELLED`, hoàn kho và lượt voucher đúng một lần.
- Trạng thái: `PENDING → CONFIRMED → SHIPPING → COMPLETED`, nhánh `CANCELLED`. Chặn chuyển trạng thái sai.
- Khách chỉ hủy được khi `PENDING` hoặc `CONFIRMED`, có lý do. Hủy: hoàn kho, hoàn lượt voucher; nếu `PAID` thì hoàn vào ví, ghi `REFUND`, đặt `REFUNDED`. Hủy hai lần không hoàn tiền hai lần.
- `sold_count` chỉ tăng khi đơn `COMPLETED`.
- Có lịch sử đơn, chi tiết đơn, timeline, mua lại. Khách chỉ xem được đơn của mình.
- Đánh giá: chỉ khi có đơn `COMPLETED` chứa sản phẩm, mỗi khách một lần mỗi sản phẩm; cập nhật `rating_summary`.

## 7.4. Ví tiền
- Xem số dư, lịch sử có lọc.
- Nạp trực tiếp (chế độ demo: nhập số tiền, bấm Nạp, cộng ngay), `method: DIRECT`; chỉ nhận số dương trong giới hạn cấu hình.
- Nạp qua **VNPay Sandbox**, `method: VNPAY_SANDBOX`, lưu `vnp_txn_no`.
- Mỗi giao dịch ghi `type` (`TOP_UP` / `PAYMENT` / `REFUND`), `balance_before`, `balance_after`; cập nhật số dư và lịch sử trong cùng transaction. Giao dịch mẫu thiếu `method` không được làm lỗi trang.

## 7.5. VNPay Sandbox
Làm theo tài liệu sandbox chính thức. `TMN_CODE`, `HASH_SECRET`, URL lấy từ biến môi trường. Kiểm tra chữ ký HMAC SHA512, số tiền, mã giao dịch; xử lý cả Return URL và IPN, không cộng tiền hai lần. IPN cần URL công khai nên ghi cách dùng tunnel trong README; cho profile demo cập nhật qua Return URL đã xác thực chữ ký. Nếu chưa có khóa, ẩn VNPay hoặc báo chưa cấu hình, phần còn lại vẫn chạy.

## 7.6. Nhân viên (`/admin`, STAFF và ADMIN)
- Xử lý đơn: lọc, xem chi tiết, đổi trạng thái, hủy có lý do.
- Quản lý sản phẩm: thêm, sửa, ẩn (không xóa cứng), tải ảnh.
- Nhập kho: phiếu gồm `supplier_name`, nhiều dòng sản phẩm, số lượng, giá nhập; transaction lưu `inventory_logs` và tăng tồn. Cảnh báo tồn kho thấp.
- Ẩn/hiện đánh giá, tính lại `rating_summary`.

## 7.7. Chỉ ADMIN
- Quản lý tài khoản: tạo nhân viên, đổi vai trò, khóa/mở; không tự khóa hoặc hạ quyền mình.
- Quản lý danh mục (giữ `parent_code` và `child_categories` đồng bộ, không tạo vòng lặp), thương hiệu, voucher, flash sale.
- Khi đổi tên danh mục hoặc thương hiệu, cập nhật bản sao embed trong `toys`.
- Dashboard (Chart.js): doanh thu theo ngày/tháng (đơn COMPLETED, theo `order_date`), đơn theo trạng thái, top bán chạy, doanh thu theo danh mục, tồn kho thấp, chi phí nhập, lượt xem, từ khóa. Doanh thu theo danh mục/sản phẩm tính từ tiền hàng, ghi rõ chưa gồm phí ship và giảm giá. Dữ liệu mẫu năm 2025 nên bộ lọc thời gian phải chọn được năm đó. Xuất Excel hoặc CSV.

# 8. TRANG PHỤC VỤ BẢO VỆ ĐỒ ÁN
Trang `/admin/nosql` (chỉ ADMIN): trạng thái kết nối 4 CSDL; vai trò từng CSDL; ví dụ truy vấn thật (aggregation, Redis key và TTL, Cypher, CQL) kèm kết quả; nút đồng bộ lại. Chỉ chạy truy vấn định sẵn, không cho nhập lệnh tùy ý, không hiển thị session, OTP, mật khẩu.

# 9. CÁC GIAI ĐOẠN
1. Docker Compose, khung project, kết nối và seed 4 CSDL.
2. Layout, trang chủ, danh sách, tìm kiếm, chi tiết.
3. Đăng ký, đăng nhập, phân quyền, hồ sơ, Redis.
4. Giỏ hàng, wishlist, voucher, đặt hàng WALLET/COD, ví, đơn hàng.
5. Trang nhân viên và admin, dashboard.
6. Neo4j gợi ý, Cassandra log và timeline, flash sale, trang NoSQL.
7. VNPay Sandbox.
8. Kiểm thử tổng thể và tài liệu.

# 10. TIÊU CHÍ HOÀN THÀNH
- `docker compose up` cùng lệnh chạy ứng dụng ghi trong README hoạt động trên máy sạch (Windows).
- Đăng nhập được `admin`, `nhanvien`, `tranminhtuan` (mật khẩu `123`).
- Có test cho: hai người mua món cuối cùng cùng lúc; trừ ví đồng thời không âm số dư; hủy đơn hai lần; callback VNPay gửi lặp hoặc sai chữ ký; voucher hết lượt; khách truy cập `/admin` hoặc đơn của người khác.
- README gồm: cài đặt, tài khoản demo, sơ đồ kiến trúc, bảng "chức năng → CSDL → cấu trúc dữ liệu → lý do chọn", kịch bản demo 10 phút.

Bắt đầu bằng việc đọc `database/mongodb_init.js` và trình bày kế hoạch. Chưa viết code khi tôi chưa duyệt.
