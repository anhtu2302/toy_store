package com.toystore.service;

import com.toystore.form.BrandAdminForm;
import com.toystore.form.CategoryAdminForm;
import com.toystore.form.InventoryImportForm;
import com.toystore.form.ToyAdminForm;
import com.toystore.form.VoucherAdminForm;
import com.toystore.model.Brand;
import com.toystore.model.Category;
import com.toystore.model.InventoryLog;
import com.toystore.model.Order;
import com.toystore.model.Review;
import com.toystore.model.Toy;
import com.toystore.model.User;
import com.toystore.model.Voucher;
import com.toystore.model.embedded.BrandRef;
import com.toystore.model.embedded.CategoryRef;
import com.toystore.model.embedded.InventoryLogItem;
import com.toystore.model.embedded.RatingSummary;
import com.toystore.model.embedded.ToySpecs;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.InventoryLogRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.VoucherRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AdminService {
    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private final MongoTemplate mongoTemplate;
    private final ToyRepository toyRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final VoucherRepository voucherRepository;
    private final InventoryLogRepository inventoryLogRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final DataSeederService dataSeederService;
    private final ReviewService reviewService;
    private final PasswordEncoder passwordEncoder;
    private final RedisIndexedSessionRepository sessionRepository;
    private final ApplicationEventPublisher eventPublisher;

    public Page<Order> orders(String status, Pageable pageable) {
        Query query = new Query();
        if (status != null && !status.isBlank()) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        query.with(pageable);
        long count = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Order.class);
        return org.springframework.data.support.PageableExecutionUtils.getPage(
            mongoTemplate.find(query, Order.class), pageable, () -> count);
    }

    public Order order(String orderCode) {
        return orderRepository.findByOrderCode(orderCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
    }

    public Page<Toy> toys(Pageable pageable) {
        return toyRepository.findAll(pageable);
    }

    public Toy toy(String toyCode) {
        return toyRepository.findByToyCode(toyCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm."));
    }

    @Transactional
    public Toy saveToy(ToyAdminForm form) {
        Category category = categoryRepository.findByCategoryCode(form.getCategoryCode())
            .filter(item -> Boolean.TRUE.equals(item.getIsActive()))
            .orElseThrow(() -> new IllegalArgumentException("Danh mục không tồn tại hoặc đã ẩn."));
        Brand brand = brandRepository.findByBrandCode(form.getBrandCode())
            .filter(item -> Boolean.TRUE.equals(item.getIsActive()))
            .orElseThrow(() -> new IllegalArgumentException("Thương hiệu không tồn tại hoặc đã ẩn."));
        Toy toy = form.getToyCode() == null || form.getToyCode().isBlank()
            ? new Toy() : toy(form.getToyCode());
        if (toy.getToyCode() == null) {
            toy.setToyCode(String.format(Locale.ROOT, "TOY%03d",
                dataSeederService.nextSequence("toys")));
            toy.setCreatedAt(new Date());
            toy.setSoldCount(0);
            toy.setRatingSummary(new RatingSummary(0.0, 0));
        }
        String slug = form.getSlug() == null || form.getSlug().isBlank()
            ? slugify(form.getName()) : slugify(form.getSlug());
        toyRepository.findBySlug(slug).filter(existing -> !existing.getToyCode().equals(toy.getToyCode()))
            .ifPresent(existing -> { throw new IllegalArgumentException("Đường dẫn sản phẩm đã được sử dụng."); });
        if (form.getDiscountPercent() > 100) {
            throw new IllegalArgumentException("Mức giảm giá không thể vượt quá 100%.");
        }
        toy.setName(form.getName().trim());
        toy.setSlug(slug);
        toy.setDescription(Objects.requireNonNullElse(form.getDescription(), "").trim());
        toy.setBasePrice(form.getBasePrice());
        toy.setDiscountPercent(form.getDiscountPercent());
        toy.setSalePrice(Math.round(form.getBasePrice() * (100L - form.getDiscountPercent()) / 100.0));
        toy.setStockQuantity(form.getStockQuantity());
        toy.setCategory(new CategoryRef(category.getCategoryCode(), category.getName()));
        toy.setBrand(new BrandRef(brand.getBrandCode(), brand.getName(), brand.getOriginCountry()));
        toy.setSpecs(new ToySpecs(form.getAgeRange(), form.getMinAge(), form.getMaterial(), null, null, null));
        toy.setTags(splitValues(form.getTags()));
        toy.setImages(splitValues(form.getImagePath()));
        toy.setSearchText(normalize(String.join(" ", toy.getName(), toy.getTags().toString())));
        toy.setStatus(form.getStatus());
        if (!List.of("AVAILABLE", "HIDDEN").contains(toy.getStatus())) {
            throw new IllegalArgumentException("Trạng thái sản phẩm không hợp lệ.");
        }
        Toy saved = toyRepository.save(toy);
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        return saved;
    }

    @Transactional
    public InventoryLog importInventory(InventoryImportForm form, String userCode) {
        List<InventoryLogItem> items = new ArrayList<>();
        for (InventoryImportForm.InventoryLineForm line : form.getItems()) {
            Toy toy = toyRepository.findByToyCode(line.getToyCode())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm " + line.getToyCode()));
            if (line.getQuantity() > 1_000_000) {
                throw new IllegalArgumentException("Số lượng nhập vượt giới hạn cho phép.");
            }
            items.add(new InventoryLogItem(toy.getToyCode(), line.getQuantity(), line.getImportPrice()));
        }
        InventoryLog log = InventoryLog.builder()
            .logCode(String.format(Locale.ROOT, "PN%03d",
                dataSeederService.nextSequence("inventory_logs")))
            .actionType("IMPORT")
            .createdBy(userCode)
            .supplierName(form.getSupplierName().trim())
            .items(items)
            .note(Objects.requireNonNullElse(form.getNote(), "").trim())
            .createdAt(new Date())
            .build();
        for (InventoryLogItem item : items) {
            mongoTemplate.updateFirst(
                Query.query(Criteria.where("toy_code").is(item.getToyCode())),
                new Update().inc("stock_quantity", item.getQuantityAdded()),
                Toy.class);
        }
        return inventoryLogRepository.save(log);
    }

    @Transactional
    public void setReviewVisibility(String reviewCode, boolean visible) {
        reviewService.setVisibility(reviewCode, visible);
    }

    @Transactional
    public Category saveCategory(CategoryAdminForm form) {
        Category category = form.getCategoryCode() == null || form.getCategoryCode().isBlank()
            ? new Category() : categoryRepository.findByCategoryCode(form.getCategoryCode())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy danh mục."));
        String oldName = category.getName();
        String oldParent = category.getParentCode();
        if (category.getCategoryCode() == null) {
            category.setCategoryCode(String.format(Locale.ROOT, "CAT%02d",
                dataSeederService.nextSequence("categories")));
            category.setChildCategories(new ArrayList<>());
        }
        String parentCode = form.getParentCode() == null || form.getParentCode().isBlank()
            ? null : form.getParentCode().trim();
        if (parentCode != null) {
            if (parentCode.equals(category.getCategoryCode())) {
                throw new IllegalArgumentException("Danh mục không thể là cha của chính nó.");
            }
            Category parent = categoryRepository.findByCategoryCode(parentCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy danh mục cha."));
            Set<String> visited = new HashSet<>();
            Category ancestor = parent;
            while (ancestor != null) {
                String ancestorCode = ancestor.getCategoryCode();
                if (Objects.equals(ancestorCode, category.getCategoryCode())) {
                    throw new IllegalArgumentException("Không thể tạo vòng lặp trong cây danh mục.");
                }
                if (!visited.add(ancestorCode)) {
                    throw new IllegalArgumentException("Cây danh mục hiện có chứa vòng lặp.");
                }
                String nextCode = ancestor.getParentCode();
                if (nextCode == null || nextCode.isBlank()) break;
                ancestor = categoryRepository.findByCategoryCode(nextCode)
                    .orElseThrow(() -> new IllegalArgumentException("Cây danh mục hiện có không hợp lệ."));
            }
        }
        String slug = slugify(form.getName());
        categoryRepository.findBySlug(slug)
            .filter(existing -> !existing.getCategoryCode().equals(category.getCategoryCode()))
            .ifPresent(existing -> {
                throw new IllegalArgumentException("Đường dẫn danh mục đã được sử dụng.");
            });
        category.setName(form.getName().trim());
        category.setSlug(slug);
        category.setParentCode(parentCode);
        category.setDescription(Objects.requireNonNullElse(form.getDescription(), "").trim());
        category.setRecommendedAge(form.getRecommendedAge());
        category.setIsActive(Boolean.TRUE.equals(form.getActive()));
        Category saved = categoryRepository.save(category);
        if (oldParent != null && !oldParent.equals(parentCode)) {
            categoryRepository.findByCategoryCode(oldParent).ifPresent(old ->
                old.setChildCategories(Objects.requireNonNullElse(old.getChildCategories(), List.<String>of()).stream()
                    .filter(code -> !Objects.equals(code, saved.getCategoryCode())).toList()));
            categoryRepository.findByCategoryCode(oldParent).ifPresent(categoryRepository::save);
        }
        if (parentCode != null) {
            Category parent = categoryRepository.findByCategoryCode(parentCode).orElseThrow();
            List<String> children = new ArrayList<>(Objects.requireNonNullElse(parent.getChildCategories(), List.of()));
            if (!children.contains(saved.getCategoryCode())) children.add(saved.getCategoryCode());
            parent.setChildCategories(children);
            categoryRepository.save(parent);
        }
        if (!Objects.equals(oldName, saved.getName()) || !Objects.equals(oldParent, parentCode)) {
            mongoTemplate.updateMulti(
                Query.query(Criteria.where("category.category_code").is(saved.getCategoryCode())),
                new Update().set("category.name", saved.getName()), Toy.class);
        }
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        return saved;
    }

    @Transactional
    public Brand saveBrand(BrandAdminForm form) {
        Brand brand = form.getBrandCode() == null || form.getBrandCode().isBlank()
            ? new Brand() : brandRepository.findByBrandCode(form.getBrandCode())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thương hiệu."));
        String oldName = brand.getName();
        String oldOriginCountry = brand.getOriginCountry();
        if (brand.getBrandCode() == null) {
            brand.setBrandCode(String.format(Locale.ROOT, "BRD%02d",
                dataSeederService.nextSequence("brands")));
        }
        brand.setName(form.getName().trim());
        brand.setOriginCountry(Objects.requireNonNullElse(form.getOriginCountry(), "").trim());
        brand.setIsActive(Boolean.TRUE.equals(form.getActive()));
        Brand saved = brandRepository.save(brand);
        if (!Objects.equals(oldName, saved.getName())
                || !Objects.equals(oldOriginCountry, saved.getOriginCountry())) {
            mongoTemplate.updateMulti(
                Query.query(Criteria.where("brand.brand_code").is(saved.getBrandCode())),
                new Update().set("brand.name", saved.getName())
                    .set("brand.country", saved.getOriginCountry()), Toy.class);
        }
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        return saved;
    }

    @Transactional
    public Voucher saveVoucher(VoucherAdminForm form) {
        String code = form.getVoucherCode() == null ? "" : form.getVoucherCode().trim().toUpperCase(Locale.ROOT);
        Voucher voucher = code.isBlank() ? new Voucher() : voucherRepository.findByVoucherCode(code)
            .orElseGet(Voucher::new);
        if (voucher.getVoucherCode() != null && !voucher.getVoucherCode().equals(code)) {
            throw new IllegalArgumentException("Không thể thay đổi mã voucher.");
        }
        if (!List.of("FIXED", "PERCENT").contains(form.getDiscountType())) {
            throw new IllegalArgumentException("Loại giảm giá không hợp lệ.");
        }
        long discountValue = parseVoucherAmount(form.getDiscountValue(), "Giá trị voucher");
        long minOrderValue = parseVoucherAmount(form.getMinOrderValue(), "Đơn tối thiểu");
        if (discountValue < 1) {
            throw new IllegalArgumentException("Giá trị voucher phải lớn hơn 0.");
        }
        if (minOrderValue < 0) {
            throw new IllegalArgumentException("Đơn tối thiểu không được âm.");
        }
        if ("PERCENT".equals(form.getDiscountType()) && discountValue > 100) {
            throw new IllegalArgumentException("Giảm theo phần trăm tối đa là 100%.");
        }
        voucher.setVoucherCode(code);
        voucher.setTitle(form.getTitle().trim());
        voucher.setDiscountType(form.getDiscountType());
        voucher.setDiscountValue(discountValue);
        voucher.setMinOrderValue(minOrderValue);
        voucher.setUsageLimit(form.getUsageLimit());
        voucher.setUsedCount(Objects.requireNonNullElse(voucher.getUsedCount(), 0));
        voucher.setEndDate(Date.from(form.getEndDate().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        voucher.setIsActive(Boolean.TRUE.equals(form.getActive()));
        return voucherRepository.save(voucher);
    }

    private long parseVoucherAmount(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " không được để trống.");
        }
        String normalized = value.trim();
        if (!normalized.matches("\\d+(?:[.,]\\d{3})*") && !normalized.matches("\\d+")) {
            throw new IllegalArgumentException(fieldName + " phải là số hợp lệ.");
        }
        String digits = normalized.replace(".", "").replace(",", "").replace(" ", "");
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(fieldName + " vượt quá giới hạn cho phép.");
        }
    }

    @Transactional
    public void setUserAccess(String userCode, String role, String status, String actingUserCode) {
        User user = userRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        if (userCode.equals(actingUserCode)
                && (!Objects.equals(user.getRole(), role) || "LOCKED".equals(status))) {
            throw new IllegalArgumentException("Không thể tự khóa hoặc hạ quyền tài khoản đang đăng nhập.");
        }
        if (!List.of("ADMIN", "STAFF", "CUSTOMER").contains(role)
                || !List.of("ACTIVE", "LOCKED").contains(status)) {
            throw new IllegalArgumentException("Vai trò hoặc trạng thái tài khoản không hợp lệ.");
        }
        boolean invalidatesSessions = "LOCKED".equals(status)
            || !Objects.equals(user.getRole(), role);
        user.setRole(role);
        user.setStatus(status);
        userRepository.save(user);
        if (invalidatesSessions) {
            sessionRepository.findByPrincipalName(user.getUsername())
                .keySet().forEach(sessionRepository::deleteById);
        }
    }

    @Transactional
    public User createStaff(com.toystore.form.StaffAccountForm form) {
        String username = form.getUsername().trim();
        String email = form.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsernameIgnoreCase(username) || userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("Tên đăng nhập hoặc email đã được sử dụng.");
        }
        User user = User.builder()
            .userCode(String.format(Locale.ROOT, "KH%03d", dataSeederService.nextSequence("users")))
            .username(username)
            .email(email)
            .password(passwordEncoder.encode(form.getPassword()))
            .fullName(form.getFullName().trim())
            .role("STAFF")
            .status("ACTIVE")
            .createdAt(new Date())
            .wishlist(new ArrayList<>())
            .build();
        return userRepository.save(user);
    }

    public List<Toy> lowStock(int threshold) {
        return toyRepository.findByStockQuantityLessThanAndStatus(threshold, "AVAILABLE");
    }

    public List<Review> reviews() {
        return reviewRepository.findAll(org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
    }

    public List<Category> categories() { return categoryRepository.findAll(); }
    public List<Brand> brands() { return brandRepository.findAll(); }
    public List<Voucher> vouchers() {
        return voucherRepository.findAll(Sort.by(Sort.Direction.DESC, "id"));
    }
    public Category category(String code) {
        return categoryRepository.findByCategoryCode(code)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy danh mục."));
    }
    public Brand brand(String code) {
        return brandRepository.findByBrandCode(code)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thương hiệu."));
    }
    public Voucher voucher(String code) {
        return voucherRepository.findByVoucherCode(code)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher."));
    }
    public List<User> users() { return userRepository.findAll(); }
    public List<InventoryLog> inventoryLogs() {
        return inventoryLogRepository.findAll(org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
    }
    public List<Order> allOrders() {
        return orderRepository.findAll(org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "orderDate"));
    }

    private List<String> splitValues(String values) {
        if (values == null || values.isBlank()) return new ArrayList<>();
        return java.util.Arrays.stream(values.split("[,\\r\\n]+"))
            .map(String::trim).filter(value -> !value.isBlank()).distinct().toList();
    }

    private String slugify(String value) {
        String normalized = DIACRITICS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD))
            .replaceAll("").toLowerCase(Locale.ROOT).replace('đ', 'd');
        return normalized.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private String normalize(String value) {
        return DIACRITICS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD))
            .replaceAll("").toLowerCase(Locale.ROOT).replace('đ', 'd');
    }
}
