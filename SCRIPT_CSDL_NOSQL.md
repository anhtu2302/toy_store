# Script cho từng hệ CSDL NoSQL

Tài liệu này là phần bàn giao riêng cho tiêu chí 2. Dự án sử dụng bốn hệ CSDL
NoSQL: MongoDB, Redis, Neo4j và Cassandra. Mỗi hệ có script tương ứng trong
thư mục `database`.

| Hệ CSDL | Tệp script | Nội dung |
|---|---|---|
| MongoDB | `database/mongodb_init.js` | Tạo dữ liệu mẫu cho các collection |
| Redis | `database/redis_init.sh` | Tạo ví dụ string, hash, list và sorted set |
| Neo4j | `database/neo4j_init.cypher` | Tạo unique constraint cho các node |
| Cassandra | `database/cassandra_init.cql` | Tạo keyspace và 5 bảng log |

Compose và ứng dụng tự khởi tạo cấu trúc cần thiết khi chạy bình thường. Các
lệnh bên dưới dùng để chạy script thủ công sau khi đã khởi động Docker Compose:

```powershell
docker compose up -d
```

## Redis

```powershell
docker compose cp .\database\redis_init.sh redis:/tmp/redis_init.sh
docker compose exec redis sh /tmp/redis_init.sh
```

Script dùng namespace `nosql:demo:*` riêng để không ghi đè dữ liệu ứng dụng.
Redis không yêu cầu khai báo schema trước; script minh họa các kiểu dữ liệu
thường dùng.

## Neo4j

```powershell
docker compose cp .\database\neo4j_init.cypher neo4j:/tmp/neo4j_init.cypher
docker compose exec neo4j cypher-shell -u neo4j -p toystore123 --file /tmp/neo4j_init.cypher
```

Nếu đã đổi `NEO4J_PASSWORD` trong `.env`, thay `toystore123` bằng mật khẩu đó.

## Cassandra

```powershell
docker compose cp .\database\cassandra_init.cql cassandra:/tmp/cassandra_init.cql
docker compose exec cassandra cqlsh -f /tmp/cassandra_init.cql
```

## MongoDB

`mongodb_init.js` có lệnh `drop()` và sẽ xóa dữ liệu MongoDB hiện có trước khi
nạp dữ liệu mẫu. Chỉ chạy khi chủ động muốn reset MongoDB; nên dừng ứng dụng
trước:

```powershell
docker compose stop app
docker compose cp .\database\mongodb_init.js mongodb:/tmp/mongodb_init.js
docker compose exec mongodb mongosh --quiet --file /tmp/mongodb_init.js
```

