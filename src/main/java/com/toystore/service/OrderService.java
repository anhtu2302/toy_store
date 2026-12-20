package com.toystore.service;

import com.toystore.form.CheckoutForm;
import com.toystore.model.Cart;
import com.toystore.model.Order;
import com.toystore.model.Toy;
import com.toystore.model.User;
import com.toystore.model.Voucher;
import com.toystore.model.Wallet;
import com.toystore.model.WalletTransaction;
import com.toystore.model.embedded.CartItem;
import com.toystore.model.embedded.CustomerSnapshot;
import com.toystore.model.embedded.OrderItem;
import com.toystore.model.embedded.OrderStatusEntry;
import com.toystore.repository.mongo.CartRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.VoucherRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final MongoTemplate mongoTemplate;
    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final ToyRepository toyRepository;
    private final UserRepository userRepository;
    private final VoucherRepository voucherRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final DataSeederService dataSeederService;
    private final ApplicationEventPublisher eventPublisher;
    private final StringRedisTemplate redis;
    private final FlashSaleService flashSaleService;
    @Value("${toystore.vnpay.enabled:false}")
    private boolean vnpayEnabled;
    @Value("${toystore.vnpay.tmn-code:}")
    private String vnpayTmnCode;
    @Value("${toystore.vnpay.hash-secret:}")
    private String vnpayHashSecret;

    @Value("${toystore.shipping.free-threshold:500000}")
    private long freeShippingThreshold;

    @Value("${toystore.shipping.fee:30000}")
    private long shippingFee;

    public VoucherQuote previewVoucher(String userCode, String rawVoucherCode) {
        if (rawVoucherCode == null || rawVoucherCode.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mã voucher.");
        }
        String voucherCode = rawVoucherCode.trim().toUpperCase(Locale.ROOT);
        if (voucherCode.length() > 40) {
            throw new IllegalArgumentException("Mã voucher quá dài.");
        }

        Cart cart = cartRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Giỏ hàng đang trống."));
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            throw new IllegalArgumentException("Giỏ hàng đang trống.");
        }

        PricedCart pricedCart = priceCart(userCode, cart.getItems());
        long fee = pricedCart.subtotal() >= freeShippingThreshold ? 0L : shippingFee;
        Voucher voucher = requireVoucher(voucherCode, pricedCart.subtotal());
        long discount = discountFor(voucher, pricedCart.subtotal());
        long total = Math.subtractExact(Math.addExact(pricedCart.subtotal(), fee), discount);
        return new VoucherQuote(voucherCode, voucher.getTitle(), pricedCart.subtotal(), fee, discount, total);
    }

    private PricedCart priceCart(String userCode, List<CartItem> cartItems) {
        List<OrderItem> items = new ArrayList<>();
        long subtotal = 0;
        for (CartItem cartItem : cartItems) {
            Toy toy = toyRepository.findByToyCode(cartItem.getToyCode())
                .filter(item -> "AVAILABLE".equals(item.getStatus()))
                .orElseThrow(() -> new IllegalArgumentException(
                    "Sản phẩm " + cartItem.getToyName() + " hiện không khả dụng."
                ));
            int quantity = cartItem.getQuantity() == null ? 0 : cartItem.getQuantity();
            if (quantity < 1) {
                throw new IllegalArgumentException("Số lượng trong giỏ hàng không hợp lệ.");
            }
            Long flashSalePrice = flashSaleService.reservedPrice(userCode, toy.getToyCode(), quantity);
            boolean flashSale = flashSalePrice != null;
            long unitPrice = flashSale ? flashSalePrice
                : Objects.requireNonNullElse(toy.getSalePrice(), toy.getBasePrice());
            long lineTotal = Math.multiplyExact(unitPrice, quantity);
            subtotal = Math.addExact(subtotal, lineTotal);
            items.add(OrderItem.builder()
                .toyCode(toy.getToyCode())
                .toyName(toy.getName())
                .quantity(quantity)
                .unitPrice(unitPrice)
                .subTotal(lineTotal)
                .flashSale(flashSale)
                .build());
        }
        return new PricedCart(items, subtotal);
    }

    private record PricedCart(List<OrderItem> items, long subtotal) {}

    public record VoucherQuote(String voucherCode, String title, long subtotal,
                               long shippingFee, long discountAmount, long totalAmount) {}

    @Transactional
    public Order checkout(String userCode, CheckoutForm form) {
        String requestToken;
        try {
            requestToken = java.util.UUID.fromString(form.getRequestToken()).toString();
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Phiên đặt hàng không hợp lệ. Hãy tải lại trang.");
        }
        String idempotencyKey = "idempotency:checkout:" + userCode + ":" + requestToken;
        Boolean acquired = redis.opsForValue().setIfAbsent(
            idempotencyKey, "PROCESSING", Duration.ofMinutes(10));
        if (!Boolean.TRUE.equals(acquired)) {
            String savedOrderCode = redis.opsForValue().get(idempotencyKey);
            if (savedOrderCode != null && !"PROCESSING".equals(savedOrderCode)) {
                return orderRepository.findByOrderCode(savedOrderCode)
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy kết quả đặt hàng trước đó."));
            }
            throw new IllegalArgumentException("Yêu cầu đặt hàng đang được xử lý. Vui lòng chờ.");
        }
        try {
            Order order = checkoutWithinTransaction(userCode, form);
            redis.opsForValue().set(idempotencyKey, order.getOrderCode(), Duration.ofHours(24));
            return order;
        } catch (RuntimeException exception) {
            redis.delete(idempotencyKey);
            throw exception;
        }
    }

    private Order checkoutWithinTransaction(String userCode, CheckoutForm form) {
        Cart cart = cartRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Giỏ hàng đang trống."));
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            throw new IllegalArgumentException("Giỏ hàng đang trống.");
        }
        User user = userRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));

        PricedCart pricedCart = priceCart(userCode, cart.getItems());
        List<OrderItem> items = pricedCart.items();
        long subtotal = pricedCart.subtotal();

        long fee = subtotal >= freeShippingThreshold ? 0L : shippingFee;
        String voucherCode = form.getVoucherCode() == null || form.getVoucherCode().isBlank()
            ? null : form.getVoucherCode().trim().toUpperCase(Locale.ROOT);
        Voucher voucher = voucherCode == null ? null : requireVoucher(voucherCode, subtotal);
        long discount = voucher == null ? 0L : discountFor(voucher, subtotal);
        long total = Math.subtractExact(Math.addExact(subtotal, fee), discount);
        if (total < 0) {
            throw new IllegalStateException("Tổng tiền đơn hàng không hợp lệ.");
        }

        String paymentMethod = form.getPaymentMethod().trim().toUpperCase(Locale.ROOT);
        if (!"WALLET".equals(paymentMethod) && !"COD".equals(paymentMethod)
                && !"VNPAY".equals(paymentMethod)) {
            throw new IllegalArgumentException("Phương thức thanh toán không được hỗ trợ.");
        }
        if ("VNPAY".equals(paymentMethod)
                && (!vnpayEnabled || vnpayTmnCode.isBlank() || vnpayHashSecret.isBlank())) {
            throw new IllegalArgumentException("VNPay Sandbox chưa được cấu hình.");
        }
        if ("VNPAY".equals(paymentMethod) && total == 0) {
            throw new IllegalArgumentException("Đơn hàng 0đ không thể thanh toán qua VNPay.");
        }

        for (OrderItem item : items) {
            var stockResult = mongoTemplate.updateFirst(
                Query.query(Criteria.where("toy_code").is(item.getToyCode())
                    .and("status").is("AVAILABLE")
                    .and("stock_quantity").gte(item.getQuantity())),
                new Update().inc("stock_quantity", -item.getQuantity()),
                Toy.class
            );
            if (stockResult.getModifiedCount() != 1) {
                throw new IllegalArgumentException("Sản phẩm " + item.getToyName()
                    + " không còn đủ tồn kho. Hãy cập nhật giỏ hàng.");
            }
        }

        if (voucher != null) {
            Query voucherQuery = Query.query(Criteria.where("voucher_code").is(voucherCode)
                .and("is_active").is(true)
                .and("end_date").gt(new Date())
                .and("min_order_value").lte(subtotal)
                .and("used_count").lt(voucher.getUsageLimit()));
            if (mongoTemplate.updateFirst(voucherQuery, new Update().inc("used_count", 1), Voucher.class)
                    .getModifiedCount() != 1) {
                throw new IllegalArgumentException("Voucher vừa hết lượt sử dụng. Vui lòng thử lại.");
            }
        }

        Date now = new Date();
        String orderCode = String.format(Locale.ROOT, "HD%03d", dataSeederService.nextSequence("orders"));
        CustomerSnapshot customer = new CustomerSnapshot(
            user.getUserCode(),
            user.getFullName(),
            user.getPhone(),
            user.getAddress() == null ? "" : safe(user.getAddress().getCity()),
            user.getAddress() == null ? "" : String.join(", ",
                Arrays.asList(user.getAddress().getStreet(), user.getAddress().getWard(),
                        user.getAddress().getDistrict(), user.getAddress().getCity())
                    .stream().map(this::safe).filter(value -> !value.isBlank()).collect(Collectors.toList()))
        );
        Order order = Order.builder()
            .orderCode(orderCode)
            .orderDate(now)
            .status("PENDING")
            .customer(customer)
            .items(items)
            .itemsSubtotal(subtotal)
            .shippingFee(fee)
            .voucherCode(voucherCode)
            .discountAmount(discount)
            .totalAmount(total)
            .paymentMethod(paymentMethod)
            .paymentStatus("WALLET".equals(paymentMethod) ? "PAID" : "UNPAID")
            .note(form.getNote() == null ? "" : form.getNote().trim())
            .statusHistory(List.of(new OrderStatusEntry(null, "PENDING", userCode, now, "Tạo đơn hàng")))
            .build();

        if ("WALLET".equals(paymentMethod)) {
            debitWallet(userCode, total, orderCode);
        }
        Order saved = orderRepository.save(order);
        cart.setItems(List.of());
        cart.setUpdatedAt(now);
        cartRepository.save(cart);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
            orderCode, null, "PENDING", userCode, now.toInstant()));
        return saved;
    }

    @Transactional
    public Order cancelOrder(String orderCode, String userCode, String reason, boolean staffOverride) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do hủy đơn.");
        }
        Order order = orderRepository.findByOrderCode(orderCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        if (!staffOverride && !userCode.equals(order.getCustomer().getUserCode())) {
            throw new IllegalArgumentException("Bạn không có quyền thao tác đơn hàng này.");
        }
        List<String> cancellable = staffOverride
            ? List.of("PENDING", "CONFIRMED", "SHIPPING")
            : List.of("PENDING", "CONFIRMED");
        Query stateQuery = Query.query(Criteria.where("order_code").is(orderCode)
            .and("status").in(cancellable));
        Date changedAt = new Date();
        Update cancelUpdate = new Update().set("status", "CANCELLED")
            .set("cancel_reason", reason.trim()).set("status_updated_at", changedAt)
            .push("status_history").value(new OrderStatusEntry(
                order.getStatus(), "CANCELLED", staffOverride ? "STAFF" : userCode,
                changedAt, reason.trim()));
        if ("PAID".equals(order.getPaymentStatus())) {
            cancelUpdate.set("payment_status", "REFUNDED");
        }
        if (mongoTemplate.updateFirst(stateQuery, cancelUpdate, Order.class).getModifiedCount() != 1) {
            throw new IllegalArgumentException("Đơn hàng không còn ở trạng thái có thể hủy.");
        }
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
            orderCode, order.getStatus(), "CANCELLED", userCode, changedAt.toInstant()));

        for (OrderItem item : order.getItems()) {
            if (mongoTemplate.updateFirst(
                Query.query(Criteria.where("toy_code").is(item.getToyCode())),
                new Update().inc("stock_quantity", item.getQuantity()),
                Toy.class
            ).getModifiedCount() != 1) {
                throw new IllegalStateException("Không thể hoàn tồn kho cho sản phẩm " + item.getToyCode());
            }
        }
        releaseVoucher(order.getVoucherCode());
        if ("PAID".equals(order.getPaymentStatus())) {
            creditWalletForRefund(order);
        }
        return orderRepository.findByOrderCode(orderCode).orElseThrow();
    }

    @Transactional
    public void failVnpayPayment(String orderCode, String reason) {
        Order order = orderRepository.findByOrderCode(orderCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        if (!"VNPAY".equals(order.getPaymentMethod())) {
            throw new IllegalArgumentException("Đơn hàng không thanh toán qua VNPay.");
        }
        Date changedAt = new Date();
        if (mongoTemplate.updateFirst(
                Query.query(Criteria.where("order_code").is(orderCode)
                    .and("status").is("PENDING").and("payment_status").is("UNPAID")),
                new Update().set("status", "CANCELLED")
                    .set("cancel_reason", reason).set("status_updated_at", changedAt)
                    .push("status_history").value(new OrderStatusEntry(
                        order.getStatus(), "CANCELLED", "VNPAY", changedAt, reason)),
                Order.class).getModifiedCount() != 1) {
            Order current = orderRepository.findByOrderCode(orderCode).orElseThrow();
            if ("CANCELLED".equals(current.getStatus())) return;
            throw new IllegalArgumentException("Đơn VNPay không còn chờ thanh toán.");
        }
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
            orderCode, "PENDING", "CANCELLED", "VNPAY", changedAt.toInstant()));
        for (OrderItem item : order.getItems()) {
            if (mongoTemplate.updateFirst(
                    Query.query(Criteria.where("toy_code").is(item.getToyCode())),
                    new Update().inc("stock_quantity", item.getQuantity()),
                    Toy.class).getModifiedCount() != 1) {
                throw new IllegalStateException("Không thể hoàn tồn kho cho sản phẩm " + item.getToyCode());
            }
        }
        releaseVoucher(order.getVoucherCode());
    }

    @Transactional
    public Order advanceStatus(String orderCode, String nextStatus) {
        Order order = orderRepository.findByOrderCode(orderCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        String expectedNext = switch (order.getStatus()) {
            case "PENDING" -> "CONFIRMED";
            case "CONFIRMED" -> "SHIPPING";
            case "SHIPPING" -> "COMPLETED";
            default -> "";
        };
        if (!expectedNext.equals(nextStatus)) {
            throw new IllegalArgumentException("Không thể chuyển trạng thái " + order.getStatus()
                + " sang " + nextStatus + ".");
        }
        Date changedAt = new Date();
        Update update = new Update().set("status", nextStatus).set("status_updated_at", changedAt)
            .push("status_history").value(new OrderStatusEntry(
                order.getStatus(), nextStatus, "STAFF", changedAt, "Cập nhật trạng thái đơn"));
        if ("COMPLETED".equals(nextStatus) && "COD".equals(order.getPaymentMethod())
                && "UNPAID".equals(order.getPaymentStatus())) {
            update.set("payment_status", "PAID");
        }
        if (mongoTemplate.updateFirst(
                Query.query(Criteria.where("order_code").is(orderCode).and("status").is(order.getStatus())),
                update, Order.class).getModifiedCount() != 1) {
            throw new IllegalArgumentException("Đơn hàng vừa được cập nhật bởi người khác.");
        }
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
            orderCode, order.getStatus(), nextStatus, "STAFF", changedAt.toInstant()));
        if ("COMPLETED".equals(nextStatus)) {
            for (OrderItem item : order.getItems()) {
                mongoTemplate.updateFirst(
                    Query.query(Criteria.where("toy_code").is(item.getToyCode())),
                    new Update().inc("sold_count", item.getQuantity()),
                    Toy.class
                );
            }
        }
        return orderRepository.findByOrderCode(orderCode).orElseThrow();
    }

    public Order requireCustomerOrder(String orderCode, String userCode) {
        Order order = orderRepository.findByOrderCode(orderCode)
            .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        if (order.getCustomer() == null || !userCode.equals(order.getCustomer().getUserCode())) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền xem đơn hàng này.");
        }
        return order;
    }

    private Voucher requireVoucher(String code, long subtotal) {
        Voucher voucher = voucherRepository.findByVoucherCode(code)
            .orElseThrow(() -> new IllegalArgumentException("Voucher không tồn tại."));
        if (!Boolean.TRUE.equals(voucher.getIsActive())
                || voucher.getEndDate() == null || !voucher.getEndDate().after(new Date())) {
            throw new IllegalArgumentException("Voucher đã hết hạn hoặc đang bị tắt.");
        }
        if (voucher.getMinOrderValue() != null && subtotal < voucher.getMinOrderValue()) {
            throw new IllegalArgumentException("Giá trị sản phẩm chưa đạt mức tối thiểu của voucher.");
        }
        if (voucher.getUsageLimit() == null || voucher.getUsedCount() == null
                || voucher.getUsedCount() >= voucher.getUsageLimit()) {
            throw new IllegalArgumentException("Voucher đã sử dụng hết lượt.");
        }
        return voucher;
    }

    private long discountFor(Voucher voucher, long subtotal) {
        long discount = "PERCENT".equals(voucher.getDiscountType())
            ? subtotal * voucher.getDiscountValue() / 100
            : voucher.getDiscountValue();
        return Math.min(subtotal, Math.max(0, discount));
    }

    private void debitWallet(String userCode, long amount, String orderCode) {
        Wallet wallet = walletRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Tài khoản chưa có ví."));
        Wallet previousWallet = mongoTemplate.findAndModify(
                Query.query(Criteria.where("user_code").is(userCode)
                    .and("status").is("ACTIVE")
                    .and("balance").gte(amount)),
                new Update().inc("balance", -amount).set("updated_at", new Date()),
                FindAndModifyOptions.options().returnNew(false),
                Wallet.class);
        if (previousWallet == null) {
            throw new IllegalArgumentException("Số dư ví không đủ để thanh toán.");
        }
        long before = previousWallet.getBalance() == null ? 0L : previousWallet.getBalance();
        walletTransactionRepository.save(WalletTransaction.builder()
            .txnCode(String.format(Locale.ROOT, "WTXN_%03d",
                dataSeederService.nextSequence("wallet_transactions")))
            .walletCode(wallet.getWalletCode())
            .userCode(userCode)
            .type("PAYMENT")
            .method("WALLET")
            .amount(-amount)
            .balanceBefore(before)
            .balanceAfter(before - amount)
            .orderCode(orderCode)
            .note("Thanh toán đơn hàng " + orderCode)
            .createdAt(new Date())
            .build());
    }

    private void creditWalletForRefund(Order order) {
        String userCode = order.getCustomer().getUserCode();
        Wallet previousWallet = mongoTemplate.findAndModify(
                Query.query(Criteria.where("user_code").is(userCode).and("status").is("ACTIVE")),
                new Update().inc("balance", order.getTotalAmount()).set("updated_at", new Date()),
                FindAndModifyOptions.options().returnNew(false),
                Wallet.class);
        if (previousWallet == null) {
            throw new IllegalStateException("Không thể cập nhật ví để hoàn tiền.");
        }
        long before = previousWallet.getBalance() == null ? 0L : previousWallet.getBalance();
        walletTransactionRepository.save(WalletTransaction.builder()
            .txnCode(String.format(Locale.ROOT, "WTXN_%03d",
                dataSeederService.nextSequence("wallet_transactions")))
            .walletCode(previousWallet.getWalletCode())
            .userCode(previousWallet.getUserCode())
            .type("REFUND")
            .method(order.getPaymentMethod())
            .amount(order.getTotalAmount())
            .balanceBefore(before)
            .balanceAfter(before + order.getTotalAmount())
            .orderCode(order.getOrderCode())
            .note("Hoàn tiền đơn hàng " + order.getOrderCode())
            .createdAt(new Date())
            .build());
    }

    private void releaseVoucher(String voucherCode) {
        if (voucherCode != null) {
            mongoTemplate.updateFirst(
                Query.query(Criteria.where("voucher_code").is(voucherCode).and("used_count").gt(0)),
                new Update().inc("used_count", -1),
                Voucher.class
            );
        }
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

}
