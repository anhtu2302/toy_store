package com.toystore.service;

import com.toystore.model.Order;
import com.toystore.model.User;
import com.toystore.model.Wallet;
import com.toystore.model.WalletTransaction;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class VnpayService {
    private static final DateTimeFormatter VNPAY_DATE =
        DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final OrderRepository orderRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WalletRepository walletRepository;
    private final UserRepository userRepository;
    private final MongoTemplate mongoTemplate;
    private final DataSeederService dataSeederService;
    private final OrderService orderService;
    private final StringRedisTemplate redis;

    @Value("${toystore.vnpay.enabled:false}")
    private boolean enabled;
    @Value("${toystore.vnpay.tmn-code:}")
    private String tmnCode;
    @Value("${toystore.vnpay.hash-secret:}")
    private String hashSecret;
    @Value("${toystore.vnpay.url:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}")
    private String gatewayUrl;
    @Value("${toystore.vnpay.return-url:http://localhost:8080/vnpay/return}")
    private String returnUrl;
    @Value("${toystore.vnpay.min-topup:10000}")
    private long minTopUp;
    @Value("${toystore.vnpay.max-topup:20000000}")
    private long maxTopUp;

    public boolean isConfigured() {
        return enabled && tmnCode != null && !tmnCode.isBlank()
            && hashSecret != null && !hashSecret.isBlank();
    }

    public String createOrderPaymentUrl(Order order, String clientIp) {
        requireConfigured();
        return createUrl(order.getOrderCode(), order.getTotalAmount(),
            "Thanh toan don hang " + order.getOrderCode(), clientIp);
    }

    @Transactional
    public String createWalletTopUpUrl(String userCode, long amount, String requestToken, String clientIp) {
        requireConfigured();
        if (amount < minTopUp || amount > maxTopUp) {
            throw new IllegalArgumentException("Số tiền nạp phải từ "
                + minTopUp + "đ đến " + maxTopUp + "đ.");
        }
        String token;
        try {
            token = UUID.fromString(requestToken).toString();
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Phiên nạp tiền không hợp lệ. Hãy tải lại trang.");
        }
        String key = "idempotency:vnpay-topup:" + userCode + ":" + token;
        Boolean acquired = redis.opsForValue().setIfAbsent(key, "PROCESSING", Duration.ofMinutes(10));
        if (!Boolean.TRUE.equals(acquired)) {
            String txnCode = redis.opsForValue().get(key);
            if (txnCode == null || "PROCESSING".equals(txnCode)) {
                throw new IllegalArgumentException("Yêu cầu nạp VNPay đang được xử lý.");
            }
            WalletTransaction previous = transactionRepository.findByTxnCode(txnCode)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy giao dịch nạp VNPay trước đó."));
            if ("COMPLETED".equals(previous.getStatus())) {
                throw new IllegalArgumentException("Giao dịch này đã hoàn tất.");
            }
            return createUrl(previous.getTxnCode(), amount,
                "Nap vi ToyStore " + previous.getTxnCode(), clientIp);
        }
        try {
            User user = userRepository.findByUserCode(userCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
            Wallet wallet = walletRepository.findByUserCode(userCode)
                .orElseThrow(() -> new IllegalArgumentException("Tài khoản chưa có ví."));
            String txnCode = String.format(java.util.Locale.ROOT, "WTXN_%03d",
                dataSeederService.nextSequence("wallet_transactions"));
            WalletTransaction pending = transactionRepository.save(WalletTransaction.builder()
                .txnCode(txnCode)
                .walletCode(wallet.getWalletCode())
                .userCode(user.getUserCode())
                .type("TOP_UP")
                .method("VNPAY_SANDBOX")
                .status("PENDING")
                .amount(amount)
                .note("Chờ thanh toán VNPay Sandbox")
                .createdAt(new Date())
                .build());
            redis.opsForValue().set(key, pending.getTxnCode(), Duration.ofHours(24));
            return createUrl(pending.getTxnCode(), amount,
                "Nap vi ToyStore " + pending.getTxnCode(), clientIp);
        } catch (RuntimeException exception) {
            redis.delete(key);
            throw exception;
        }
    }

    @Transactional
    public CallbackResult processCallback(Map<String, String> parameters) {
        if (!isConfigured() || !verifySignature(parameters)) {
            return new CallbackResult(false, false, null, "Chữ ký VNPay không hợp lệ.");
        }

        String reference = parameters.get("vnp_TxnRef");
        String transactionNo = parameters.get("vnp_TransactionNo");
        String responseCode = parameters.get("vnp_ResponseCode");
        String transactionStatus = parameters.get("vnp_TransactionStatus");
        long amount;
        try {
            long minorAmount = Long.parseLong(parameters.getOrDefault("vnp_Amount", ""));
            if (minorAmount <= 0 || minorAmount % 100 != 0) {
                return new CallbackResult(false, false, reference, "Số tiền thanh toán không hợp lệ.");
            }
            amount = minorAmount / 100;
        } catch (NumberFormatException exception) {
            return new CallbackResult(false, false, reference, "Số tiền thanh toán không hợp lệ.");
        }
        boolean paid = "00".equals(responseCode) && "00".equals(transactionStatus);
        if (reference == null || reference.isBlank() || transactionNo == null || transactionNo.isBlank()) {
            return new CallbackResult(false, false, reference, "Thiếu mã giao dịch VNPay.");
        }
        if (reference.startsWith("HD")) {
            return processOrderCallback(reference, transactionNo, amount, paid, responseCode);
        }
        if (reference.startsWith("WTXN_")) {
            return processTopUpCallback(reference, transactionNo, amount, paid);
        }
        return new CallbackResult(false, false, reference, "Không tìm thấy giao dịch.");
    }

    @Scheduled(fixedDelayString = "${toystore.vnpay.cleanup-interval-ms:60000}")
    public void expireUnpaidOrders() {
        if (!isConfigured()) return;
        Date cutoff = new Date(System.currentTimeMillis() - Duration.ofMinutes(15).toMillis());
        for (Order order : orderRepository.findPendingVnpayOrders()) {
            if (order.getOrderDate() != null && order.getOrderDate().before(cutoff)) {
                try {
                    orderService.failVnpayPayment(order.getOrderCode(), "Quá hạn thanh toán VNPay 15 phút.");
                } catch (IllegalArgumentException exception) {
                    log.info("[VNPay] Bỏ qua đơn {} trong tác vụ hết hạn: {}",
                        order.getOrderCode(), exception.getMessage());
                }
            }
        }
    }

    private CallbackResult processOrderCallback(String orderCode, String transactionNo,
                                                long amount, boolean paid, String responseCode) {
        Order order = orderRepository.findByOrderCode(orderCode).orElse(null);
        if (order == null || !"VNPAY".equals(order.getPaymentMethod())) {
            return new CallbackResult(false, false, orderCode, "Không tìm thấy đơn thanh toán VNPay.");
        }
        if (!java.util.Objects.equals(order.getTotalAmount(), amount)) {
            return new CallbackResult(false, false, orderCode, "Số tiền không khớp với đơn hàng.");
        }
        if ("PAID".equals(order.getPaymentStatus())) {
            boolean sameTransaction = transactionNo.equals(order.getVnpTxnNo());
            return new CallbackResult(sameTransaction, sameTransaction, orderCode,
                sameTransaction ? "Giao dịch đã được ghi nhận." : "Đơn đã thanh toán bằng giao dịch khác.");
        }
        if ("CANCELLED".equals(order.getStatus())) {
            return new CallbackResult(true, false, orderCode, "Đơn đã được hủy trước đó.");
        }
        if (!"PENDING".equals(order.getStatus()) || !"UNPAID".equals(order.getPaymentStatus())) {
            return new CallbackResult(false, false, orderCode, "Đơn hàng không còn chờ thanh toán.");
        }
        if (paid) {
            if (transactionRepository.existsByVnpTxnNo(transactionNo)
                    || orderRepository.existsByVnpTxnNo(transactionNo)) {
                return new CallbackResult(false, false, orderCode, "Mã giao dịch VNPay đã được sử dụng.");
            }
            var result = mongoTemplate.updateFirst(
                Query.query(Criteria.where("order_code").is(orderCode)
                    .and("status").is("PENDING").and("payment_status").is("UNPAID")),
                new Update().set("payment_status", "PAID").set("vnp_txn_no", transactionNo),
                Order.class);
            if (result.getModifiedCount() != 1) {
                return new CallbackResult(false, false, orderCode, "Đơn vừa được cập nhật bởi yêu cầu khác.");
            }
            return new CallbackResult(true, true, orderCode, "Thanh toán thành công.");
        }
        orderService.failVnpayPayment(orderCode, "Thanh toán VNPay thất bại: " + responseCode);
        return new CallbackResult(true, false, orderCode, "Thanh toán không thành công.");
    }

    private CallbackResult processTopUpCallback(String txnCode, String transactionNo,
                                                long amount, boolean paid) {
        WalletTransaction transaction = transactionRepository.findByTxnCode(txnCode).orElse(null);
        if (transaction == null || !"VNPAY_SANDBOX".equals(transaction.getMethod())) {
            return new CallbackResult(false, false, txnCode, "Không tìm thấy giao dịch nạp ví.");
        }
        if (!java.util.Objects.equals(transaction.getAmount(), amount)) {
            return new CallbackResult(false, false, txnCode, "Số tiền không khớp giao dịch nạp.");
        }
        if ("COMPLETED".equals(transaction.getStatus())) {
            boolean same = transactionNo.equals(transaction.getVnpTxnNo());
            return new CallbackResult(same, same, txnCode,
                same ? "Giao dịch đã được ghi nhận." : "Giao dịch nạp đã hoàn tất.");
        }
        if ("CANCELLED".equals(transaction.getStatus())) {
            return new CallbackResult(true, false, txnCode, "Giao dịch nạp đã được hủy trước đó.");
        }
        if (!"PENDING".equals(transaction.getStatus())) {
            return new CallbackResult(false, false, txnCode, "Giao dịch nạp không còn chờ thanh toán.");
        }
        if (!paid) {
            mongoTemplate.updateFirst(
                Query.query(Criteria.where("txn_code").is(txnCode).and("status").is("PENDING")),
                new Update().set("status", "CANCELLED").set("vnp_txn_no", transactionNo),
                WalletTransaction.class);
            return new CallbackResult(true, false, txnCode, "Giao dịch nạp bị hủy hoặc thất bại.");
        }
        if (transactionRepository.existsByVnpTxnNo(transactionNo)
                || orderRepository.existsByVnpTxnNo(transactionNo)) {
            return new CallbackResult(false, false, txnCode, "Mã giao dịch VNPay đã được sử dụng.");
        }
        Wallet wallet = walletRepository.findByUserCode(transaction.getUserCode())
            .orElseThrow(() -> new IllegalStateException("Không tìm thấy ví cần nạp."));
        long before = wallet.getBalance() == null ? 0 : wallet.getBalance();
        var txnUpdate = mongoTemplate.updateFirst(
            Query.query(Criteria.where("txn_code").is(txnCode).and("status").is("PENDING")),
            new Update().set("status", "COMPLETED").set("vnp_txn_no", transactionNo)
                .set("balance_before", before).set("balance_after", Math.addExact(before, amount)),
            WalletTransaction.class);
        if (txnUpdate.getModifiedCount() != 1) {
            return new CallbackResult(false, false, txnCode, "Giao dịch nạp vừa được xử lý.");
        }
        if (mongoTemplate.updateFirst(
                Query.query(Criteria.where("user_code").is(transaction.getUserCode())
                    .and("status").is("ACTIVE").and("balance").is(before)),
                new Update().inc("balance", amount).set("updated_at", new Date()),
                Wallet.class).getModifiedCount() != 1) {
            throw new IllegalStateException("Không thể cập nhật số dư ví.");
        }
        return new CallbackResult(true, true, txnCode, "Nạp ví thành công.");
    }

    public boolean verifySignature(Map<String, String> parameters) {
        String provided = parameters.get("vnp_SecureHash");
        if (provided == null || provided.isBlank()
                || !tmnCode.equals(parameters.get("vnp_TmnCode"))) return false;
        TreeMap<String, String> sorted = new TreeMap<>();
        parameters.forEach((key, value) -> {
            if (key.startsWith("vnp_") && !"vnp_SecureHash".equals(key)
                    && !"vnp_SecureHashType".equals(key) && value != null) {
                sorted.put(key, value);
            }
        });
        String calculated = hmacSha512(hashSecret, buildQuery(sorted));
        return MessageDigest.isEqual(calculated.toLowerCase(java.util.Locale.ROOT)
            .getBytes(StandardCharsets.US_ASCII),
            provided.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private String createUrl(String reference, long amount, String info, String clientIp) {
        if (amount <= 0) throw new IllegalArgumentException("Số tiền thanh toán phải lớn hơn 0.");
        String timestamp = VNPAY_DATE.format(java.time.Instant.now());
        TreeMap<String, String> parameters = new TreeMap<>();
        parameters.put("vnp_Version", "2.1.0");
        parameters.put("vnp_Command", "pay");
        parameters.put("vnp_TmnCode", tmnCode);
        parameters.put("vnp_Amount", Long.toString(Math.multiplyExact(amount, 100)));
        parameters.put("vnp_CurrCode", "VND");
        parameters.put("vnp_TxnRef", reference);
        parameters.put("vnp_OrderInfo", info);
        parameters.put("vnp_OrderType", "other");
        parameters.put("vnp_Locale", "vn");
        parameters.put("vnp_ReturnUrl", returnUrl);
        parameters.put("vnp_IpAddr", clientIp == null || clientIp.isBlank() ? "127.0.0.1" : clientIp);
        parameters.put("vnp_CreateDate", timestamp);
        parameters.put("vnp_ExpireDate", VNPAY_DATE.format(java.time.Instant.now().plus(Duration.ofMinutes(15))));
        String query = buildQuery(parameters);
        String signature = hmacSha512(hashSecret, query);
        return gatewayUrl + "?" + query + "&vnp_SecureHash=" + signature;
    }

    private String buildQuery(Map<String, String> parameters) {
        return parameters.entrySet().stream()
            .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
            .collect(java.util.stream.Collectors.joining("&"));
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String hmacSha512(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("Không thể ký yêu cầu VNPay.", exception);
        }
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException("VNPay Sandbox chưa được cấu hình.");
        }
    }

    public record CallbackResult(boolean accepted, boolean paid, String reference, String message) {}
}
