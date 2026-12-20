# ToyStore

Ứng dụng Spring Boot 3 / Java 21 dùng MongoDB làm dữ liệu chính, cùng Redis,
Neo4j và Cassandra. Docker Compose khởi tạo các dịch vụ và chạy seed khi ứng
dụng khởi động.

## Chạy trên Windows

1. Cài Docker Desktop và bật Linux containers.
2. Tùy chọn: sao chép `.env.example` thành `.env` rồi chỉnh các cổng hoặc mật
   khẩu cho môi trường máy cá nhân.
   Nếu cổng MongoDB `27017` đã được dùng, đặt `MONGODB_PORT=27018` trong `.env`.
3. Tại thư mục dự án, chạy:

   ```powershell
   docker compose up --build -d
   docker compose logs -f app
   ```

   Cassandra lần đầu khởi động có thể mất vài phút. Compose đợi các healthcheck
   và bước khởi tạo MongoDB Replica Set/Cassandra keyspace trước khi chạy app.
4. Mở `http://localhost:8080`.

Dừng các container nhưng giữ dữ liệu:

```powershell
docker compose down
```

Chỉ dùng `docker compose down -v` khi chủ động muốn xóa toàn bộ dữ liệu bền vững
của bốn cơ sở dữ liệu.

## Dữ liệu mẫu

Khi app khởi động, seeder bổ sung các bản ghi mẫu MongoDB còn thiếu theo mã
nghiệp vụ, băm BCrypt các mật khẩu mẫu chưa được băm, và chỉ thêm dữ liệu còn
thiếu vào Redis, Neo4j và Cassandra. Chạy app lại không nạp trùng hoặc ghi đè
các bản ghi, node, quan hệ hay sự kiện đã tồn tại.

Tài khoản demo (mật khẩu `123`):

| Vai trò | Tên đăng nhập |
|---|---|
| ADMIN | `admin` |
| STAFF | `nhanvien` |
| CUSTOMER | `tranminhtuan` |

`database/mongodb_init.js` chứa các lệnh `drop()` để reset thủ công; không chạy
script này khi muốn giữ dữ liệu hiện có.

## Giao diện cửa hàng

Trang chủ, danh sách sản phẩm và chi tiết sản phẩm đọc trực tiếp dữ liệu từ
MongoDB. Danh sách hỗ trợ tìm kiếm một phần không dấu, danh mục cha/con, thương
hiệu, độ tuổi, khoảng giá, tồn kho, sắp xếp và phân trang. Tìm kiếm gợi ý dùng
API nội bộ; ảnh mẫu thiếu được phục vụ bằng ảnh SVG dự phòng của ToyStore.

## Tài khoản

Khách hàng có thể đăng ký, đăng nhập bằng tên đăng nhập hoặc email, cập nhật hồ
sơ, quản lý danh sách yêu thích và đổi mật khẩu. Mật khẩu được lưu bằng BCrypt;
đăng nhập sai nhiều lần sẽ bị giới hạn tạm thời qua Redis. Khôi phục mật khẩu
dùng OTP 6 chữ số có hiệu lực 5 phút; chế độ demo ghi OTP vào log ứng dụng
(`toystore.security.demo-otp=true`), không gửi email.

## Kiến trúc và các chức năng

Luồng xử lý chính là Controller → Service → Repository. MongoDB là nguồn dữ
liệu chính; Redis, Neo4j và Cassandra là các kho phụ trợ theo mục đích. Ứng dụng
chỉ cập nhật các kho phụ sau khi MongoDB commit; lỗi đồng bộ được ghi log và có
thể thử lại từ trang quản trị NoSQL.

| Chức năng | CSDL | Cấu trúc dữ liệu | Lý do chọn |
|---|---|---|---|
| Tài khoản, danh mục, thương hiệu, đồ chơi, giỏ hàng, voucher, đơn hàng, đánh giá, nhập kho và ví | MongoDB | 11 collection; mã nghiệp vụ; tài liệu nhúng cho địa chỉ, sản phẩm trong đơn, thông số và đánh giá | Dữ liệu giao dịch và tài liệu có cấu trúc linh hoạt; hỗ trợ transaction trên replica set |
| Phiên, giới hạn đăng nhập, OTP, idempotency, cache, bảng xếp hạng, sản phẩm vừa xem và flash sale | Redis | Hash/string/list/sorted set, TTL, Lua và SET NX | Truy cập nhanh, dữ liệu tạm có thời hạn và cập nhật nguyên tử |
| Quan hệ khách hàng, đồ chơi, danh mục và thương hiệu; gợi ý mua cùng | Neo4j | Node `Customer`, `Toy`, `Category`, `Brand` và quan hệ mua/xem/yêu thích/đánh giá | Truy vấn các đường đi và quan hệ nhiều bước thuận tiện |
| Timeline đơn, hoạt động người dùng, lượt xem và tìm kiếm | Cassandra | Bảng phân vùng theo mã đơn, tài khoản-tháng, đồ chơi-ngày và ngày | Ghi log theo thời gian, truy vấn theo partition key đã biết |

### Tài khoản và cửa hàng

- Khách có thể đăng ký, đăng nhập bằng username/email, sửa hồ sơ, đổi mật khẩu,
  quản lý wishlist, giỏ hàng, đơn hàng và ví.
- Giỏ hàng và thanh toán được xác thực/phân quyền ở server. Giá, tồn kho, phí
  vận chuyển, voucher và tổng tiền được tính lại trên server.
- Phương thức nạp trực tiếp là demo; VNPay chỉ hiện khi đã bật và có đủ cấu
  hình sandbox. Callback phải có chữ ký hợp lệ mới cập nhật giao dịch.
- Dùng tài khoản ADMIN/STAFF để truy cập `/admin`; trang `/admin/nosql` chỉ dành
  cho ADMIN. Màn quản trị gồm đơn hàng, sản phẩm, nhập kho, đánh giá, tài khoản,
  danh mục, thương hiệu, voucher, flash sale và báo cáo.
- Ảnh tải lên được lưu ngoài ứng dụng trong `uploads/images` và giữ qua lần
  khởi động container nhờ volume Compose.

### Chạy kiểm tra

Build và chạy các bài test:

```powershell
mvn clean test
```

Kiểm tra ứng dụng và bốn kết nối sau khi Compose khởi động:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
docker compose ps
```

## VNPay Sandbox (tùy chọn)

Đăng ký thông tin sandbox tại VNPay, rồi đặt `VNPAY_ENABLED=true`,
`VNPAY_TMN_CODE` và `VNPAY_HASH_SECRET` trong file `.env` cục bộ. Không commit
file `.env` hoặc chia sẻ khóa sandbox. Return URL và IPN URL phải trỏ đến ứng
dụng; khi thử IPN từ Internet, dùng một tunnel HTTPS (ví dụ ngrok hoặc
Cloudflare Tunnel), sau đó cập nhật cả `VNPAY_RETURN_URL` và `VNPAY_IPN_URL`.
Không dùng `localhost` làm IPN URL công khai. Nếu chưa cấu hình, COD và ví vẫn
dùng được.

## Kịch bản demo 10 phút

1. Đăng nhập bằng `tranminhtuan` và mật khẩu `123`; xem trang chủ, lọc/tìm đồ
   chơi và mở trang chi tiết.
2. Thêm sản phẩm vào wishlist/giỏ hàng, chọn voucher nếu phù hợp và xem phí
   giao hàng được tính theo tiền hàng.
3. Đặt một đơn COD hoặc thanh toán bằng ví; mở lịch sử đơn và xem trạng thái.
   Có thể nạp ví trực tiếp để minh họa chế độ demo.
4. Đăng nhập `nhanvien` để xem hàng đợi đơn, sản phẩm, nhập kho và đánh giá.
5. Đăng nhập `admin` để xem dashboard, quản lý dữ liệu và trang `/admin/nosql`;
   chỉ ra trạng thái MongoDB, Redis, Neo4j, Cassandra, ví dụ truy vấn và đồng bộ.
6. Nếu đã cấu hình VNPay Sandbox, tạo giao dịch thử; nếu chưa, giải thích rằng
   VNPay được ẩn có chủ đích và các phương thức khác vẫn hoạt động.

Thông tin đăng nhập mẫu chỉ dành cho máy demo cá nhân. Hãy đổi mật khẩu và thay
các giá trị mặc định trước khi triển khai ra môi trường dùng chung.
