// ============================================================================
// SCRIPT KHỞI TẠO CSDL MONGODB GỌN GÀNG - DỄ HIỂU - ĐẦY ĐỦ NGHIỆP VỤ CƠ BẢN
// Đề tài: Website Bán Đồ Chơi Trực Tuyến (Java + MongoDB + Redis + Neo4j)
// Môn học: Dữ liệu NoSQL (14DH - HUIT)
// ----------------------------------------------------------------------------
// Gồm 11 Collections mạch lạc, vừa đủ làm hoàn chỉnh Web & báo cáo đồ án:
//   01. users               : Tài khoản (Admin, Nhân viên, Khách hàng) & Địa chỉ
//   02. wallets             : Ví tiền ảo của khách (Nhập số tiền bấm Nạp là cộng thẳng)
//   03. wallet_transactions : Lịch sử Ví (Nạp tiền, Trừ tiền mua hàng, Hoàn tiền hủy đơn)
//   04. categories          : Danh mục đồ chơi (Phân cấp Cha - Con)
//   05. brands              : Thương hiệu đồ chơi
//   06. toys                : Sản phẩm đồ chơi (Thông số, Tồn kho, Ảnh, Đánh giá tóm tắt)
//   07. carts               : Giỏ hàng của khách
//   08. vouchers            : Mã giảm giá đơn hàng
//   09. orders              : Đơn đặt hàng (Thanh toán bằng VÍ TIỀN, VNPAY hoặc COD)
//   10. reviews             : Đánh giá & Bình luận sản phẩm
//   11. inventory_logs      : Phiếu nhập kho đồ chơi
// ============================================================================

use("ToyStoreDB");
db = db.getSiblingDB("ToyStoreDB");

// Xóa dữ liệu cũ để khởi tạo lại sạch sẽ
db.users.drop();
db.wallets.drop();
db.wallet_transactions.drop();
db.categories.drop();
db.brands.drop();
db.toys.drop();
db.carts.drop();
db.vouchers.drop();
db.orders.drop();
db.reviews.drop();
db.inventory_logs.drop();
// Xóa các collection thừa của bản cũ (nếu đã từng chạy)
db.payments.drop();
db.notifications.drop();
db.banners.drop();

// ============================================================================
// 1. COLLECTION: categories (Danh mục đồ chơi - Có phân cấp Cha - Con)
// ============================================================================
db.categories.insertMany([
  {
    category_code: "CAT01",
    name: "Đồ chơi Lắp ráp & Lego",
    slug: "do-choi-lap-rap-lego",
    parent_code: null,
    child_categories: ["CAT01_01", "CAT01_02"],
    description: "Các bộ xếp hình khối giúp phát triển tư duy không gian và sự sáng tạo.",
    recommended_age: "6+ tuổi",
    is_active: true
  },
  {
    category_code: "CAT02",
    name: "Đồ chơi Giáo dục & STEM",
    slug: "do-choi-giao-duc-stem",
    parent_code: null,
    child_categories: [],
    description: "Đồ chơi khoa học, lắp ráp robot, kính hiển vi và thí nghiệm thông minh.",
    recommended_age: "6-15 tuổi",
    is_active: true
  },
  {
    category_code: "CAT03",
    name: "Mô hình Nhân vật & Gundam",
    slug: "mo-hinh-nhan-vat",
    parent_code: null,
    child_categories: [],
    description: "Mô hình Gundam, Siêu anh hùng có khớp cử động linh hoạt.",
    recommended_age: "8+ tuổi",
    is_active: true
  },
  {
    category_code: "CAT04",
    name: "Búp bê & Đồ chơi Nhập vai",
    slug: "bup-be-nhap-vai",
    parent_code: null,
    child_categories: [],
    description: "Búp bê thời trang, nhà bếp mini, bộ đồ chơi bác sĩ cho bé.",
    recommended_age: "3-10 tuổi",
    is_active: true
  },
  {
    category_code: "CAT05",
    name: "Xe & Đồ chơi Điều khiển từ xa",
    slug: "do-choi-dieu-khien-tu-xa",
    parent_code: null,
    child_categories: [],
    description: "Xe đua địa hình RC, ô tô điều khiển từ xa sóng 2.4GHz.",
    recommended_age: "6+ tuổi",
    is_active: true
  },
  // 2 Danh mục con của CAT01 để minh họa mô hình Tree Structure trong báo cáo
  {
    category_code: "CAT01_01",
    name: "Lego City Thành Phố",
    slug: "lego-city",
    parent_code: "CAT01",
    child_categories: [],
    description: "Chủ đề trạm cảnh sát, cứu hỏa, thành phố.",
    recommended_age: "6-12 tuổi",
    is_active: true
  },
  {
    category_code: "CAT01_02",
    name: "Lego Technic Siêu Xe",
    slug: "lego-technic",
    parent_code: "CAT01",
    child_categories: [],
    description: "Mô hình siêu xe lắp ráp cơ khí chính xác.",
    recommended_age: "10+ tuổi",
    is_active: true
  }
]);

// ============================================================================
// 2. COLLECTION: brands (Thương hiệu đồ chơi)
// ============================================================================
db.brands.insertMany([
  { brand_code: "BRD01", name: "LEGO", origin_country: "Đan Mạch", is_active: true },
  { brand_code: "BRD02", name: "SmartKids STEM", origin_country: "Nhật Bản", is_active: true },
  { brand_code: "BRD03", name: "Bandai Namco", origin_country: "Nhật Bản", is_active: true },
  { brand_code: "BRD04", name: "Mattel Barbie", origin_country: "Mỹ", is_active: true },
  { brand_code: "BRD05", name: "Rastar RC", origin_country: "Đức", is_active: true },
  { brand_code: "BRD06", name: "MotherGarden", origin_country: "Hàn Quốc", is_active: true }
]);

// ============================================================================
// 3. COLLECTION: users (Tài khoản Admin, Nhân viên & Khách hàng)
// ============================================================================
db.users.insertMany([
  {
    user_code: "USR001",
    username: "admin",
    password: "123", // Mật khẩu đơn giản phục vụ demo đồ án (khi lên code Java có thể băm BCrypt/SHA256)
    full_name: "Nguyễn Quản Trị",
    gender: "Nam",
    birth_year: 1998,
    email: "admin@toystore.vn",
    phone: "0901234567",
    role: "ADMIN",
    address: {
      street: "140 Lê Trọng Tấn",
      ward: "Phường Tây Thạnh",
      district: "Quận Tân Phú",
      city: "TP.HCM"
    },
    wishlist: ["TOY001", "TOY004"],
    created_at: new Date("2025-01-10T08:00:00Z"),
    status: "ACTIVE"
  },
  {
    user_code: "USR002",
    username: "nhanvien",
    password: "123",
    full_name: "Trần Thị Thu Ngân",
    gender: "Nữ",
    birth_year: 2001,
    email: "thungan@toystore.vn",
    phone: "0902345678",
    role: "STAFF",
    address: {
      street: "45 Nguyễn Sơn",
      ward: "Phường Phú Thạnh",
      district: "Quận Tân Phú",
      city: "TP.HCM"
    },
    wishlist: [],
    created_at: new Date("2025-02-01T09:00:00Z"),
    status: "ACTIVE"
  },
  {
    user_code: "KH001",
    username: "tranminhtuan",
    password: "123",
    full_name: "Trần Minh Tuấn",
    gender: "Nam",
    birth_year: 1992,
    email: "tuan.tran@gmail.com",
    phone: "0911222333",
    role: "CUSTOMER",
    address: {
      street: "215 Điện Biên Phủ",
      ward: "Phường 15",
      district: "Quận Bình Thạnh",
      city: "TP.HCM"
    },
    wishlist: ["TOY001", "TOY002", "TOY006"],
    created_at: new Date("2025-02-15T10:30:00Z"),
    status: "ACTIVE"
  },
  {
    user_code: "KH002",
    username: "lethilan",
    password: "123",
    full_name: "Lê Thị Lan",
    gender: "Nữ",
    birth_year: 1995,
    email: "lan.le95@gmail.com",
    phone: "0988777666",
    role: "CUSTOMER",
    address: {
      street: "88 Cộng Hòa",
      ward: "Phường 4",
      district: "Quận Tân Bình",
      city: "TP.HCM"
    },
    wishlist: ["TOY005", "TOY008"],
    created_at: new Date("2025-03-01T14:20:00Z"),
    status: "ACTIVE"
  },
  {
    user_code: "KH003",
    username: "phamquocbao",
    password: "123",
    full_name: "Phạm Quốc Bảo",
    gender: "Nam",
    birth_year: 1989,
    email: "baopham.hn@gmail.com",
    phone: "0933444555",
    role: "CUSTOMER",
    address: {
      street: "120 Cầu Giấy",
      ward: "Phường Quan Hoa",
      district: "Quận Cầu Giấy",
      city: "Hà Nội"
    },
    wishlist: ["TOY003", "TOY007"],
    created_at: new Date("2025-03-12T16:10:00Z"),
    status: "ACTIVE"
  },
  {
    user_code: "KH004",
    username: "dothanhbinh",
    password: "123",
    full_name: "Đỗ Thanh Bình",
    gender: "Nữ",
    birth_year: 1997,
    email: "binh.do@gmail.com",
    phone: "0977888999",
    role: "CUSTOMER",
    address: {
      street: "56 Nguyễn Văn Linh",
      ward: "Phường Nam Dương",
      district: "Quận Hải Châu",
      city: "Đà Nẵng"
    },
    wishlist: ["TOY005"],
    created_at: new Date("2025-04-05T11:00:00Z"),
    status: "ACTIVE"
  }
]);

// ============================================================================
// 4. COLLECTION: wallets (Ví tiền của khách hàng - Cơ bản & Trực tiếp)
//    -> Khách nhập số tiền bấm "Nạp tiền" -> Cộng thẳng vào `balance`
//    -> Khách mua hàng chọn "Ví tiền" -> Kiểm tra `balance >= total_amount` và trừ thẳng
// ============================================================================
db.wallets.insertMany([
  {
    wallet_code: "WAL_KH001",
    user_code: "KH001",
    balance: 3500000, // Số dư hiện có trong ví: 3.500.000đ
    status: "ACTIVE",
    updated_at: new Date("2025-08-18T08:40:00Z")
  },
  {
    wallet_code: "WAL_KH002",
    user_code: "KH002",
    balance: 2500000, // Số dư hiện có: 2.500.000đ
    status: "ACTIVE",
    updated_at: new Date("2025-08-10T10:00:00Z")
  },
  {
    wallet_code: "WAL_KH003",
    user_code: "KH003",
    balance: 1200000, // Số dư hiện có: 1.200.000đ
    status: "ACTIVE",
    updated_at: new Date("2025-08-05T15:00:00Z")
  },
  {
    wallet_code: "WAL_KH004",
    user_code: "KH004",
    balance: 500000, // Số dư hiện có: 500.000đ
    status: "ACTIVE",
    updated_at: new Date("2025-08-12T11:20:00Z")
  }
]);

// ============================================================================
// 5. COLLECTION: wallet_transactions (Lịch sử Nạp tiền / Thanh toán / Hoàn tiền)
//    -> Giúp khách hàng & Admin xem lại lịch sử cộng/trừ tiền trong ví rõ ràng
// ============================================================================
db.wallet_transactions.insertMany([
  {
    txn_code: "WTXN_001",
    wallet_code: "WAL_KH001",
    user_code: "KH001",
    type: "TOP_UP", // Nạp tiền vào ví
    amount: 6029000,
    balance_before: 0,
    balance_after: 6029000,
    order_code: null,
    note: "Khách tự nạp tiền vào ví trên hệ thống",
    created_at: new Date("2025-06-01T08:30:00Z")
  },
  {
    txn_code: "WTXN_002",
    wallet_code: "WAL_KH001",
    user_code: "KH001",
    type: "PAYMENT", // Trừ tiền thanh toán đơn hàng
    amount: -2529000,
    balance_before: 6029000,
    balance_after: 3500000,
    order_code: "HD001",
    note: "Thanh toán đơn hàng #HD001 bằng Ví tiền",
    created_at: new Date("2025-06-01T09:15:00Z")
  },
  {
    txn_code: "WTXN_003",
    wallet_code: "WAL_KH002",
    user_code: "KH002",
    type: "TOP_UP",
    method: "VNPAY_SANDBOX",
    vnp_txn_no: "14520918",
    amount: 2500000,
    balance_before: 0,
    balance_after: 2500000,
    order_code: null,
    note: "Nạp tiền vào ví qua cổng VNPay Sandbox",
    created_at: new Date("2025-06-10T10:00:00Z")
  },
  {
    txn_code: "WTXN_004",
    wallet_code: "WAL_KH003",
    user_code: "KH003",
    type: "TOP_UP",
    amount: 3159000,
    balance_before: 0,
    balance_after: 3159000,
    order_code: null,
    note: "Khách tự nạp tiền vào ví trên hệ thống",
    created_at: new Date("2025-07-18T16:00:00Z")
  },
  {
    txn_code: "WTXN_005",
    wallet_code: "WAL_KH003",
    user_code: "KH003",
    type: "PAYMENT",
    amount: -1959000,
    balance_before: 3159000,
    balance_after: 1200000,
    order_code: "HD004",
    note: "Thanh toán đơn hàng #HD004 bằng Ví tiền",
    created_at: new Date("2025-07-18T16:45:00Z")
  },
  {
    txn_code: "WTXN_006",
    wallet_code: "WAL_KH004",
    user_code: "KH004",
    type: "TOP_UP",
    amount: 500000,
    balance_before: 0,
    balance_after: 500000,
    order_code: null,
    note: "Khách tự nạp tiền vào ví trên hệ thống",
    created_at: new Date("2025-08-12T11:20:00Z")
  }
]);

// ============================================================================
// 6. COLLECTION: toys (Sản phẩm đồ chơi)
// ============================================================================
db.toys.insertMany([
  {
    toy_code: "TOY001",
    slug: "bo-lego-city-tram-canh-sat-tuan-tra",
    name: "Bộ Lego City Trạm Cảnh Sát Tuần Tra",
    description: "Bộ đồ chơi lắp ráp Lego City chính hãng giúp bé hóa thân thành chiến sĩ cảnh sát bảo vệ thành phố.",
    base_price: 1250000,
    discount_percent: 10,
    sale_price: 1125000,
    stock_quantity: 35,
    sold_count: 48,
    category: {
      category_code: "CAT01_01",
      name: "Lego City Thành Phố"
    },
    brand: {
      brand_code: "BRD01",
      name: "LEGO",
      country: "Đan Mạch"
    },
    specs: {
      age_range: "6-12 tuổi",
      min_age: 6,
      material: "Nhựa ABS nguyên sinh an toàn",
      pieces_count: 668,
      weight_gram: 1150,
      battery_required: false
    },
    tags: ["Lego", "Cảnh sát", "Lắp ráp", "Bán chạy", "Bé trai"],
    images: [
      "/images/toys/toy001-1.jpg",
      "/images/toys/toy001-2.jpg",
      "/images/toys/toy001-3.jpg",
      "/images/toys/toy001-4.jpg"
    ],
    rating_summary: { average: 4.5, review_count: 2 },
    created_at: new Date("2025-01-15T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY002",
    slug: "lego-technic-sieu-xe-dua-ferrari-daytona",
    name: "Lego Technic Siêu Xe Đua Ferrari Daytona",
    description: "Mô hình siêu xe tỷ lệ 1:8 với động cơ V12 chuyển động chân thực.",
    base_price: 2450000,
    discount_percent: 15,
    sale_price: 2082500,
    stock_quantity: 12,
    sold_count: 25,
    category: { category_code: "CAT01_02", name: "Lego Technic Siêu Xe" },
    brand: { brand_code: "BRD01", name: "LEGO", country: "Đan Mạch" },
    specs: {
      age_range: "12+ tuổi",
      min_age: 12,
      material: "Nhựa ABS cao cấp",
      pieces_count: 1432,
      weight_gram: 2100,
      battery_required: false
    },
    tags: ["Lego", "Technic", "Siêu xe", "Sưu tầm"],
    images: [
      "/images/toys/toy002-1.jpg",
      "/images/toys/toy002-2.jpg",
      "/images/toys/toy002-3.jpg"
    ],
    rating_summary: { average: 5.0, review_count: 1 },
    created_at: new Date("2025-01-20T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY003",
    slug: "bo-robot-lap-trinh-stem-solar-12-trong-1",
    name: "Bộ Robot Lập Trình STEM Solar 12 Trong 1",
    description: "Lắp ráp 12 kiểu robot tự di chuyển dưới ánh nắng mặt trời không cần pin.",
    base_price: 420000,
    discount_percent: 5,
    sale_price: 399000,
    stock_quantity: 50,
    sold_count: 62,
    category: { category_code: "CAT02", name: "Đồ chơi Giáo dục & STEM" },
    brand: { brand_code: "BRD02", name: "SmartKids STEM", country: "Nhật Bản" },
    specs: {
      age_range: "8-14 tuổi",
      min_age: 8,
      material: "Nhựa ABS + Pin năng lượng mặt trời",
      pieces_count: 190,
      weight_gram: 600,
      battery_required: false
    },
    tags: ["STEM", "Robot", "Năng lượng mặt trời", "Khoa học", "Bán chạy"],
    images: [
      "/images/toys/toy003-1.jpg",
      "/images/toys/toy003-2.jpg",
      "/images/toys/toy003-3.jpg",
      "/images/toys/toy003-4.jpg"
    ],
    rating_summary: { average: 5.0, review_count: 1 },
    created_at: new Date("2025-02-01T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY004",
    slug: "mo-hinh-gundam-astray-red-frame-rg",
    name: "Mô Hình Gundam Astray Red Frame RG 1/144",
    description: "Sản phẩm Bandai chính hãng Nhật Bản, lắp ráp khớp linh hoạt kèm thanh kiếm Katana.",
    base_price: 780000,
    discount_percent: 0,
    sale_price: 780000,
    stock_quantity: 18,
    sold_count: 34,
    category: { category_code: "CAT03", name: "Mô hình Nhân vật & Gundam" },
    brand: { brand_code: "BRD03", name: "Bandai Namco", country: "Nhật Bản" },
    specs: {
      age_range: "10+ tuổi",
      min_age: 10,
      material: "Nhựa PS, PE, PP",
      pieces_count: 310,
      weight_gram: 520,
      battery_required: false
    },
    tags: ["Gundam", "Bandai", "Mô hình", "Anime"],
    images: [
      "/images/toys/toy004-1.jpg",
      "/images/toys/toy004-2.jpg",
      "/images/toys/toy004-3.jpg",
      "/images/toys/toy004-4.jpg",
      "/images/toys/toy004-5.jpg"
    ],
    rating_summary: { average: 0, review_count: 0 }, // Chưa có đánh giá nào
    created_at: new Date("2025-02-10T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY005",
    slug: "ngoi-nha-bup-be-barbie-dreamhouse-3-tang",
    name: "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
    description: "Biệt thự búp bê 3 tầng kèm thang máy, cầu trượt và hiệu ứng đèn nhạc vui nhộn.",
    base_price: 1650000,
    discount_percent: 10,
    sale_price: 1485000,
    stock_quantity: 22,
    sold_count: 39,
    category: { category_code: "CAT04", name: "Búp bê & Đồ chơi Nhập vai" },
    brand: { brand_code: "BRD04", name: "Mattel Barbie", country: "Mỹ" },
    specs: {
      age_range: "3-10 tuổi",
      min_age: 3,
      material: "Nhựa nguyên sinh & Vải",
      pieces_count: 75,
      weight_gram: 3200,
      battery_required: true
    },
    tags: ["Búp bê", "Barbie", "Nhập vai", "Bé gái", "Bán chạy"],
    images: [
      "/images/toys/toy005-1.jpg",
      "/images/toys/toy005-2.jpg",
      "/images/toys/toy005-3.jpg",
      "/images/toys/toy005-4.jpg"
    ],
    rating_summary: { average: 5.0, review_count: 1 },
    created_at: new Date("2025-02-18T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY006",
    slug: "xe-dua-dia-hinh-dieu-khien-rc-rock-crawler-4wd",
    name: "Xe Đua Địa Hình Điều Khiển Từ Xa RC 4WD",
    description: "Xe địa hình 2 cầu 4WD vỏ hợp kim, giảm xóc lò xo leo dốc mạnh mẽ.",
    base_price: 690000,
    discount_percent: 5,
    sale_price: 655500,
    stock_quantity: 28,
    sold_count: 41,
    category: { category_code: "CAT05", name: "Xe & Đồ chơi Điều khiển từ xa" },
    brand: { brand_code: "BRD05", name: "Rastar RC", country: "Đức" },
    specs: {
      age_range: "6-14 tuổi",
      min_age: 6,
      material: "Hợp kim nhôm & Nhựa chống va đập",
      pieces_count: 1,
      weight_gram: 1450,
      battery_required: true
    },
    tags: ["Xe điều khiển", "RC", "Địa hình", "Bé trai"],
    images: [
      "/images/toys/toy006-1.jpg",
      "/images/toys/toy006-2.jpg",
      "/images/toys/toy006-3.jpg",
      "/images/toys/toy006-4.jpg",
      "/images/toys/toy006-5.jpg"
    ],
    rating_summary: { average: 0, review_count: 0 }, // Chưa có đánh giá nào
    created_at: new Date("2025-03-01T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY007",
    slug: "bo-thi-nghiem-kinh-hien-vi-quang-hoc-1200x",
    name: "Bộ Thí Nghiệm Kính Hiển Vi Quang Học 1200X",
    description: "Độ phóng đại 1200X kèm đèn LED soi mẫu và hộp tiêu bản sinh học cho bé.",
    base_price: 550000,
    discount_percent: 0,
    sale_price: 550000,
    stock_quantity: 8,
    sold_count: 29,
    category: { category_code: "CAT02", name: "Đồ chơi Giáo dục & STEM" },
    brand: { brand_code: "BRD02", name: "SmartKids STEM", country: "Nhật Bản" },
    specs: {
      age_range: "7-15 tuổi",
      min_age: 7,
      material: "Thấu kính quang học & Hợp kim",
      pieces_count: 28,
      weight_gram: 950,
      battery_required: true
    },
    tags: ["STEM", "Kính hiển vi", "Khoa học", "Giáo dục"],
    images: [
      "/images/toys/toy007-1.jpg",
      "/images/toys/toy007-2.jpg",
      "/images/toys/toy007-3.jpg",
      "/images/toys/toy007-4.jpg"
    ],
    rating_summary: { average: 0, review_count: 0 }, // Chưa có đánh giá nào
    created_at: new Date("2025-03-10T08:00:00Z"),
    status: "AVAILABLE"
  },
  {
    toy_code: "TOY008",
    slug: "bo-do-choi-bac-si-nhi-vali-keo-35-chi-tiet",
    name: "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết",
    description: "Ống nghe có đèn nhịp tim giúp bé nhập vai bác sĩ khám bệnh đầy hào hứng.",
    base_price: 360000,
    discount_percent: 0,
    sale_price: 360000,
    stock_quantity: 45,
    sold_count: 53,
    category: { category_code: "CAT04", name: "Búp bê & Đồ chơi Nhập vai" },
    brand: { brand_code: "BRD06", name: "MotherGarden", country: "Hàn Quốc" },
    specs: {
      age_range: "3-8 tuổi",
      min_age: 3,
      material: "Nhựa PP nguyên sinh an toàn",
      pieces_count: 35,
      weight_gram: 880,
      battery_required: true
    },
    tags: ["Nhập vai", "Bác sĩ", "Bé gái", "Bé trai", "Mầm non"],
    images: [
      "/images/toys/toy008-1.jpg",
      "/images/toys/toy008-2.jpg",
      "/images/toys/toy008-3.jpg",
      "/images/toys/toy008-4.jpg"
    ],
    rating_summary: { average: 0, review_count: 0 }, // Chưa có đánh giá nào
    created_at: new Date("2025-03-20T08:00:00Z"),
    status: "AVAILABLE"
  }
]);

// ============================================================================
// 7. COLLECTION: carts (Giỏ hàng của khách hàng)
// ============================================================================
db.carts.insertMany([
  {
    cart_id: "CART_KH001",
    user_code: "KH001",
    items: [
      {
        toy_code: "TOY002",
        toy_name: "Lego Technic Siêu Xe Đua Ferrari Daytona",
        thumbnail: "/images/toys/toy002-1.jpg",
        unit_price: 2082500,
        quantity: 1,
        sub_total: 2082500
      },
      {
        toy_code: "TOY004",
        toy_name: "Mô Hình Gundam Astray Red Frame RG 1/144",
        thumbnail: "/images/toys/toy004-1.jpg",
        unit_price: 780000,
        quantity: 1,
        sub_total: 780000
      }
    ],
    updated_at: new Date("2025-08-18T09:10:00Z")
  },
  {
    cart_id: "CART_KH002",
    user_code: "KH002",
    items: [
      {
        toy_code: "TOY005",
        toy_name: "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
        thumbnail: "/images/toys/toy005-1.jpg",
        unit_price: 1485000,
        quantity: 1,
        sub_total: 1485000
      }
    ],
    updated_at: new Date("2025-08-18T10:05:00Z")
  }
]);

// ============================================================================
// 8. COLLECTION: vouchers (Mã giảm giá cơ bản)
// ============================================================================
db.vouchers.insertMany([
  {
    voucher_code: "THIEUNHI16",
    title: "Giảm ngay 150.000đ cho đơn từ 1.000.000đ",
    discount_type: "FIXED",
    discount_value: 150000,
    min_order_value: 1000000,
    usage_limit: 100,
    used_count: 24,
    end_date: new Date("2027-12-31T23:59:59Z"),
    is_active: true
  },
  {
    voucher_code: "GIAM50K",
    title: "Giảm ngay 50.000đ cho đơn từ 400.000đ",
    discount_type: "FIXED",
    discount_value: 50000,
    min_order_value: 400000,
    usage_limit: 200,
    used_count: 45,
    end_date: new Date("2027-12-31T23:59:59Z"),
    is_active: true
  }
]);

// ============================================================================
// 9. COLLECTION: orders (Đơn đặt hàng - 3 phương thức thanh toán:
//    "WALLET" = Trừ thẳng Ví tiền của khách | "VNPAY" = Cổng thanh toán VNPay | "COD" = Tiền mặt khi nhận hàng)
// ============================================================================
db.orders.insertMany([
  {
    order_code: "HD001",
    order_date: new Date("2025-06-01T09:15:00Z"),
    status: "COMPLETED", // PENDING -> CONFIRMED -> SHIPPING -> COMPLETED / CANCELLED
    customer: {
      user_code: "KH001",
      full_name: "Trần Minh Tuấn",
      phone: "0911222333",
      city: "TP.HCM",
      shipping_address: "215 Điện Biên Phủ, Phường 15, Quận Bình Thạnh, TP.HCM"
    },
    items: [
      {
        toy_code: "TOY001",
        toy_name: "Bộ Lego City Trạm Cảnh Sát Tuần Tra",
        quantity: 2,
        unit_price: 1125000,
        sub_total: 2250000
      },
      {
        toy_code: "TOY003",
        toy_name: "Bộ Robot Lập Trình STEM Solar 12 Trong 1",
        quantity: 1,
        unit_price: 399000,
        sub_total: 399000
      }
    ],
    items_subtotal: 2649000,
    shipping_fee: 30000,
    voucher_code: "THIEUNHI16",
    discount_amount: 150000,
    total_amount: 2529000,
    payment_method: "WALLET",
    payment_status: "PAID",
    note: "Gói quà sinh nhật giúp mình"
  },
  {
    order_code: "HD002",
    order_date: new Date("2025-06-12T14:30:00Z"),
    status: "COMPLETED",
    customer: {
      user_code: "KH002",
      full_name: "Lê Thị Lan",
      phone: "0988777666",
      city: "TP.HCM",
      shipping_address: "88 Cộng Hòa, Phường 4, Quận Tân Bình, TP.HCM"
    },
    items: [
      {
        toy_code: "TOY005",
        toy_name: "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
        quantity: 1,
        unit_price: 1485000,
        sub_total: 1485000
      },
      {
        toy_code: "TOY008",
        toy_name: "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết",
        quantity: 2,
        unit_price: 360000,
        sub_total: 720000
      }
    ],
    items_subtotal: 2205000,
    shipping_fee: 25000,
    voucher_code: "THIEUNHI16",
    discount_amount: 150000,
    total_amount: 2080000,
    payment_method: "COD",
    payment_status: "PAID",
    note: "Gọi trước khi giao"
  },
  {
    order_code: "HD003",
    order_date: new Date("2025-07-05T10:20:00Z"),
    status: "COMPLETED",
    customer: {
      user_code: "KH001",
      full_name: "Trần Minh Tuấn",
      phone: "0911222333",
      city: "TP.HCM",
      shipping_address: "215 Điện Biên Phủ, Phường 15, Quận Bình Thạnh, TP.HCM"
    },
    items: [
      {
        toy_code: "TOY002",
        toy_name: "Lego Technic Siêu Xe Đua Ferrari Daytona",
        quantity: 1,
        unit_price: 2082500,
        sub_total: 2082500
      },
      {
        toy_code: "TOY006",
        toy_name: "Xe Đua Địa Hình Điều Khiển Từ Xa RC 4WD",
        quantity: 1,
        unit_price: 655500,
        sub_total: 655500
      }
    ],
    items_subtotal: 2738000,
    shipping_fee: 0,
    voucher_code: null,
    discount_amount: 0,
    total_amount: 2738000,
    payment_method: "VNPAY",
    vnp_txn_no: "14588901",
    payment_status: "PAID",
    note: "Thanh toán trực tiếp qua VNPay Sandbox"
  },
  {
    order_code: "HD004",
    order_date: new Date("2025-07-18T16:45:00Z"),
    status: "COMPLETED",
    customer: {
      user_code: "KH003",
      full_name: "Phạm Quốc Bảo",
      phone: "0933444555",
      city: "Hà Nội",
      shipping_address: "120 Cầu Giấy, Phường Quan Hoa, Quận Cầu Giấy, Hà Nội"
    },
    items: [
      {
        toy_code: "TOY004",
        toy_name: "Mô Hình Gundam Astray Red Frame RG 1/144",
        quantity: 2,
        unit_price: 780000,
        sub_total: 1560000
      },
      {
        toy_code: "TOY003",
        toy_name: "Bộ Robot Lập Trình STEM Solar 12 Trong 1",
        quantity: 1,
        unit_price: 399000,
        sub_total: 399000
      }
    ],
    items_subtotal: 1959000,
    shipping_fee: 0,
    voucher_code: null,
    discount_amount: 0,
    total_amount: 1959000,
    payment_method: "WALLET",
    payment_status: "PAID",
    note: "Giao ngoài giờ hành chính"
  },
  {
    order_code: "HD005",
    order_date: new Date("2025-07-25T11:10:00Z"),
    status: "COMPLETED",
    customer: {
      user_code: "KH002",
      full_name: "Lê Thị Lan",
      phone: "0988777666",
      city: "TP.HCM",
      shipping_address: "88 Cộng Hòa, Phường 4, Quận Tân Bình, TP.HCM"
    },
    items: [
      {
        toy_code: "TOY007",
        toy_name: "Bộ Thí Nghiệm Kính Hiển Vi Quang Học 1200X",
        quantity: 1,
        unit_price: 550000,
        sub_total: 550000
      },
      {
        toy_code: "TOY001",
        toy_name: "Bộ Lego City Trạm Cảnh Sát Tuần Tra",
        quantity: 1,
        unit_price: 1125000,
        sub_total: 1125000
      }
    ],
    items_subtotal: 1675000,
    shipping_fee: 0,
    voucher_code: "GIAM50K",
    discount_amount: 50000,
    total_amount: 1625000,
    payment_method: "COD", // Sửa từ WALLET: không có wallet_transaction tương ứng và số dư KH002 không bị trừ
    payment_status: "PAID",
    note: ""
  },
  {
    order_code: "HD006",
    order_date: new Date("2025-08-16T19:00:00Z"),
    status: "SHIPPING",
    customer: {
      user_code: "KH004",
      full_name: "Đỗ Thanh Bình",
      phone: "0977888999",
      city: "Đà Nẵng",
      shipping_address: "56 Nguyễn Văn Linh, Phường Nam Dương, Quận Hải Châu, Đà Nẵng"
    },
    items: [
      {
        toy_code: "TOY005",
        toy_name: "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
        quantity: 1,
        unit_price: 1485000,
        sub_total: 1485000
      },
      {
        toy_code: "TOY008",
        toy_name: "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết",
        quantity: 1,
        unit_price: 360000,
        sub_total: 360000
      }
    ],
    items_subtotal: 1845000,
    shipping_fee: 30000,
    voucher_code: null,
    discount_amount: 0,
    total_amount: 1875000,
    payment_method: "COD",
    payment_status: "UNPAID",
    note: "Hàng dễ vỡ xin nhẹ tay"
  }
]);

// ============================================================================
// 10. COLLECTION: reviews (Đánh giá sản phẩm của khách hàng)
// ============================================================================
db.reviews.insertMany([
  {
    review_code: "REV001",
    toy_code: "TOY001",
    order_code: "HD001",
    user_code: "KH001",
    full_name: "Trần Minh Tuấn",
    rating: 5,
    comment: "Nhựa Lego chính hãng rất sắc nét, bé nhà mình lắp suốt cuối tuần!",
    created_at: new Date("2025-06-05T10:00:00Z")
  },
  {
    review_code: "REV002",
    toy_code: "TOY001",
    order_code: "HD005",
    user_code: "KH002",
    full_name: "Lê Thị Lan",
    rating: 4,
    comment: "Đóng gói kỹ, sách hướng dẫn trực quan dễ hiểu.",
    created_at: new Date("2025-07-28T15:30:00Z")
  },
  {
    review_code: "REV003",
    toy_code: "TOY002",
    order_code: "HD003",
    user_code: "KH001",
    full_name: "Trần Minh Tuấn",
    rating: 5,
    comment: "Bộ hộp số và động cơ V12 chuyển động cực kỳ chân thực.",
    created_at: new Date("2025-07-08T20:15:00Z")
  },
  {
    review_code: "REV004",
    toy_code: "TOY003",
    order_code: "HD004",
    user_code: "KH003",
    full_name: "Phạm Quốc Bảo",
    rating: 5,
    comment: "Giúp con hiểu nguyên lý quang năng chuyển thành cơ năng rất hay.",
    created_at: new Date("2025-07-22T09:40:00Z")
  },
  {
    review_code: "REV005",
    toy_code: "TOY005",
    order_code: "HD002",
    user_code: "KH002",
    full_name: "Lê Thị Lan",
    rating: 5,
    comment: "Con gái mình mê tít, có cả đèn và âm thanh ở phòng bếp.",
    created_at: new Date("2025-06-16T11:30:00Z")
  }
]);

// ============================================================================
// 11. COLLECTION: inventory_logs (Phiếu Nhập kho đồ chơi)
// ============================================================================
db.inventory_logs.insertMany([
  {
    log_code: "PN001",
    action_type: "IMPORT",
    created_by: "USR001",
    supplier_name: "Công ty Phân phối Đồ chơi Việt Tinh Anh",
    items: [
      { toy_code: "TOY001", quantity_added: 40, import_price: 820000 },
      { toy_code: "TOY002", quantity_added: 20, import_price: 1650000 }
    ],
    note: "Nhập lô hàng Lego chính hãng đợt 1",
    created_at: new Date("2025-05-01T08:30:00Z")
  },
  {
    log_code: "PN002",
    action_type: "IMPORT",
    created_by: "USR002",
    supplier_name: "Nhà phân phối SmartKids & Bandai Việt Nam",
    items: [
      { toy_code: "TOY003", quantity_added: 50, import_price: 250000 },
      { toy_code: "TOY004", quantity_added: 20, import_price: 520000 }
    ],
    note: "Nhập đồ chơi STEM và Gundam mùa hè",
    created_at: new Date("2025-05-15T10:00:00Z")
  }
]);

// ============================================================================
// 12. TẠO INDEXES CƠ BẢN & TỐI ƯU
// ============================================================================
db.categories.createIndex({ category_code: 1 }, { unique: true });
db.brands.createIndex({ brand_code: 1 }, { unique: true });
db.users.createIndex({ user_code: 1 }, { unique: true });
db.users.createIndex({ username: 1 }, { unique: true });
db.wallets.createIndex({ user_code: 1 }, { unique: true });
db.wallet_transactions.createIndex({ user_code: 1, created_at: -1 });
db.toys.createIndex({ toy_code: 1 }, { unique: true });
db.toys.createIndex({ "category.category_code": 1, sale_price: 1 });
db.toys.createIndex({ name: "text", tags: "text" });
db.carts.createIndex({ user_code: 1 }, { unique: true });
db.vouchers.createIndex({ voucher_code: 1 }, { unique: true });
db.orders.createIndex({ order_code: 1 }, { unique: true });
db.orders.createIndex({ "customer.user_code": 1, order_date: -1 });
db.reviews.createIndex({ toy_code: 1, created_at: -1 });

print("=== ĐÃ KHỞI TẠO XONG 11 COLLECTIONS GỌN GÀNG CHO ToyStoreDB! ===");
