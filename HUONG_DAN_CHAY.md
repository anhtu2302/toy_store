# Hướng dẫn chạy ToyStore

Tài liệu này dành cho người nhận mã nguồn ToyStore và muốn chạy website trên
máy cá nhân. Cách đơn giản nhất là dùng Docker Compose; không cần cài Java hoặc
Maven trên máy.

## 1. Chuẩn bị

- Cài và mở **Docker Desktop** (Windows/macOS/Linux), bảo đảm Docker Engine đang
  chạy.
- Giải nén toàn bộ project vào một thư mục.
- Mở PowerShell hoặc Terminal tại thư mục chứa `docker-compose.yml`.

> Docker Compose sẽ tự dựng ứng dụng Spring Boot và khởi động MongoDB, Redis,
> Neo4j, Cassandra. Lần chạy đầu cần tải image và build ứng dụng, có thể mất
> vài phút; Cassandra thường khởi động lâu hơn các dịch vụ khác.

## 2. Khởi động website

Chạy tại thư mục project:

```powershell
docker compose up --build -d
```

Theo dõi log ứng dụng:

```powershell
docker compose logs -f app
```

Khi thấy ứng dụng khởi động thành công, mở:

**http://localhost:8080**

Để thoát chế độ theo dõi log, nhấn `Ctrl+C`. Thao tác này chỉ dừng xem log,
không dừng website.

## 3. Tài khoản dùng thử

Dữ liệu mẫu được bổ sung tự động khi ứng dụng khởi động. Mật khẩu mặc định của
các tài khoản dưới đây là `123`:

| Vai trò | Tên đăng nhập |
|---|---|
| Quản trị viên | `admin` |
| Nhân viên | `nhanvien` |
| Khách hàng | `tranminhtuan` |

Tài khoản và mật khẩu mẫu chỉ dành cho demo trên máy cá nhân. Không dùng các
thông tin này khi triển khai công khai.

## 4. Kiểm tra trạng thái và xem log

Xem trạng thái các container:

```powershell
docker compose ps
```

Kiểm tra ứng dụng:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Xem log tất cả dịch vụ hoặc riêng một dịch vụ:

```powershell
docker compose logs -f
docker compose logs -f app
docker compose logs -f cassandra
```

## 5. Dừng, chạy lại và xóa dữ liệu

Dừng và xóa các container, nhưng **giữ lại dữ liệu**:

```powershell
docker compose down
```

Chạy lại sau đó:

```powershell
docker compose up -d
```

Chỉ khi muốn xóa toàn bộ dữ liệu database và bắt đầu lại từ đầu mới chạy:

```powershell
docker compose down -v
docker compose up --build -d
```

Lệnh `down -v` xóa dữ liệu MongoDB, Redis, Neo4j và Cassandra; không thể khôi
phục dữ liệu đã xóa.

## 6. Cấu hình tùy chọn

Thông thường có thể chạy ngay bằng cấu hình mặc định. Nếu cần đổi cổng hoặc
mật khẩu, sao chép `.env.example` thành `.env` tại thư mục project rồi chỉnh
các giá trị trong `.env` trước khi chạy Compose. Ví dụ trong PowerShell:

```powershell
Copy-Item .env.example .env
```

Một số biến có thể chỉnh:

| Biến | Mặc định | Dùng để |
|---|---:|---|
| `APP_PORT` | `8080` | Cổng truy cập website trên máy |
| `MONGODB_PORT` | `27017` | Cổng MongoDB |
| `REDIS_PORT` | `6379` | Cổng Redis |
| `NEO4J_HTTP_PORT` | `7474` | Cổng giao diện Neo4j |
| `NEO4J_BOLT_PORT` | `7687` | Cổng kết nối Neo4j |
| `CASSANDRA_PORT` | `9042` | Cổng Cassandra |
| `NEO4J_PASSWORD` | `toystore123` | Mật khẩu Neo4j |
| `VNPAY_ENABLED` | `false` | Bật/tắt tích hợp VNPay sandbox |

Nếu đổi `APP_PORT`, địa chỉ website sẽ là `http://localhost:<APP_PORT>`. Nếu
một cổng bị ứng dụng khác sử dụng, đổi cổng tương ứng trong `.env` rồi chạy lại
Compose.

VNPay là tùy chọn; các phương thức demo khác vẫn sử dụng được khi chưa cấu hình.
Không điền hoặc chia sẻ khóa bí mật thật trong project gửi cho người khác. Không
gửi file `.env` có chứa thông tin riêng tư; chỉ gửi `.env.example`.

## 7. Xử lý sự cố thường gặp

- **Docker chưa chạy:** mở Docker Desktop, đợi Docker Engine sẵn sàng rồi chạy
  lại lệnh khởi động.
- **Cổng đã được sử dụng:** xem log lỗi hoặc trạng thái container, sau đó đổi
  cổng tương ứng trong `.env`. Nếu đổi cổng ứng dụng, truy cập bằng cổng mới.
- **Website chưa mở được ngay:** đợi các dịch vụ database khởi động, xem
  `docker compose ps` và `docker compose logs -f app`. Cassandra có thể cần vài
  phút ở lần đầu.
- **Ứng dụng báo không kết nối được database:** kiểm tra các container có trạng
  thái `running`/`healthy`; nếu cần, xem log dịch vụ gặp lỗi bằng
  `docker compose logs -f <tên-dịch-vụ>`.
- **Muốn chạy lại sau khi sửa mã nguồn:** dùng
  `docker compose up --build -d` để build lại image ứng dụng.

## 8. Chia sẻ project an toàn

- Gửi mã nguồn, `Dockerfile`, `docker-compose.yml`, `pom.xml`,
  `.env.example` và thư mục `database` nếu cần.
- Không gửi `.env` chứa mật khẩu/khóa riêng tư hoặc dữ liệu database cá nhân.
- Không chạy `database/mongodb_init.js` trên dữ liệu cần giữ lại: script này có
  thể xóa dữ liệu.
- Khi cho người khác truy cập từ máy khác trong cùng mạng, họ cần dùng địa chỉ
  IP của máy đang chạy Docker thay cho `localhost`; cần cho phép cổng ứng dụng
  qua firewall. Chỉ làm điều này trong mạng tin cậy, không mở các cổng database
  ra Internet.
