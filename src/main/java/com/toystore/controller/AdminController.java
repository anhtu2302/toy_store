package com.toystore.controller;

import com.toystore.form.BrandAdminForm;
import com.toystore.form.CategoryAdminForm;
import com.toystore.form.InventoryImportForm;
import com.toystore.form.FlashSaleForm;
import com.toystore.form.StaffAccountForm;
import com.toystore.form.ToyAdminForm;
import com.toystore.form.VoucherAdminForm;
import com.toystore.model.Order;
import com.toystore.model.Toy;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.AdminService;
import com.toystore.service.OrderService;
import com.toystore.service.FlashSaleService;
import com.toystore.service.ImageStorageService;
import com.toystore.service.NoSqlDemoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final OrderService orderService;
    private final MongoTemplate mongoTemplate;
    private final FlashSaleService flashSaleService;
    private final ImageStorageService imageStorageService;
    private final NoSqlDemoService noSqlDemoService;

    @GetMapping("/admin")
    public String dashboard(@RequestParam(defaultValue = "2025") int year, Model model) {
        List<Order> completed = adminService.allOrders().stream()
            .filter(order -> "COMPLETED".equals(order.getStatus())).toList();
        model.addAttribute("completedRevenue", completed.stream()
            .mapToLong(order -> order.getItemsSubtotal() == null ? 0 : order.getItemsSubtotal()).sum());
        model.addAttribute("completedCount", completed.size());
        model.addAttribute("statusCounts", orderStatusCounts());
        model.addAttribute("topToys", topToys());
        model.addAttribute("categoryRevenue", categoryRevenue());
        model.addAttribute("importCost", importCost());
        model.addAttribute("dailyViewCounts", noSqlDemoService.dailyViewCounts());
        model.addAttribute("dailyKeywords", noSqlDemoService.dailySearchKeywords());
        model.addAttribute("lowStock", adminService.lowStock(10));
        long[] monthlyRevenue = new long[12];
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        for (Order order : completed) {
            if (order.getOrderDate() != null
                    && order.getOrderDate().toInstant().atZone(zone).getYear() == year) {
                int month = order.getOrderDate().toInstant().atZone(zone).getMonthValue() - 1;
                monthlyRevenue[month] += order.getItemsSubtotal() == null ? 0 : order.getItemsSubtotal();
            }
        }
        model.addAttribute("selectedYear", year);
        model.addAttribute("monthlyRevenue", monthlyRevenue);
        model.addAttribute("pageTitle", "Bảng điều khiển – ToyStore");
        return "admin/dashboard";
    }

    @GetMapping("/admin/bao-cao.csv")
    public ResponseEntity<byte[]> exportCsv() {
        StringBuilder csv = new StringBuilder("\uFEFFMã đơn,Ngày đặt,Trạng thái,Khách hàng,Tiền hàng,Phí giao hàng,Giảm giá,Doanh thu tiền hàng\n");
        for (Order order : adminService.allOrders()) {
            long revenue = "COMPLETED".equals(order.getStatus()) && order.getItemsSubtotal() != null
                ? order.getItemsSubtotal() : 0L;
            csv.append(csv(order.getOrderCode())).append(',')
                .append(csv(String.valueOf(order.getOrderDate()))).append(',')
                .append(csv(order.getStatus())).append(',')
                .append(csv(order.getCustomer() == null ? "" : order.getCustomer().getFullName())).append(',')
                .append(number(order.getItemsSubtotal())).append(',')
                .append(number(order.getShippingFee())).append(',')
                .append(number(order.getDiscountAmount())).append(',')
                .append(revenue).append('\n');
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"toystore-report.csv\"")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/admin/don-hang")
    public String orders(@RequestParam(required = false) String status,
                         @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("orders", adminService.orders(status,
            PageRequest.of(Math.max(0, Math.min(page, 10000)), 20,
                Sort.by(Sort.Direction.DESC, "orderDate"))));
        model.addAttribute("selectedStatus", status);
        model.addAttribute("pageTitle", "Xử lý đơn hàng – ToyStore");
        return "admin/orders";
    }

    @GetMapping("/admin/don-hang/{orderCode}")
    public String orderDetail(@PathVariable String orderCode, Model model) {
        model.addAttribute("order", adminService.order(orderCode));
        model.addAttribute("pageTitle", "Đơn " + orderCode + " – Quản trị");
        return "admin/order-detail";
    }

    @PostMapping("/admin/don-hang/{orderCode}/trang-thai")
    public String changeOrderStatus(@PathVariable String orderCode, @RequestParam String status,
                                    @RequestParam(required = false) String reason,
                                    RedirectAttributes redirectAttributes) {
        try {
            if ("CANCELLED".equals(status)) {
                orderService.cancelOrder(orderCode, null, reason, true);
            } else {
                orderService.advanceStatus(orderCode, status);
            }
            redirectAttributes.addFlashAttribute("adminMessage", "Đã cập nhật trạng thái đơn.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/don-hang/" + orderCode;
    }

    @GetMapping("/admin/san-pham")
    public String products(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("toys", adminService.toys(PageRequest.of(Math.max(0, page),
            20, Sort.by(Sort.Direction.DESC, "createdAt"))));
        model.addAttribute("pageTitle", "Quản lý sản phẩm – ToyStore");
        return "admin/products";
    }

    @GetMapping("/admin/san-pham/moi")
    public String newToy(Model model) {
        model.addAttribute("form", new ToyAdminForm());
        model.addAttribute("categories", adminService.categories());
        model.addAttribute("brands", adminService.brands());
        model.addAttribute("pageTitle", "Thêm sản phẩm – ToyStore");
        return "admin/product-form";
    }

    @GetMapping("/admin/san-pham/{toyCode}/sua")
    public String editToy(@PathVariable String toyCode, Model model) {
        Toy toy = adminService.toy(toyCode);
        ToyAdminForm form = new ToyAdminForm();
        form.setToyCode(toy.getToyCode());
        form.setSlug(toy.getSlug());
        form.setName(toy.getName());
        form.setDescription(toy.getDescription());
        form.setBasePrice(toy.getBasePrice());
        form.setDiscountPercent(toy.getDiscountPercent());
        form.setStockQuantity(toy.getStockQuantity());
        form.setCategoryCode(toy.getCategory().getCategoryCode());
        form.setBrandCode(toy.getBrand().getBrandCode());
        form.setAgeRange(toy.getSpecs() == null ? "" : toy.getSpecs().getAgeRange());
        form.setMinAge(toy.getSpecs() == null ? 0 : toy.getSpecs().getMinAge());
        form.setMaterial(toy.getSpecs() == null ? "" : toy.getSpecs().getMaterial());
        form.setStatus(toy.getStatus());
        form.setTags(String.join(", ", toy.getTags() == null ? List.of() : toy.getTags()));
        form.setImagePath(String.join("\n", toy.getImages() == null ? List.of() : toy.getImages()));
        model.addAttribute("form", form);
        model.addAttribute("categories", adminService.categories());
        model.addAttribute("brands", adminService.brands());
        model.addAttribute("pageTitle", "Sửa sản phẩm – ToyStore");
        return "admin/product-form";
    }

    @PostMapping("/admin/san-pham/luu")
    public String saveToy(@Valid @ModelAttribute("form") ToyAdminForm form, BindingResult result,
                          Model model, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("categories", adminService.categories());
            model.addAttribute("brands", adminService.brands());
            model.addAttribute("pageTitle", "Thông tin sản phẩm – ToyStore");
            return "admin/product-form";
        }

        try {
            Toy saved = adminService.saveToy(form);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã lưu sản phẩm " + saved.getToyCode() + ".");
            return "redirect:/admin/san-pham";
        } catch (IllegalArgumentException ex) {
            result.reject("product.invalid", ex.getMessage());
            model.addAttribute("categories", adminService.categories());
            model.addAttribute("brands", adminService.brands());
            model.addAttribute("pageTitle", "Thông tin sản phẩm – ToyStore");
            return "admin/product-form";
        }
    }

    @PostMapping("/admin/san-pham/anh")
    @org.springframework.web.bind.annotation.ResponseBody
    public ResponseEntity<?> uploadToyImage(@RequestParam("file") MultipartFile file) throws java.io.IOException {
        try {
            return ResponseEntity.ok(java.util.Map.of("url", imageStorageService.store(file)));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", exception.getMessage()));
        }
    }

    @GetMapping("/admin/nhap-kho")
    public String inventory(Model model) {
        InventoryImportForm form = new InventoryImportForm();
        form.getItems().add(new InventoryImportForm.InventoryLineForm());
        model.addAttribute("form", form);
        model.addAttribute("toys", adminService.toys(PageRequest.of(0, 100)).getContent());
        model.addAttribute("logs", adminService.inventoryLogs());
        model.addAttribute("pageTitle", "Nhập kho – ToyStore");
        return "admin/inventory";
    }

    @PostMapping("/admin/nhap-kho")
    public String saveInventory(@Valid @ModelAttribute("form") InventoryImportForm form,
                                BindingResult result,
                                @AuthenticationPrincipal ToyStoreUserDetails principal,
                                Model model, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("toys", adminService.toys(PageRequest.of(0, 100)).getContent());
            model.addAttribute("logs", adminService.inventoryLogs());
            model.addAttribute("pageTitle", "Nhập kho – ToyStore");
            return "admin/inventory";
        }
        try {
            adminService.importInventory(form, principal.getUserCode());
            redirectAttributes.addFlashAttribute("adminMessage", "Đã nhập kho và lưu phiếu.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/nhap-kho";
    }

    @GetMapping("/admin/danh-gia")
    public String reviews(Model model) {
        model.addAttribute("reviews", adminService.reviews());
        model.addAttribute("pageTitle", "Kiểm duyệt đánh giá – ToyStore");
        return "admin/reviews";
    }

    @PostMapping("/admin/danh-gia/{reviewCode}/hien-thi")
    public String reviewVisibility(@PathVariable String reviewCode, @RequestParam boolean visible,
                                   RedirectAttributes redirectAttributes) {
        try {
            adminService.setReviewVisibility(reviewCode, visible);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã cập nhật hiển thị đánh giá.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/danh-gia";
    }

    @GetMapping("/admin/quan-tri/tai-khoan")
    public String accounts(Model model) {
        model.addAttribute("users", adminService.users());
        model.addAttribute("staffForm", new StaffAccountForm());
        model.addAttribute("pageTitle", "Quản lý tài khoản – ToyStore");
        return "admin/accounts";
    }

    @PostMapping("/admin/quan-tri/tai-khoan/nhan-vien")
    public String createStaff(@Valid @ModelAttribute("staffForm") StaffAccountForm form,
                              BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("users", adminService.users());
            model.addAttribute("pageTitle", "Quản lý tài khoản – ToyStore");
            return "admin/accounts";
        }
        try {
            adminService.createStaff(form);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã tạo tài khoản nhân viên.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/tai-khoan";
    }

    @PostMapping("/admin/quan-tri/tai-khoan/{userCode}")
    public String updateAccount(@PathVariable String userCode, @RequestParam String role,
                                @RequestParam String status,
                                @AuthenticationPrincipal ToyStoreUserDetails principal,
                                RedirectAttributes redirectAttributes) {
        try {
            adminService.setUserAccess(userCode, role, status, principal.getUserCode());
            redirectAttributes.addFlashAttribute("adminMessage", "Đã cập nhật tài khoản.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/tai-khoan";
    }

    @GetMapping("/admin/quan-tri/danh-muc")
    public String categories(@RequestParam(required = false) String edit, Model model) {
        CategoryAdminForm form = new CategoryAdminForm();
        if (edit != null && !edit.isBlank()) {
            var category = adminService.category(edit);
            form.setCategoryCode(category.getCategoryCode());
            form.setParentCode(category.getParentCode());
            form.setName(category.getName());
            form.setDescription(category.getDescription());
            form.setRecommendedAge(category.getRecommendedAge());
            form.setActive(category.getIsActive());
        }
        model.addAttribute("categoriesList", adminService.categories());
        model.addAttribute("categoryForm", form);
        model.addAttribute("pageTitle", "Quản lý danh mục – ToyStore");
        return "admin/categories";
    }

    @PostMapping("/admin/quan-tri/danh-muc")
    public String saveCategory(@Valid @ModelAttribute("categoryForm") CategoryAdminForm form,
                               BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("categoriesList", adminService.categories());
            model.addAttribute("pageTitle", "Quản lý danh mục – ToyStore");
            return "admin/categories";
        }
        try {
            adminService.saveCategory(form);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã lưu danh mục.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/danh-muc";
    }

    @GetMapping("/admin/quan-tri/thuong-hieu")
    public String brands(@RequestParam(required = false) String edit, Model model) {
        BrandAdminForm form = new BrandAdminForm();
        if (edit != null && !edit.isBlank()) {
            var brand = adminService.brand(edit);
            form.setBrandCode(brand.getBrandCode());
            form.setName(brand.getName());
            form.setOriginCountry(brand.getOriginCountry());
            form.setActive(brand.getIsActive());
        }
        model.addAttribute("brandsList", adminService.brands());
        model.addAttribute("brandForm", form);
        model.addAttribute("pageTitle", "Quản lý thương hiệu – ToyStore");
        return "admin/brands";
    }

    @PostMapping("/admin/quan-tri/thuong-hieu")
    public String saveBrand(@Valid @ModelAttribute("brandForm") BrandAdminForm form,
                            BindingResult result, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) return "redirect:/admin/quan-tri/thuong-hieu";
        try {
            adminService.saveBrand(form);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã lưu thương hiệu.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/thuong-hieu";
    }

    @GetMapping("/admin/quan-tri/voucher")
    public String vouchers(@RequestParam(required = false) String edit, Model model) {
        VoucherAdminForm form = new VoucherAdminForm();
        if (edit != null && !edit.isBlank()) {
            var voucher = adminService.voucher(edit);
            form.setVoucherCode(voucher.getVoucherCode());
            form.setTitle(voucher.getTitle());
            form.setDiscountType(voucher.getDiscountType());
            form.setDiscountValue(voucher.getDiscountValue() == null
                ? "" : voucher.getDiscountValue().toString());
            form.setMinOrderValue(voucher.getMinOrderValue() == null
                ? "" : voucher.getMinOrderValue().toString());
            form.setUsageLimit(voucher.getUsageLimit());
            form.setActive(voucher.getIsActive());
            if (voucher.getEndDate() != null) {
                form.setEndDate(voucher.getEndDate().toInstant()
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate().minusDays(1));
            }
        }
        model.addAttribute("vouchersList", adminService.vouchers());
        model.addAttribute("voucherForm", form);
        model.addAttribute("pageTitle", "Quản lý voucher – ToyStore");
        return "admin/vouchers";
    }

    @GetMapping("/admin/quan-tri/flash-sale")
    public String flashSales(Model model) {
        model.addAttribute("flashSaleForm", new FlashSaleForm());
        model.addAttribute("flashOffers", flashSaleService.activeOffers());
        model.addAttribute("toys", adminService.toys(PageRequest.of(0, 100)).getContent());
        model.addAttribute("pageTitle", "Flash sale – ToyStore");
        return "admin/flash-sales";
    }

    @PostMapping("/admin/quan-tri/flash-sale")
    public String startFlashSale(@Valid @ModelAttribute("flashSaleForm") FlashSaleForm form,
                                 BindingResult result, Model model,
                                 RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("flashOffers", flashSaleService.activeOffers());
            model.addAttribute("toys", adminService.toys(PageRequest.of(0, 100)).getContent());
            model.addAttribute("pageTitle", "Flash sale – ToyStore");
            return "admin/flash-sales";
        }
        try {
            flashSaleService.start(form.getToyCode(), form.getSalePrice(),
                form.getUnits(), form.getDurationMinutes());
            redirectAttributes.addFlashAttribute("adminMessage", "Đã kích hoạt flash sale trên Redis.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/flash-sale";
    }

    @PostMapping("/admin/quan-tri/voucher")
    public String saveVoucher(@Valid @ModelAttribute("voucherForm") VoucherAdminForm form,
                              BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("vouchersList", adminService.vouchers());
            model.addAttribute("pageTitle", "Quản lý voucher – ToyStore");
            String validationErrors = result.getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(message -> message != null && !message.isBlank())
                .distinct()
                .collect(java.util.stream.Collectors.joining(" "));
            model.addAttribute("adminError", validationErrors.isBlank()
                ? "Thông tin voucher không hợp lệ."
                : "Không thể lưu voucher. " + validationErrors);
            return "admin/vouchers";
        }
        try {
            adminService.saveVoucher(form);
            redirectAttributes.addFlashAttribute("adminMessage", "Đã lưu voucher.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin/quan-tri/voucher";
    }

    private List<Map> orderStatusCounts() {
        Aggregation aggregation = Aggregation.newAggregation(
            Aggregation.group("status").count().as("count"),
            Aggregation.project("count").and("_id").as("status"));
        AggregationResults<Map> results = mongoTemplate.aggregate(aggregation, "orders", Map.class);
        return results.getMappedResults();
    }

    private List<Map> topToys() {
        Aggregation aggregation = Aggregation.newAggregation(
            Aggregation.match(Criteria.where("status").is("COMPLETED")),
            Aggregation.unwind("items"),
            Aggregation.group("items.toy_code", "items.toy_name")
                .sum("items.quantity").as("quantity")
                .sum("items.sub_total").as("sales"),
            Aggregation.sort(Sort.Direction.DESC, "quantity"),
            Aggregation.limit(8));
        return mongoTemplate.aggregate(aggregation, "orders", Map.class).getMappedResults();
    }

    private List<Map> categoryRevenue() {
        List<org.bson.Document> pipeline = List.of(
            new org.bson.Document("$match", new org.bson.Document("status", "COMPLETED")),
            new org.bson.Document("$unwind", "$items"),
            new org.bson.Document("$lookup", new org.bson.Document("from", "toys")
                .append("localField", "items.toy_code").append("foreignField", "toy_code").append("as", "toy")),
            new org.bson.Document("$unwind", "$toy"),
            new org.bson.Document("$group", new org.bson.Document("_id", "$toy.category.name")
                .append("revenue", new org.bson.Document("$sum", "$items.sub_total"))),
            new org.bson.Document("$sort", new org.bson.Document("revenue", -1)),
            new org.bson.Document("$limit", 10));
        return mongoTemplate.getCollection("orders").aggregate(pipeline)
            .map(document -> (Map) document).into(new java.util.ArrayList<>());
    }

    private long importCost() {
        List<org.bson.Document> pipeline = List.of(
            new org.bson.Document("$unwind", "$items"),
            new org.bson.Document("$project", new org.bson.Document("cost",
                new org.bson.Document("$multiply", List.of("$items.quantity_added", "$items.import_price")))),
            new org.bson.Document("$group", new org.bson.Document("_id", null)
                .append("total", new org.bson.Document("$sum", "$cost"))));
        return mongoTemplate.getCollection("inventory_logs").aggregate(pipeline)
            .first() == null ? 0L : mongoTemplate.getCollection("inventory_logs").aggregate(pipeline)
                .first().get("total", Number.class).longValue();
    }

    private String csv(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }

    private String number(Long value) {
        return value == null ? "0" : value.toString();
    }
}
