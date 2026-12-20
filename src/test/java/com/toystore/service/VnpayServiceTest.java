package com.toystore.service;

import com.mongodb.client.result.UpdateResult;
import com.toystore.model.Order;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import com.toystore.service.VnpayService.CallbackResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VnpayServiceTest {
    private static final String HASH_SECRET = "sandbox-test-secret";

    @Mock private OrderRepository orderRepository;
    @Mock private WalletTransactionRepository transactionRepository;
    @Mock private WalletRepository walletRepository;
    @Mock private UserRepository userRepository;
    @Mock private MongoTemplate mongoTemplate;
    @Mock private DataSeederService dataSeederService;
    @Mock private OrderService orderService;
    @Mock private org.springframework.data.redis.core.StringRedisTemplate redis;
    @InjectMocks private VnpayService vnpayService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(vnpayService, "enabled", true);
        ReflectionTestUtils.setField(vnpayService, "tmnCode", "TEST123");
        ReflectionTestUtils.setField(vnpayService, "hashSecret", HASH_SECRET);
    }

    @Test
    void rejectsTamperedVnpaySignature() throws Exception {
        Map<String, String> parameters = signedParameters("HD007");
        parameters.put("vnp_Amount", "2000000");

        CallbackResult result = vnpayService.processCallback(parameters);

        assertFalse(result.accepted());
        assertFalse(result.paid());
        verify(orderRepository, never()).findByOrderCode("HD007");
    }

    @Test
    void repeatedValidCallbackOnlyMarksOrderPaidOnce() throws Exception {
        Map<String, String> parameters = signedParameters("HD007");
        Order pending = Order.builder().orderCode("HD007").status("PENDING")
            .paymentMethod("VNPAY").paymentStatus("UNPAID").totalAmount(10_000L).build();
        Order paid = Order.builder().orderCode("HD007").status("PENDING")
            .paymentMethod("VNPAY").paymentStatus("PAID").totalAmount(10_000L)
            .vnpTxnNo("TXN-001").build();
        when(orderRepository.findByOrderCode("HD007")).thenReturn(
            java.util.Optional.of(pending), java.util.Optional.of(paid));
        when(transactionRepository.existsByVnpTxnNo("TXN-001")).thenReturn(false);
        when(orderRepository.existsByVnpTxnNo("TXN-001")).thenReturn(false);
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Order.class)))
            .thenReturn(UpdateResult.acknowledged(1, 1L, null));

        CallbackResult first = vnpayService.processCallback(parameters);
        CallbackResult repeated = vnpayService.processCallback(parameters);

        assertTrue(first.accepted());
        assertTrue(first.paid());
        assertTrue(repeated.accepted());
        assertTrue(repeated.paid());
        verify(mongoTemplate, times(1))
            .updateFirst(any(Query.class), any(Update.class), eq(Order.class));
    }

    private Map<String, String> signedParameters(String reference) throws Exception {
        TreeMap<String, String> parameters = new TreeMap<>();
        parameters.put("vnp_TmnCode", "TEST123");
        parameters.put("vnp_TxnRef", reference);
        parameters.put("vnp_TransactionNo", "TXN-001");
        parameters.put("vnp_Amount", "1000000");
        parameters.put("vnp_ResponseCode", "00");
        parameters.put("vnp_TransactionStatus", "00");
        parameters.put("vnp_SecureHash", signature(parameters));
        return parameters;
    }

    private String signature(Map<String, String> parameters) throws Exception {
        String query = parameters.entrySet().stream()
            .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
            .collect(java.util.stream.Collectors.joining("&"));
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(HASH_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return java.util.HexFormat.of().formatHex(mac.doFinal(query.getBytes(StandardCharsets.UTF_8)));
    }
}
