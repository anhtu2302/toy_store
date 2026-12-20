package com.toystore.service;

import com.datastax.oss.driver.api.core.CqlSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toystore.model.*;
import com.toystore.model.embedded.*;
import com.toystore.neo4j.node.*;
import com.toystore.neo4j.rel.*;
import com.toystore.repository.mongo.*;
import com.toystore.repository.neo4j.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * DataSeederService – Bổ sung lặp an toàn dữ liệu mẫu cho cả bốn CSDL khi khởi động.
 *
 * Thứ tự:
 *  1. MongoDB  – bổ sung document còn thiếu, băm BCrypt mật khẩu chưa mã hóa
 *  2. Cassandra – tạo keyspace + bảng + dữ liệu mẫu HD001-HD006
 *  3. Neo4j    – tạo nodes + relationships từ đơn COMPLETED và wishlist
 *  4. Redis    – seed bestseller sorted set, cache categories
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class DataSeederService implements ApplicationRunner {

    // ===== MongoDB =====
    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ToyRepository toyRepository;
    private final CartRepository cartRepository;
    private final VoucherRepository voucherRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final InventoryLogRepository inventoryLogRepository;
    private final MongoTemplate mongoTemplate;

    // ===== Redis =====
    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    // ===== Neo4j =====
    private final Neo4jClient neo4jClient;
    private final CustomerNodeRepository customerNodeRepository;
    private final ToyNodeRepository toyNodeRepository;
    private final CategoryNodeRepository categoryNodeRepository;
    private final BrandNodeRepository brandNodeRepository;

    // ===== Cassandra =====
    private final CqlSession cqlSession;

    // ===== Security =====
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        log.info("╔══════════════════════════════════════════════╗");
        log.info("║  TOYSTORE – Khởi tạo dữ liệu                ║");
        log.info("╚══════════════════════════════════════════════╝");

        seedMongoDB();
        seedCassandra();
        seedNeo4jFromMongo();
        seedRedis();

        log.info("╔══════════════════════════════════════════════╗");
        log.info("║  TOYSTORE – Khởi tạo hoàn tất!              ║");
        log.info("╚══════════════════════════════════════════════╝");
    }

    // ══════════════════════════════════════════════════════════════════
    //  MONGODB
    // ══════════════════════════════════════════════════════════════════

    private void seedMongoDB() {
        ensureMongoIndexes();
        log.info("[MongoDB] Bổ sung các bản ghi mẫu còn thiếu...");
        seedCategories();
        seedBrands();
        seedUsers();
        seedWallets();
        seedWalletTransactions();
        seedToys();
        seedCarts();
        seedVouchers();
        seedOrders();
        seedReviews();
        seedInventoryLogs();
        correctKnownSampleDataIssues();
        seedCounters();
        hashPasswords();
        log.info("[MongoDB] Seed hoàn tất – dữ liệu hiện có được giữ nguyên");
    }

    private void correctKnownSampleDataIssues() {
        Query hd005 = Query.query(Criteria.where("order_code").is("HD005"));
        boolean hasWalletTransaction = mongoTemplate.exists(
            Query.query(Criteria.where("order_code").is("HD005")), "wallet_transactions");
        if (!hasWalletTransaction) {
            mongoTemplate.updateFirst(
                hd005.addCriteria(Criteria.where("payment_method").is("WALLET")),
                new Update().set("payment_method", "COD"),
                Order.class);
        }

        for (String toyCode : List.of("TOY004", "TOY006", "TOY007", "TOY008")) {
            long reviewCount = mongoTemplate.count(
                Query.query(Criteria.where("toy_code").is(toyCode)), "reviews");
            if (reviewCount == 0) {
                mongoTemplate.updateFirst(
                    Query.query(Criteria.where("toy_code").is(toyCode)),
                    new Update().set("rating_summary.average", 0.0)
                        .set("rating_summary.review_count", 0),
                    Toy.class);
            }
        }
    }

    private void ensureMongoIndexes() {
        mongoTemplate.indexOps("categories").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("category_code", Sort.Direction.ASC)
                .unique().named("category_code_1"));
        mongoTemplate.indexOps("categories").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("slug", Sort.Direction.ASC)
                .unique().named("slug_1"));
        mongoTemplate.indexOps("brands").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("brand_code", Sort.Direction.ASC)
                .unique().named("brand_code_1"));
        mongoTemplate.indexOps("users").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("user_code", Sort.Direction.ASC)
                .unique().named("user_code_1"));
        mongoTemplate.indexOps("users").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("username", Sort.Direction.ASC)
                .unique().named("username_1"));
        mongoTemplate.indexOps("users").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("email", Sort.Direction.ASC)
                .unique().named("email_1"));
        mongoTemplate.indexOps("wallets").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("wallet_code", Sort.Direction.ASC)
                .unique().named("wallet_code_1"));
        mongoTemplate.indexOps("wallets").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("user_code", Sort.Direction.ASC)
                .unique().named("user_code_1"));
        mongoTemplate.indexOps("wallet_transactions").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("txn_code", Sort.Direction.ASC)
                .unique().named("txn_code_1"));
        mongoTemplate.indexOps("wallet_transactions").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("user_code", Sort.Direction.ASC)
                .on("created_at", Sort.Direction.DESC)
                .named("user_code_1_created_at_-1"));
        mongoTemplate.indexOps("toys").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("toy_code", Sort.Direction.ASC)
                .unique().named("toy_code_1"));
        mongoTemplate.indexOps("toys").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("slug", Sort.Direction.ASC)
                .unique().named("slug_1"));
        mongoTemplate.indexOps("toys").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("category.category_code", Sort.Direction.ASC)
                .on("sale_price", Sort.Direction.ASC)
                .named("category.category_code_1_sale_price_1"));
        mongoTemplate.getCollection("toys").createIndex(
            com.mongodb.client.model.Indexes.compoundIndex(
                com.mongodb.client.model.Indexes.text("name"),
                com.mongodb.client.model.Indexes.text("tags")));
        mongoTemplate.indexOps("carts").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("user_code", Sort.Direction.ASC)
                .unique().named("user_code_1"));
        mongoTemplate.indexOps("vouchers").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("voucher_code", Sort.Direction.ASC)
                .unique().named("voucher_code_1"));
        mongoTemplate.indexOps("orders").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("order_code", Sort.Direction.ASC)
                .unique().named("order_code_1"));
        mongoTemplate.indexOps("orders").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("customer.user_code", Sort.Direction.ASC)
                .on("order_date", Sort.Direction.DESC)
                .named("customer.user_code_1_order_date_-1"));
        mongoTemplate.indexOps("reviews").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("review_code", Sort.Direction.ASC)
                .unique().named("review_code_1"));
        mongoTemplate.indexOps("reviews").ensureIndex(
            new org.springframework.data.mongodb.core.index.CompoundIndexDefinition(
                new org.bson.Document("user_code", 1).append("toy_code", 1))
                .unique().named("user_toy_unique"));
        mongoTemplate.indexOps("reviews").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("toy_code", Sort.Direction.ASC)
                .on("created_at", Sort.Direction.DESC)
                .named("toy_code_1_created_at_-1"));
        mongoTemplate.indexOps("inventory_logs").ensureIndex(
            new org.springframework.data.mongodb.core.index.Index()
                .on("log_code", Sort.Direction.ASC)
                .unique().named("log_code_1"));
    }

    private <T> void saveMissing(MongoRepository<T, String> repository, List<T> samples,
                                 Function<T, String> businessKey) {
        Set<String> existingKeys = repository.findAll().stream()
            .map(businessKey)
            .collect(Collectors.toSet());
        List<T> missing = samples.stream()
            .filter(sample -> !existingKeys.contains(businessKey.apply(sample)))
            .toList();
        if (!missing.isEmpty()) {
            repository.saveAll(missing);
        }
    }

    /** Băm BCrypt các mật khẩu chưa được mã hóa. */
    private void hashPasswords() {
        userRepository.findAll().forEach(user -> {
            String pwd = user.getPassword();
            if (pwd != null && !pwd.startsWith("$2")) {
                user.setPassword(passwordEncoder.encode(pwd));
                userRepository.save(user);
                log.info("[MongoDB] Đã băm mật khẩu BCrypt cho: {}", user.getUsername());
            }
        });
    }

    private void seedCategories() {
        saveMissing(categoryRepository, List.of(
            Category.builder().categoryCode("CAT01").name("Đồ chơi Lắp ráp & Lego")
                .slug("do-choi-lap-rap-lego").parentCode(null)
                .childCategories(List.of("CAT01_01", "CAT01_02"))
                .description("Các bộ xếp hình khối giúp phát triển tư duy không gian.")
                .recommendedAge("6+ tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT02").name("Đồ chơi Giáo dục & STEM")
                .slug("do-choi-giao-duc-stem").parentCode(null).childCategories(List.of())
                .description("Đồ chơi khoa học, lắp ráp robot, kính hiển vi và thí nghiệm.")
                .recommendedAge("6-15 tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT03").name("Mô hình Nhân vật & Gundam")
                .slug("mo-hinh-nhan-vat").parentCode(null).childCategories(List.of())
                .description("Mô hình Gundam, Siêu anh hùng có khớp cử động linh hoạt.")
                .recommendedAge("8+ tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT04").name("Búp bê & Đồ chơi Nhập vai")
                .slug("bup-be-nhap-vai").parentCode(null).childCategories(List.of())
                .description("Búp bê thời trang, nhà bếp mini, bộ đồ chơi bác sĩ cho bé.")
                .recommendedAge("3-10 tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT05").name("Xe & Đồ chơi Điều khiển từ xa")
                .slug("do-choi-dieu-khien-tu-xa").parentCode(null).childCategories(List.of())
                .description("Xe đua địa hình RC, ô tô điều khiển từ xa sóng 2.4GHz.")
                .recommendedAge("6+ tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT01_01").name("Lego City Thành Phố")
                .slug("lego-city").parentCode("CAT01").childCategories(List.of())
                .description("Chủ đề trạm cảnh sát, cứu hỏa, thành phố.")
                .recommendedAge("6-12 tuổi").isActive(true).build(),
            Category.builder().categoryCode("CAT01_02").name("Lego Technic Siêu Xe")
                .slug("lego-technic").parentCode("CAT01").childCategories(List.of())
                .description("Mô hình siêu xe lắp ráp cơ khí chính xác.")
                .recommendedAge("10+ tuổi").isActive(true).build()
        ), Category::getCategoryCode);
        log.info("[MongoDB] Đã seed categories: 7 bản ghi");
    }

    private void seedBrands() {
        saveMissing(brandRepository, List.of(
            Brand.builder().brandCode("BRD01").name("LEGO").originCountry("Đan Mạch").isActive(true).build(),
            Brand.builder().brandCode("BRD02").name("SmartKids STEM").originCountry("Nhật Bản").isActive(true).build(),
            Brand.builder().brandCode("BRD03").name("Bandai Namco").originCountry("Nhật Bản").isActive(true).build(),
            Brand.builder().brandCode("BRD04").name("Mattel Barbie").originCountry("Mỹ").isActive(true).build(),
            Brand.builder().brandCode("BRD05").name("Rastar RC").originCountry("Đức").isActive(true).build(),
            Brand.builder().brandCode("BRD06").name("MotherGarden").originCountry("Hàn Quốc").isActive(true).build()
        ), Brand::getBrandCode);
        log.info("[MongoDB] Đã seed brands: 6 bản ghi");
    }

    private void seedUsers() {
        saveMissing(userRepository, List.of(
            User.builder().userCode("USR001").username("admin").password("123")
                .fullName("Nguyễn Quản Trị").gender("Nam").birthYear(1998)
                .email("admin@toystore.vn").phone("0901234567").role("ADMIN")
                .address(new Address("140 Lê Trọng Tấn", "Phường Tây Thạnh", "Quận Tân Phú", "TP.HCM"))
                .wishlist(List.of("TOY001", "TOY004"))
                .createdAt(parseDate("2025-01-10")).status("ACTIVE").build(),
            User.builder().userCode("USR002").username("nhanvien").password("123")
                .fullName("Trần Thị Thu Ngân").gender("Nữ").birthYear(2001)
                .email("thungan@toystore.vn").phone("0902345678").role("STAFF")
                .address(new Address("45 Nguyễn Sơn", "Phường Phú Thạnh", "Quận Tân Phú", "TP.HCM"))
                .wishlist(List.of())
                .createdAt(parseDate("2025-02-01")).status("ACTIVE").build(),
            User.builder().userCode("KH001").username("tranminhtuan").password("123")
                .fullName("Trần Minh Tuấn").gender("Nam").birthYear(1992)
                .email("tuan.tran@gmail.com").phone("0911222333").role("CUSTOMER")
                .address(new Address("215 Điện Biên Phủ", "Phường 15", "Quận Bình Thạnh", "TP.HCM"))
                .wishlist(List.of("TOY001", "TOY002", "TOY006"))
                .createdAt(parseDate("2025-02-15")).status("ACTIVE").build(),
            User.builder().userCode("KH002").username("lethilan").password("123")
                .fullName("Lê Thị Lan").gender("Nữ").birthYear(1995)
                .email("lan.le95@gmail.com").phone("0988777666").role("CUSTOMER")
                .address(new Address("88 Cộng Hòa", "Phường 4", "Quận Tân Bình", "TP.HCM"))
                .wishlist(List.of("TOY005", "TOY008"))
                .createdAt(parseDate("2025-03-01")).status("ACTIVE").build(),
            User.builder().userCode("KH003").username("phamquocbao").password("123")
                .fullName("Phạm Quốc Bảo").gender("Nam").birthYear(1989)
                .email("baopham.hn@gmail.com").phone("0933444555").role("CUSTOMER")
                .address(new Address("120 Cầu Giấy", "Phường Quan Hoa", "Quận Cầu Giấy", "Hà Nội"))
                .wishlist(List.of("TOY003", "TOY007"))
                .createdAt(parseDate("2025-03-12")).status("ACTIVE").build(),
            User.builder().userCode("KH004").username("dothanhbinh").password("123")
                .fullName("Đỗ Thanh Bình").gender("Nữ").birthYear(1997)
                .email("binh.do@gmail.com").phone("0977888999").role("CUSTOMER")
                .address(new Address("56 Nguyễn Văn Linh", "Phường Nam Dương", "Quận Hải Châu", "Đà Nẵng"))
                .wishlist(List.of("TOY005"))
                .createdAt(parseDate("2025-04-05")).status("ACTIVE").build()
        ), User::getUserCode);
        log.info("[MongoDB] Đã seed users: 6 bản ghi");
    }

    private void seedWallets() {
        saveMissing(walletRepository, List.of(
            Wallet.builder().walletCode("WAL_KH001").userCode("KH001").balance(3500000L).status("ACTIVE").updatedAt(parseDate("2025-08-18")).build(),
            Wallet.builder().walletCode("WAL_KH002").userCode("KH002").balance(2500000L).status("ACTIVE").updatedAt(parseDate("2025-08-10")).build(),
            Wallet.builder().walletCode("WAL_KH003").userCode("KH003").balance(1200000L).status("ACTIVE").updatedAt(parseDate("2025-08-05")).build(),
            Wallet.builder().walletCode("WAL_KH004").userCode("KH004").balance(500000L).status("ACTIVE").updatedAt(parseDate("2025-08-12")).build()
        ), Wallet::getWalletCode);
        log.info("[MongoDB] Đã seed wallets: 4 bản ghi");
    }

    private void seedWalletTransactions() {
        saveMissing(walletTransactionRepository, List.of(
            WalletTransaction.builder().txnCode("WTXN_001").walletCode("WAL_KH001").userCode("KH001")
                .type("TOP_UP").amount(6029000L).balanceBefore(0L).balanceAfter(6029000L)
                .note("Khách tự nạp tiền vào ví trên hệ thống").createdAt(parseDate("2025-06-01")).build(),
            WalletTransaction.builder().txnCode("WTXN_002").walletCode("WAL_KH001").userCode("KH001")
                .type("PAYMENT").amount(-2529000L).balanceBefore(6029000L).balanceAfter(3500000L)
                .orderCode("HD001").note("Thanh toán đơn hàng #HD001 bằng Ví tiền").createdAt(parseDate("2025-06-01")).build(),
            WalletTransaction.builder().txnCode("WTXN_003").walletCode("WAL_KH002").userCode("KH002")
                .type("TOP_UP").method("VNPAY_SANDBOX").vnpTxnNo("14520918")
                .amount(2500000L).balanceBefore(0L).balanceAfter(2500000L)
                .note("Nạp tiền vào ví qua cổng VNPay Sandbox").createdAt(parseDate("2025-06-10")).build(),
            WalletTransaction.builder().txnCode("WTXN_004").walletCode("WAL_KH003").userCode("KH003")
                .type("TOP_UP").amount(3159000L).balanceBefore(0L).balanceAfter(3159000L)
                .note("Khách tự nạp tiền vào ví trên hệ thống").createdAt(parseDate("2025-07-18")).build(),
            WalletTransaction.builder().txnCode("WTXN_005").walletCode("WAL_KH003").userCode("KH003")
                .type("PAYMENT").amount(-1959000L).balanceBefore(3159000L).balanceAfter(1200000L)
                .orderCode("HD004").note("Thanh toán đơn hàng #HD004 bằng Ví tiền").createdAt(parseDate("2025-07-18")).build(),
            WalletTransaction.builder().txnCode("WTXN_006").walletCode("WAL_KH004").userCode("KH004")
                .type("TOP_UP").amount(500000L).balanceBefore(0L).balanceAfter(500000L)
                .note("Khách tự nạp tiền vào ví trên hệ thống").createdAt(parseDate("2025-08-12")).build()
        ), WalletTransaction::getTxnCode);
        log.info("[MongoDB] Đã seed wallet_transactions: 6 bản ghi");
    }

    private void seedToys() {
        saveMissing(toyRepository, List.of(
            Toy.builder().toyCode("TOY001").slug("bo-lego-city-tram-canh-sat-tuan-tra")
                .name("Bộ Lego City Trạm Cảnh Sát Tuần Tra")
                .description("Bộ đồ chơi lắp ráp Lego City chính hãng giúp bé hóa thân thành chiến sĩ cảnh sát bảo vệ thành phố.")
                .basePrice(1250000L).discountPercent(10).salePrice(1125000L)
                .stockQuantity(35).soldCount(48)
                .category(new CategoryRef("CAT01_01", "Lego City Thành Phố"))
                .brand(new BrandRef("BRD01", "LEGO", "Đan Mạch"))
                .specs(new ToySpecs("6-12 tuổi", 6, "Nhựa ABS nguyên sinh an toàn", 668, 1150, false))
                .tags(List.of("Lego", "Cảnh sát", "Lắp ráp", "Bán chạy", "Bé trai"))
                .images(List.of(
                    "/images/toys/toy001-1.jpg",
                    "/images/toys/toy001-2.jpg",
                    "/images/toys/toy001-3.jpg",
                    "/images/toys/toy001-4.jpg"
                ))
                .ratingSummary(new RatingSummary(4.5, 2))
                .searchText("bo lego city tram canh sat tuan tra")
                .createdAt(parseDate("2025-01-15")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY002").slug("lego-technic-sieu-xe-dua-ferrari-daytona")
                .name("Lego Technic Siêu Xe Đua Ferrari Daytona")
                .description("Mô hình siêu xe tỷ lệ 1:8 với động cơ V12 chuyển động chân thực.")
                .basePrice(2450000L).discountPercent(15).salePrice(2082500L)
                .stockQuantity(12).soldCount(25)
                .category(new CategoryRef("CAT01_02", "Lego Technic Siêu Xe"))
                .brand(new BrandRef("BRD01", "LEGO", "Đan Mạch"))
                .specs(new ToySpecs("12+ tuổi", 12, "Nhựa ABS cao cấp", 1432, 2100, false))
                .tags(List.of("Lego", "Technic", "Siêu xe", "Sưu tầm"))
                .images(List.of(
                    "/images/toys/toy002-1.jpg",
                    "/images/toys/toy002-2.jpg",
                    "/images/toys/toy002-3.jpg"
                ))
                .ratingSummary(new RatingSummary(5.0, 1))
                .searchText("lego technic sieu xe dua ferrari daytona")
                .createdAt(parseDate("2025-01-20")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY003").slug("bo-robot-lap-trinh-stem-solar-12-trong-1")
                .name("Bộ Robot Lập Trình STEM Solar 12 Trong 1")
                .description("Lắp ráp 12 kiểu robot tự di chuyển dưới ánh nắng mặt trời không cần pin.")
                .basePrice(420000L).discountPercent(5).salePrice(399000L)
                .stockQuantity(50).soldCount(62)
                .category(new CategoryRef("CAT02", "Đồ chơi Giáo dục & STEM"))
                .brand(new BrandRef("BRD02", "SmartKids STEM", "Nhật Bản"))
                .specs(new ToySpecs("8-14 tuổi", 8, "Nhựa ABS + Pin năng lượng mặt trời", 190, 600, false))
                .tags(List.of("STEM", "Robot", "Năng lượng mặt trời", "Khoa học", "Bán chạy"))
                .images(List.of(
                    "/images/toys/toy003-1.jpg",
                    "/images/toys/toy003-2.jpg",
                    "/images/toys/toy003-3.jpg",
                    "/images/toys/toy003-4.jpg"
                ))
                .ratingSummary(new RatingSummary(5.0, 1))
                .searchText("bo robot lap trinh stem solar 12 trong 1")
                .createdAt(parseDate("2025-02-01")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY004").slug("mo-hinh-gundam-astray-red-frame-rg")
                .name("Mô Hình Gundam Astray Red Frame RG 1/144")
                .description("Sản phẩm Bandai chính hãng Nhật Bản, lắp ráp khớp linh hoạt kèm thanh kiếm Katana.")
                .basePrice(780000L).discountPercent(0).salePrice(780000L)
                .stockQuantity(18).soldCount(34)
                .category(new CategoryRef("CAT03", "Mô hình Nhân vật & Gundam"))
                .brand(new BrandRef("BRD03", "Bandai Namco", "Nhật Bản"))
                .specs(new ToySpecs("10+ tuổi", 10, "Nhựa PS, PE, PP", 310, 520, false))
                .tags(List.of("Gundam", "Bandai", "Mô hình", "Anime"))
                .images(List.of(
                    "/images/toys/toy004-1.jpg",
                    "/images/toys/toy004-2.jpg",
                    "/images/toys/toy004-3.jpg",
                    "/images/toys/toy004-4.jpg",
                    "/images/toys/toy004-5.jpg"
                ))
                .ratingSummary(new RatingSummary(0.0, 0)) // Chưa có đánh giá
                .searchText("mo hinh gundam astray red frame rg")
                .createdAt(parseDate("2025-02-10")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY005").slug("ngoi-nha-bup-be-barbie-dreamhouse-3-tang")
                .name("Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng")
                .description("Biệt thự búp bê 3 tầng kèm thang máy, cầu trượt và hiệu ứng đèn nhạc vui nhộn.")
                .basePrice(1650000L).discountPercent(10).salePrice(1485000L)
                .stockQuantity(22).soldCount(39)
                .category(new CategoryRef("CAT04", "Búp bê & Đồ chơi Nhập vai"))
                .brand(new BrandRef("BRD04", "Mattel Barbie", "Mỹ"))
                .specs(new ToySpecs("3-10 tuổi", 3, "Nhựa nguyên sinh & Vải", 75, 3200, true))
                .tags(List.of("Búp bê", "Barbie", "Nhập vai", "Bé gái", "Bán chạy"))
                .images(List.of(
                    "/images/toys/toy005-1.jpg",
                    "/images/toys/toy005-2.jpg",
                    "/images/toys/toy005-3.jpg",
                    "/images/toys/toy005-4.jpg"
                ))
                .ratingSummary(new RatingSummary(5.0, 1))
                .searchText("ngoi nha bup be barbie dreamhouse 3 tang")
                .createdAt(parseDate("2025-02-18")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY006").slug("xe-dua-dia-hinh-dieu-khien-rc-rock-crawler-4wd")
                .name("Xe Đua Địa Hình Điều Khiển Từ Xa RC 4WD")
                .description("Xe địa hình 2 cầu 4WD vỏ hợp kim, giảm xóc lò xo leo dốc mạnh mẽ.")
                .basePrice(690000L).discountPercent(5).salePrice(655500L)
                .stockQuantity(28).soldCount(41)
                .category(new CategoryRef("CAT05", "Xe & Đồ chơi Điều khiển từ xa"))
                .brand(new BrandRef("BRD05", "Rastar RC", "Đức"))
                .specs(new ToySpecs("6-14 tuổi", 6, "Hợp kim nhôm & Nhựa chống va đập", 1, 1450, true))
                .tags(List.of("Xe điều khiển", "RC", "Địa hình", "Bé trai"))
                .images(List.of(
                    "/images/toys/toy006-1.jpg",
                    "/images/toys/toy006-2.jpg",
                    "/images/toys/toy006-3.jpg",
                    "/images/toys/toy006-4.jpg",
                    "/images/toys/toy006-5.jpg"
                ))
                .ratingSummary(new RatingSummary(0.0, 0)) // Chưa có đánh giá
                .searchText("xe dua dia hinh dieu khien tu xa rc 4wd")
                .createdAt(parseDate("2025-03-01")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY007").slug("bo-thi-nghiem-kinh-hien-vi-quang-hoc-1200x")
                .name("Bộ Thí Nghiệm Kính Hiển Vi Quang Học 1200X")
                .description("Độ phóng đại 1200X kèm đèn LED soi mẫu và hộp tiêu bản sinh học cho bé.")
                .basePrice(550000L).discountPercent(0).salePrice(550000L)
                .stockQuantity(8).soldCount(29)
                .category(new CategoryRef("CAT02", "Đồ chơi Giáo dục & STEM"))
                .brand(new BrandRef("BRD02", "SmartKids STEM", "Nhật Bản"))
                .specs(new ToySpecs("7-15 tuổi", 7, "Thấu kính quang học & Hợp kim", 28, 950, true))
                .tags(List.of("STEM", "Kính hiển vi", "Khoa học", "Giáo dục"))
                .images(List.of(
                    "/images/toys/toy007-1.jpg",
                    "/images/toys/toy007-2.jpg",
                    "/images/toys/toy007-3.jpg",
                    "/images/toys/toy007-4.jpg"
                ))
                .ratingSummary(new RatingSummary(0.0, 0)) // Chưa có đánh giá
                .searchText("bo thi nghiem kinh hien vi quang hoc 1200x")
                .createdAt(parseDate("2025-03-10")).status("AVAILABLE").build(),

            Toy.builder().toyCode("TOY008").slug("bo-do-choi-bac-si-nhi-vali-keo-35-chi-tiet")
                .name("Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết")
                .description("Ống nghe có đèn nhịp tim giúp bé nhập vai bác sĩ khám bệnh đầy hào hứng.")
                .basePrice(360000L).discountPercent(0).salePrice(360000L)
                .stockQuantity(45).soldCount(53)
                .category(new CategoryRef("CAT04", "Búp bê & Đồ chơi Nhập vai"))
                .brand(new BrandRef("BRD06", "MotherGarden", "Hàn Quốc"))
                .specs(new ToySpecs("3-8 tuổi", 3, "Nhựa PP nguyên sinh an toàn", 35, 880, true))
                .tags(List.of("Nhập vai", "Bác sĩ", "Bé gái", "Bé trai", "Mầm non"))
                .images(List.of(
                    "/images/toys/toy008-1.jpg",
                    "/images/toys/toy008-2.jpg",
                    "/images/toys/toy008-3.jpg",
                    "/images/toys/toy008-4.jpg"
                ))
                .ratingSummary(new RatingSummary(0.0, 0)) // Chưa có đánh giá
                .searchText("bo do choi bac si nhi vali keo 35 chi tiet")
                .createdAt(parseDate("2025-03-20")).status("AVAILABLE").build()
        ), Toy::getToyCode);
        log.info("[MongoDB] Đã seed toys: 8 bản ghi");
    }

    private void seedCarts() {
        saveMissing(cartRepository, List.of(
            Cart.builder().cartId("CART_KH001").userCode("KH001")
                .items(List.of(
                    new CartItem("TOY002", "Lego Technic Siêu Xe Đua Ferrari Daytona",
                        "/images/toys/toy002-1.jpg", 2082500L, 1, 2082500L),
                    new CartItem("TOY004", "Mô Hình Gundam Astray Red Frame RG 1/144",
                        "/images/toys/toy004-1.jpg", 780000L, 1, 780000L)
                ))
                .updatedAt(parseDate("2025-08-18")).build(),
            Cart.builder().cartId("CART_KH002").userCode("KH002")
                .items(List.of(
                    new CartItem("TOY005", "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
                        "/images/toys/toy005-1.jpg", 1485000L, 1, 1485000L)
                ))
                .updatedAt(parseDate("2025-08-18")).build()
        ), Cart::getCartId);
        log.info("[MongoDB] Đã seed carts: 2 bản ghi");
    }

    private void seedVouchers() {
        saveMissing(voucherRepository, List.of(
            Voucher.builder().voucherCode("THIEUNHI16")
                .title("Giảm ngay 150.000đ cho đơn từ 1.000.000đ")
                .discountType("FIXED").discountValue(150000L).minOrderValue(1000000L)
                .usageLimit(100).usedCount(24).endDate(parseDate("2027-12-31")).isActive(true).build(),
            Voucher.builder().voucherCode("GIAM50K")
                .title("Giảm ngay 50.000đ cho đơn từ 400.000đ")
                .discountType("FIXED").discountValue(50000L).minOrderValue(400000L)
                .usageLimit(200).usedCount(45).endDate(parseDate("2027-12-31")).isActive(true).build()
        ), Voucher::getVoucherCode);
        log.info("[MongoDB] Đã seed vouchers: 2 bản ghi");
    }

    private void seedOrders() {
        saveMissing(orderRepository, List.of(
            // HD001 – KH001, WALLET, COMPLETED
            Order.builder().orderCode("HD001").orderDate(parseDate("2025-06-01")).status("COMPLETED")
                .customer(new CustomerSnapshot("KH001", "Trần Minh Tuấn", "0911222333", "TP.HCM",
                    "215 Điện Biên Phủ, Phường 15, Quận Bình Thạnh, TP.HCM"))
                .items(List.of(
                    new OrderItem("TOY001", "Bộ Lego City Trạm Cảnh Sát Tuần Tra", 2, 1125000L, 2250000L),
                    new OrderItem("TOY003", "Bộ Robot Lập Trình STEM Solar 12 Trong 1", 1, 399000L, 399000L)
                ))
                .itemsSubtotal(2649000L).shippingFee(30000L).voucherCode("THIEUNHI16")
                .discountAmount(150000L).totalAmount(2529000L)
                .paymentMethod("WALLET").paymentStatus("PAID")
                .note("Gói quà sinh nhật giúp mình").build(),

            // HD002 – KH002, COD, COMPLETED
            Order.builder().orderCode("HD002").orderDate(parseDate("2025-06-12")).status("COMPLETED")
                .customer(new CustomerSnapshot("KH002", "Lê Thị Lan", "0988777666", "TP.HCM",
                    "88 Cộng Hòa, Phường 4, Quận Tân Bình, TP.HCM"))
                .items(List.of(
                    new OrderItem("TOY005", "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng", 1, 1485000L, 1485000L),
                    new OrderItem("TOY008", "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết", 2, 360000L, 720000L)
                ))
                .itemsSubtotal(2205000L).shippingFee(25000L).voucherCode("THIEUNHI16")
                .discountAmount(150000L).totalAmount(2080000L)
                .paymentMethod("COD").paymentStatus("PAID")
                .note("Gọi trước khi giao").build(),

            // HD003 – KH001, VNPAY, COMPLETED
            Order.builder().orderCode("HD003").orderDate(parseDate("2025-07-05")).status("COMPLETED")
                .customer(new CustomerSnapshot("KH001", "Trần Minh Tuấn", "0911222333", "TP.HCM",
                    "215 Điện Biên Phủ, Phường 15, Quận Bình Thạnh, TP.HCM"))
                .items(List.of(
                    new OrderItem("TOY002", "Lego Technic Siêu Xe Đua Ferrari Daytona", 1, 2082500L, 2082500L),
                    new OrderItem("TOY006", "Xe Đua Địa Hình Điều Khiển Từ Xa RC 4WD", 1, 655500L, 655500L)
                ))
                .itemsSubtotal(2738000L).shippingFee(0L).voucherCode(null)
                .discountAmount(0L).totalAmount(2738000L)
                .paymentMethod("VNPAY").vnpTxnNo("14588901").paymentStatus("PAID")
                .note("Thanh toán trực tiếp qua VNPay Sandbox").build(),

            // HD004 – KH003, WALLET, COMPLETED
            Order.builder().orderCode("HD004").orderDate(parseDate("2025-07-18")).status("COMPLETED")
                .customer(new CustomerSnapshot("KH003", "Phạm Quốc Bảo", "0933444555", "Hà Nội",
                    "120 Cầu Giấy, Phường Quan Hoa, Quận Cầu Giấy, Hà Nội"))
                .items(List.of(
                    new OrderItem("TOY004", "Mô Hình Gundam Astray Red Frame RG 1/144", 2, 780000L, 1560000L),
                    new OrderItem("TOY003", "Bộ Robot Lập Trình STEM Solar 12 Trong 1", 1, 399000L, 399000L)
                ))
                .itemsSubtotal(1959000L).shippingFee(0L).voucherCode(null)
                .discountAmount(0L).totalAmount(1959000L)
                .paymentMethod("WALLET").paymentStatus("PAID")
                .note("Giao ngoài giờ hành chính").build(),

            // HD005 – KH002, COD (đã sửa từ WALLET), COMPLETED
            Order.builder().orderCode("HD005").orderDate(parseDate("2025-07-25")).status("COMPLETED")
                .customer(new CustomerSnapshot("KH002", "Lê Thị Lan", "0988777666", "TP.HCM",
                    "88 Cộng Hòa, Phường 4, Quận Tân Bình, TP.HCM"))
                .items(List.of(
                    new OrderItem("TOY007", "Bộ Thí Nghiệm Kính Hiển Vi Quang Học 1200X", 1, 550000L, 550000L),
                    new OrderItem("TOY001", "Bộ Lego City Trạm Cảnh Sát Tuần Tra", 1, 1125000L, 1125000L)
                ))
                .itemsSubtotal(1675000L).shippingFee(0L).voucherCode("GIAM50K")
                .discountAmount(50000L).totalAmount(1625000L)
                .paymentMethod("COD").paymentStatus("PAID") // Sửa từ WALLET: không có wallet_transaction tương ứng
                .note("").build(),

            // HD006 – KH004, COD, SHIPPING
            Order.builder().orderCode("HD006").orderDate(parseDate("2025-08-16")).status("SHIPPING")
                .customer(new CustomerSnapshot("KH004", "Đỗ Thanh Bình", "0977888999", "Đà Nẵng",
                    "56 Nguyễn Văn Linh, Phường Nam Dương, Quận Hải Châu, Đà Nẵng"))
                .items(List.of(
                    new OrderItem("TOY005", "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng", 1, 1485000L, 1485000L),
                    new OrderItem("TOY008", "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết", 1, 360000L, 360000L)
                ))
                .itemsSubtotal(1845000L).shippingFee(30000L).voucherCode(null)
                .discountAmount(0L).totalAmount(1875000L)
                .paymentMethod("COD").paymentStatus("UNPAID")
                .note("Hàng dễ vỡ xin nhẹ tay").build()
        ), Order::getOrderCode);
        log.info("[MongoDB] Đã seed orders: 6 bản ghi");
    }

    private void seedReviews() {
        saveMissing(reviewRepository, List.of(
            Review.builder().reviewCode("REV001").toyCode("TOY001").orderCode("HD001")
                .userCode("KH001").fullName("Trần Minh Tuấn").rating(5)
                .comment("Nhựa Lego chính hãng rất sắc nét, bé nhà mình lắp suốt cuối tuần!")
                .status("VISIBLE").createdAt(parseDate("2025-06-05")).build(),
            Review.builder().reviewCode("REV002").toyCode("TOY001").orderCode("HD005")
                .userCode("KH002").fullName("Lê Thị Lan").rating(4)
                .comment("Đóng gói kỹ, sách hướng dẫn trực quan dễ hiểu.")
                .status("VISIBLE").createdAt(parseDate("2025-07-28")).build(),
            Review.builder().reviewCode("REV003").toyCode("TOY002").orderCode("HD003")
                .userCode("KH001").fullName("Trần Minh Tuấn").rating(5)
                .comment("Bộ hộp số và động cơ V12 chuyển động cực kỳ chân thực.")
                .status("VISIBLE").createdAt(parseDate("2025-07-08")).build(),
            Review.builder().reviewCode("REV004").toyCode("TOY003").orderCode("HD004")
                .userCode("KH003").fullName("Phạm Quốc Bảo").rating(5)
                .comment("Giúp con hiểu nguyên lý quang năng chuyển thành cơ năng rất hay.")
                .status("VISIBLE").createdAt(parseDate("2025-07-22")).build(),
            Review.builder().reviewCode("REV005").toyCode("TOY005").orderCode("HD002")
                .userCode("KH002").fullName("Lê Thị Lan").rating(5)
                .comment("Con gái mình mê tít, có cả đèn và âm thanh ở phòng bếp.")
                .status("VISIBLE").createdAt(parseDate("2025-06-16")).build()
        ), Review::getReviewCode);
        log.info("[MongoDB] Đã seed reviews: 5 bản ghi");
    }

    private void seedInventoryLogs() {
        saveMissing(inventoryLogRepository, List.of(
            InventoryLog.builder().logCode("PN001").actionType("IMPORT").createdBy("USR001")
                .supplierName("Công ty Phân phối Đồ chơi Việt Tinh Anh")
                .items(List.of(
                    new InventoryLogItem("TOY001", 40, 820000L),
                    new InventoryLogItem("TOY002", 20, 1650000L)
                ))
                .note("Nhập lô hàng Lego chính hãng đợt 1").createdAt(parseDate("2025-05-01")).build(),
            InventoryLog.builder().logCode("PN002").actionType("IMPORT").createdBy("USR002")
                .supplierName("Nhà phân phối SmartKids & Bandai Việt Nam")
                .items(List.of(
                    new InventoryLogItem("TOY003", 50, 250000L),
                    new InventoryLogItem("TOY004", 20, 520000L)
                ))
                .note("Nhập đồ chơi STEM và Gundam mùa hè").createdAt(parseDate("2025-05-15")).build()
        ), InventoryLog::getLogCode);
        log.info("[MongoDB] Đã seed inventory_logs: 2 bản ghi");
    }

    /** Khởi tạo bộ đếm nguyên tử từ cả dữ liệu mẫu lẫn mã đã phát sinh. */
    private void seedCounters() {
        seedCounter("users", Math.max(4, maxSequence(
            userRepository.findAll().stream().map(User::getUserCode).toList(), "KH")));
        seedCounter("orders", Math.max(6, maxSequence(
            orderRepository.findAll().stream().map(Order::getOrderCode).toList(), "HD")));
        seedCounter("reviews", Math.max(5, maxSequence(
            reviewRepository.findAll().stream().map(Review::getReviewCode).toList(), "REV")));
        seedCounter("inventory_logs", Math.max(2, maxSequence(
            inventoryLogRepository.findAll().stream().map(InventoryLog::getLogCode).toList(), "PN")));
        seedCounter("wallet_transactions", Math.max(6, maxSequence(
            walletTransactionRepository.findAll().stream().map(WalletTransaction::getTxnCode).toList(),
            "WTXN_")));
        seedCounter("toys", Math.max(8, maxSequence(
            toyRepository.findAll().stream().map(Toy::getToyCode).toList(), "TOY")));
        seedCounter("categories", Math.max(4, maxSequence(
            categoryRepository.findAll().stream().map(Category::getCategoryCode).toList(), "CAT")));
        seedCounter("brands", Math.max(6, maxSequence(
            brandRepository.findAll().stream().map(Brand::getBrandCode).toList(), "BRD")));
        log.info("[MongoDB] Đã seed counters");
    }

    private long maxSequence(List<String> codes, String prefix) {
        return codes.stream()
            .filter(Objects::nonNull)
            .filter(code -> code.startsWith(prefix))
            .map(code -> code.substring(prefix.length()))
            .filter(suffix -> suffix.matches("\\d+"))
            .mapToLong(Long::parseLong)
            .max()
            .orElse(0L);
    }

    private void seedCounter(String name, long seq) {
        Query q = new Query(Criteria.where("_id").is(name));
        Update u = new Update().max("seq", seq);
        mongoTemplate.upsert(q, u, Counter.class);
    }

    // ══════════════════════════════════════════════════════════════════
    //  CASSANDRA
    // ══════════════════════════════════════════════════════════════════

    private void seedCassandra() {
        log.info("[Cassandra] Khởi tạo schema...");
        createCassandraKeyspaceAndTables();
        insertCassandraSampleData();
        log.info("[Cassandra] Schema và dữ liệu mẫu đã sẵn sàng");
    }

    private void createCassandraKeyspaceAndTables() {
        // Tạo keyspace (nếu cassandra-init chưa chạy kịp)
        cqlSession.execute(
            "CREATE KEYSPACE IF NOT EXISTS toystore_log " +
            "WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1} " +
            "AND durable_writes = true"
        );

        // Bảng timeline trạng thái đơn hàng
        cqlSession.execute("""
            CREATE TABLE IF NOT EXISTS toystore_log.order_status_history (
                order_code  TEXT,
                changed_at  TIMESTAMP,
                event_id    UUID,
                from_status TEXT,
                to_status   TEXT,
                changed_by  TEXT,
                note        TEXT,
                PRIMARY KEY (order_code, changed_at, event_id)
            ) WITH CLUSTERING ORDER BY (changed_at DESC, event_id ASC)
            """);

        // Bảng hoạt động người dùng theo tháng
        cqlSession.execute("""
            CREATE TABLE IF NOT EXISTS toystore_log.user_activity_by_month (
                user_code   TEXT,
                month       TEXT,
                event_time  TIMESTAMP,
                event_id    UUID,
                action      TEXT,
                target_code TEXT,
                detail      TEXT,
                PRIMARY KEY ((user_code, month), event_time, event_id)
            ) WITH CLUSTERING ORDER BY (event_time DESC, event_id ASC)
            """);

        // Bảng lượt xem sản phẩm theo ngày (có TTL 90 ngày)
        cqlSession.execute("""
            CREATE TABLE IF NOT EXISTS toystore_log.product_views_by_day (
                toy_code  TEXT,
                day       TEXT,
                viewed_at TIMESTAMP,
                event_id  UUID,
                user_code TEXT,
                PRIMARY KEY ((toy_code, day), viewed_at, event_id)
            ) WITH CLUSTERING ORDER BY (viewed_at DESC, event_id ASC)
            AND default_time_to_live = 7776000
            """);

        // Bảng counter lượt xem theo ngày
        cqlSession.execute("""
            CREATE TABLE IF NOT EXISTS toystore_log.view_counts_by_day (
                day        TEXT,
                toy_code   TEXT,
                view_count COUNTER,
                PRIMARY KEY (day, toy_code)
            )
            """);

        // Bảng nhật ký tìm kiếm theo ngày (TTL 30 ngày)
        cqlSession.execute("""
            CREATE TABLE IF NOT EXISTS toystore_log.search_logs_by_day (
                day          TEXT,
                searched_at  TIMESTAMP,
                event_id     UUID,
                keyword      TEXT,
                user_code    TEXT,
                result_count INT,
                PRIMARY KEY (day, searched_at, event_id)
            ) WITH CLUSTERING ORDER BY (searched_at DESC, event_id ASC)
            AND default_time_to_live = 2592000
            """);

        log.info("[Cassandra] Đã tạo 5 bảng trong keyspace toystore_log");
    }

    /** Chèn timeline mẫu cho HD001–HD006 */
    private void insertCassandraSampleData() {
        // Event ID ổn định kết hợp IF NOT EXISTS giữ nguyên sự kiện đã tồn tại.
        String[][] completedOrders = {
            {"HD001", "2025-06-01", "USR001"},
            {"HD002", "2025-06-12", "USR001"},
            {"HD003", "2025-07-05", "USR002"},
            {"HD004", "2025-07-18", "USR001"},
            {"HD005", "2025-07-25", "USR001"}
        };
        for (String[] o : completedOrders) {
            insertOrderStatusHistory(o[0], o[1], o[2], "PENDING", "CONFIRMED", 1);
            insertOrderStatusHistory(o[0], o[1], o[2], "CONFIRMED", "SHIPPING", 3);
            insertOrderStatusHistory(o[0], o[1], o[2], "SHIPPING", "COMPLETED", 7);
        }

        // Timeline HD006: PENDING → CONFIRMED → SHIPPING (đang giao)
        insertOrderStatusHistory("HD006", "2025-08-16", "USR002", "PENDING", "CONFIRMED", 1);
        insertOrderStatusHistory("HD006", "2025-08-16", "USR002", "CONFIRMED", "SHIPPING", 2);

        log.info("[Cassandra] Timeline HD001-HD006 đã sẵn sàng");
    }

    private void insertOrderStatusHistory(String orderCode, String baseDateStr,
                                          String changedBy, String fromStatus, String toStatus,
                                          int daysOffset) {
        java.time.Instant changedAt = java.time.LocalDate.parse(baseDateStr)
            .plusDays(daysOffset)
            .atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .toInstant();
        UUID eventId = UUID.nameUUIDFromBytes(
            (orderCode + ":" + fromStatus + ":" + toStatus).getBytes(StandardCharsets.UTF_8));

        cqlSession.execute(
            "INSERT INTO toystore_log.order_status_history " +
            "(order_code, changed_at, event_id, from_status, to_status, changed_by, note) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?) IF NOT EXISTS",
            orderCode, changedAt, eventId,
            fromStatus, toStatus, changedBy,
            fromStatus + " → " + toStatus
        );
    }

    // ══════════════════════════════════════════════════════════════════
    //  NEO4J
    // ══════════════════════════════════════════════════════════════════

    private record BoughtAggregate(int quantity, Date lastAt) {}

    private void seedNeo4jFromMongo() {
        log.info("[Neo4j] Đồng bộ các node và quan hệ mẫu...");
        neo4jClient.query(
            "CREATE CONSTRAINT IF NOT EXISTS FOR (n:Brand) REQUIRE n.brandCode IS UNIQUE").run();
        neo4jClient.query(
            "CREATE CONSTRAINT IF NOT EXISTS FOR (n:Category) REQUIRE n.categoryCode IS UNIQUE").run();
        neo4jClient.query(
            "CREATE CONSTRAINT IF NOT EXISTS FOR (n:Toy) REQUIRE n.toyCode IS UNIQUE").run();
        neo4jClient.query(
            "CREATE CONSTRAINT IF NOT EXISTS FOR (n:Customer) REQUIRE n.userCode IS UNIQUE").run();

        for (Brand brand : brandRepository.findAll()) {
            neo4jClient.query(
                    "MERGE (b:Brand {brandCode: $code}) SET b.name = coalesce(b.name, $name)")
                .bind(brand.getBrandCode()).to("code")
                .bind(brand.getName()).to("name")
                .run();
        }

        for (Category category : categoryRepository.findAll()) {
            neo4jClient.query(
                    "MERGE (c:Category {categoryCode: $code}) " +
                    "SET c.name = coalesce(c.name, $name)")
                .bind(category.getCategoryCode()).to("code")
                .bind(category.getName()).to("name")
                .run();
        }
        for (Category category : categoryRepository.findAll()) {
            if (category.getParentCode() != null) {
                neo4jClient.query("""
                        MATCH (child:Category {categoryCode: $childCode})
                        MATCH (parent:Category {categoryCode: $parentCode})
                        MERGE (child)-[:CHILD_OF]->(parent)
                        """)
                    .bind(category.getCategoryCode()).to("childCode")
                    .bind(category.getParentCode()).to("parentCode")
                    .run();
            }
        }

        for (Toy toy : toyRepository.findAll()) {
            neo4jClient.query(
                    "MERGE (t:Toy {toyCode: $code}) " +
                    "SET t.name = coalesce(t.name, $name), t.slug = coalesce(t.slug, $slug)")
                .bind(toy.getToyCode()).to("code")
                .bind(toy.getName()).to("name")
                .bind(toy.getSlug()).to("slug")
                .run();
            if (toy.getCategory() != null && toy.getBrand() != null) {
                neo4jClient.query("""
                        MATCH (t:Toy {toyCode: $toyCode})
                        MATCH (c:Category {categoryCode: $categoryCode})
                        MATCH (b:Brand {brandCode: $brandCode})
                        MERGE (t)-[:IN_CATEGORY]->(c)
                        MERGE (t)-[:MADE_BY]->(b)
                        """)
                    .bind(toy.getToyCode()).to("toyCode")
                    .bind(toy.getCategory().getCategoryCode()).to("categoryCode")
                    .bind(toy.getBrand().getBrandCode()).to("brandCode")
                    .run();
            }
        }

        List<User> customers = userRepository.findAll().stream()
            .filter(user -> "CUSTOMER".equals(user.getRole()))
            .toList();
        for (User customer : customers) {
            neo4jClient.query("MERGE (:Customer {userCode: $userCode})")
                .bind(customer.getUserCode()).to("userCode")
                .run();
            if (customer.getWishlist() != null) {
                for (String toyCode : customer.getWishlist()) {
                    neo4jClient.query("""
                            MATCH (c:Customer {userCode: $userCode})
                            MATCH (t:Toy {toyCode: $toyCode})
                            MERGE (c)-[:WISHLISTED]->(t)
                            """)
                        .bind(customer.getUserCode()).to("userCode")
                        .bind(toyCode).to("toyCode")
                        .run();
                }
            }
        }

        Map<String, BoughtAggregate> bought = new HashMap<>();
        for (Order order : orderRepository.findAll()) {
            if (!"COMPLETED".equals(order.getStatus()) || order.getCustomer() == null
                    || order.getItems() == null) {
                continue;
            }
            String userCode = order.getCustomer().getUserCode();
            for (OrderItem item : order.getItems()) {
                String key = userCode + ":" + item.getToyCode();
                BoughtAggregate previous = bought.get(key);
                int quantity = (previous == null ? 0 : previous.quantity())
                    + (item.getQuantity() == null ? 0 : item.getQuantity());
                Date lastAt = previous == null || order.getOrderDate().after(previous.lastAt())
                    ? order.getOrderDate()
                    : previous.lastAt();
                bought.put(key, new BoughtAggregate(quantity, lastAt));
            }
        }
        for (Map.Entry<String, BoughtAggregate> entry : bought.entrySet()) {
            String[] codes = entry.getKey().split(":", 2);
            neo4jClient.query("""
                    MATCH (c:Customer {userCode: $userCode})
                    MATCH (t:Toy {toyCode: $toyCode})
                    MERGE (c)-[r:BOUGHT]->(t)
                    SET r.qty = coalesce(r.qty, $quantity),
                        r.lastAt = coalesce(r.lastAt, datetime($lastAt))
                    """)
                .bind(codes[0]).to("userCode")
                .bind(codes[1]).to("toyCode")
                .bind(entry.getValue().quantity()).to("quantity")
                .bind(entry.getValue().lastAt().toInstant().toString()).to("lastAt")
                .run();
        }

        for (Review review : reviewRepository.findAll()) {
            neo4jClient.query("""
                    MATCH (c:Customer {userCode: $userCode})
                    MATCH (t:Toy {toyCode: $toyCode})
                    MERGE (c)-[r:RATED]->(t)
                    SET r.rating = coalesce(r.rating, $rating)
                    """)
                .bind(review.getUserCode()).to("userCode")
                .bind(review.getToyCode()).to("toyCode")
                .bind(review.getRating()).to("rating")
                .run();
        }
        log.info("[Neo4j] Đồng bộ xong: {} khách hàng, {} quan hệ đã mua", customers.size(), bought.size());
    }

    private void seedNeo4jLegacy() {
        if (customerNodeRepository.count() > 0) {
            log.info("[Neo4j] Đã có dữ liệu – bỏ qua seed");
            return;
        }
        log.info("[Neo4j] Bắt đầu seed nodes và relationships...");
        try {
            // Tạo Brand nodes
            Map<String, BrandNode> brandNodes = new HashMap<>();
            List<BrandNode> brands = List.of(
                new BrandNode("BRD01", "LEGO"),
                new BrandNode("BRD02", "SmartKids STEM"),
                new BrandNode("BRD03", "Bandai Namco"),
                new BrandNode("BRD04", "Mattel Barbie"),
                new BrandNode("BRD05", "Rastar RC"),
                new BrandNode("BRD06", "MotherGarden")
            );
            brandNodeRepository.saveAll(brands).forEach(b -> brandNodes.put(b.getBrandCode(), b));

            // Tạo Category nodes (cha trước, con sau)
            Map<String, CategoryNode> catNodes = new HashMap<>();
            CategoryNode cat01 = new CategoryNode("CAT01", "Đồ chơi Lắp ráp & Lego", null);
            CategoryNode cat02 = new CategoryNode("CAT02", "Đồ chơi Giáo dục & STEM", null);
            CategoryNode cat03 = new CategoryNode("CAT03", "Mô hình Nhân vật & Gundam", null);
            CategoryNode cat04 = new CategoryNode("CAT04", "Búp bê & Đồ chơi Nhập vai", null);
            CategoryNode cat05 = new CategoryNode("CAT05", "Xe & Đồ chơi Điều khiển từ xa", null);
            categoryNodeRepository.saveAll(List.of(cat01, cat02, cat03, cat04, cat05))
                .forEach(c -> catNodes.put(c.getCategoryCode(), c));

            CategoryNode cat0101 = new CategoryNode("CAT01_01", "Lego City Thành Phố", catNodes.get("CAT01"));
            CategoryNode cat0102 = new CategoryNode("CAT01_02", "Lego Technic Siêu Xe", catNodes.get("CAT01"));
            categoryNodeRepository.saveAll(List.of(cat0101, cat0102))
                .forEach(c -> catNodes.put(c.getCategoryCode(), c));

            // Tạo Toy nodes với IN_CATEGORY và MADE_BY
            Map<String, ToyNode> toyNodes = new HashMap<>();
            List<ToyNode> toys = List.of(
                new ToyNode("TOY001", "Bộ Lego City Trạm Cảnh Sát Tuần Tra",
                    "bo-lego-city-tram-canh-sat-tuan-tra", catNodes.get("CAT01_01"), brandNodes.get("BRD01")),
                new ToyNode("TOY002", "Lego Technic Siêu Xe Đua Ferrari Daytona",
                    "lego-technic-sieu-xe-dua-ferrari-daytona", catNodes.get("CAT01_02"), brandNodes.get("BRD01")),
                new ToyNode("TOY003", "Bộ Robot Lập Trình STEM Solar 12 Trong 1",
                    "bo-robot-lap-trinh-stem-solar-12-trong-1", catNodes.get("CAT02"), brandNodes.get("BRD02")),
                new ToyNode("TOY004", "Mô Hình Gundam Astray Red Frame RG 1/144",
                    "mo-hinh-gundam-astray-red-frame-rg", catNodes.get("CAT03"), brandNodes.get("BRD03")),
                new ToyNode("TOY005", "Ngôi Nhà Búp Bê Barbie Dreamhouse 3 Tầng",
                    "ngoi-nha-bup-be-barbie-dreamhouse-3-tang", catNodes.get("CAT04"), brandNodes.get("BRD04")),
                new ToyNode("TOY006", "Xe Đua Địa Hình Điều Khiển Từ Xa RC 4WD",
                    "xe-dua-dia-hinh-dieu-khien-rc-rock-crawler-4wd", catNodes.get("CAT05"), brandNodes.get("BRD05")),
                new ToyNode("TOY007", "Bộ Thí Nghiệm Kính Hiển Vi Quang Học 1200X",
                    "bo-thi-nghiem-kinh-hien-vi-quang-hoc-1200x", catNodes.get("CAT02"), brandNodes.get("BRD02")),
                new ToyNode("TOY008", "Bộ Đồ Chơi Bác Sĩ Nhí Vali Kéo 35 Chi Tiết",
                    "bo-do-choi-bac-si-nhi-vali-keo-35-chi-tiet", catNodes.get("CAT04"), brandNodes.get("BRD06"))
            );
            toyNodeRepository.saveAll(toys).forEach(t -> toyNodes.put(t.getToyCode(), t));

            // Tạo Customer nodes với relationships
            // KH001: mua HD001(TOY001x2, TOY003), HD003(TOY002, TOY006) – wishlist TOY001,TOY002,TOY006
            CustomerNode kh001 = CustomerNode.builder().userCode("KH001")
                .boughtToys(List.of(
                    new BoughtRel(null, toyNodes.get("TOY001"), 2, LocalDateTime.of(2025, 6, 1, 9, 15)),
                    new BoughtRel(null, toyNodes.get("TOY003"), 1, LocalDateTime.of(2025, 6, 1, 9, 15)),
                    new BoughtRel(null, toyNodes.get("TOY002"), 1, LocalDateTime.of(2025, 7, 5, 10, 20)),
                    new BoughtRel(null, toyNodes.get("TOY006"), 1, LocalDateTime.of(2025, 7, 5, 10, 20))
                ))
                .wishlistedToys(List.of(toyNodes.get("TOY001"), toyNodes.get("TOY002"), toyNodes.get("TOY006")))
                .ratedToys(List.of(
                    new RatedRel(null, toyNodes.get("TOY001"), 5),
                    new RatedRel(null, toyNodes.get("TOY002"), 5)
                ))
                .viewedToys(List.of()).build();

            // KH002: mua HD002(TOY005, TOY008x2), HD005(TOY007, TOY001) – wishlist TOY005,TOY008
            CustomerNode kh002 = CustomerNode.builder().userCode("KH002")
                .boughtToys(List.of(
                    new BoughtRel(null, toyNodes.get("TOY005"), 1, LocalDateTime.of(2025, 6, 12, 14, 30)),
                    new BoughtRel(null, toyNodes.get("TOY008"), 2, LocalDateTime.of(2025, 6, 12, 14, 30)),
                    new BoughtRel(null, toyNodes.get("TOY007"), 1, LocalDateTime.of(2025, 7, 25, 11, 10)),
                    new BoughtRel(null, toyNodes.get("TOY001"), 1, LocalDateTime.of(2025, 7, 25, 11, 10))
                ))
                .wishlistedToys(List.of(toyNodes.get("TOY005"), toyNodes.get("TOY008")))
                .ratedToys(List.of(
                    new RatedRel(null, toyNodes.get("TOY001"), 4),
                    new RatedRel(null, toyNodes.get("TOY005"), 5)
                ))
                .viewedToys(List.of()).build();

            // KH003: mua HD004(TOY004x2, TOY003) – wishlist TOY003,TOY007
            CustomerNode kh003 = CustomerNode.builder().userCode("KH003")
                .boughtToys(List.of(
                    new BoughtRel(null, toyNodes.get("TOY004"), 2, LocalDateTime.of(2025, 7, 18, 16, 45)),
                    new BoughtRel(null, toyNodes.get("TOY003"), 1, LocalDateTime.of(2025, 7, 18, 16, 45))
                ))
                .wishlistedToys(List.of(toyNodes.get("TOY003"), toyNodes.get("TOY007")))
                .ratedToys(List.of(new RatedRel(null, toyNodes.get("TOY003"), 5)))
                .viewedToys(List.of()).build();

            // KH004: đang ship HD006(TOY005, TOY008) – wishlist TOY005
            CustomerNode kh004 = CustomerNode.builder().userCode("KH004")
                .boughtToys(List.of()) // HD006 chưa COMPLETED
                .wishlistedToys(List.of(toyNodes.get("TOY005")))
                .ratedToys(List.of())
                .viewedToys(List.of()).build();

            customerNodeRepository.saveAll(List.of(kh001, kh002, kh003, kh004));

            log.info("[Neo4j] Seed hoàn tất: {} Brand, {} Category, {} Toy, {} Customer nodes",
                brandNodes.size(), catNodes.size(), toyNodes.size(), 4);
        } catch (Exception e) {
            log.error("[Neo4j] Lỗi khi seed: {}", e.getMessage(), e);
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  REDIS
    // ══════════════════════════════════════════════════════════════════

    private void seedRedis() {
        log.info("[Redis] Seed dữ liệu cache...");
        toyRepository.findAll().forEach(toy ->
            redisTemplate.opsForZSet().addIfAbsent(
                "rank:bestseller",
                toy.getToyCode(),
                toy.getSoldCount() == null ? 0 : toy.getSoldCount()
            ));

        List<Category> categories = categoryRepository.findAll();
        String catJson;
        try {
            catJson = objectMapper.writeValueAsString(categories);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("[Redis] Không thể tuần tự hóa dữ liệu danh mục", e);
        }
        redisTemplate.opsForValue().setIfAbsent(
            "cache:categories", catJson, java.time.Duration.ofHours(24));
        log.info("[Redis] Đã xác nhận rank:bestseller và cache categories");
    }

    // ══════════════════════════════════════════════════════════════════
    //  HELPER
    // ══════════════════════════════════════════════════════════════════

    /** Atomic counter – sinh mã mới (KH005, HD007...) */
    public long nextSequence(String seqName) {
        Query query = new Query(Criteria.where("_id").is(seqName));
        Update update = new Update().inc("seq", 1);
        FindAndModifyOptions options = FindAndModifyOptions.options().returnNew(true).upsert(true);
        Counter counter = mongoTemplate.findAndModify(query, update, options, Counter.class);
        if (counter == null) {
            throw new IllegalStateException("Không thể tăng bộ đếm mã: " + seqName);
        }
        return counter.getSeq();
    }

    private Date parseDate(String dateStr) {
        return Date.from(java.time.LocalDate.parse(dateStr)
            .atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .toInstant());
    }
}
