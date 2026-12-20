package com.toystore.service;

import com.mongodb.client.result.UpdateResult;
import com.toystore.form.CheckoutForm;
import com.toystore.model.Cart;
import com.toystore.model.Order;
import com.toystore.model.Toy;
import com.toystore.model.User;
import com.toystore.model.Voucher;
import com.toystore.model.Wallet;
import com.toystore.model.embedded.CartItem;
import com.toystore.model.embedded.CustomerSnapshot;
import com.toystore.model.embedded.OrderItem;
import com.toystore.repository.mongo.CartRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.VoucherRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock private MongoTemplate mongoTemplate;
    @Mock private CartRepository cartRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ToyRepository toyRepository;
    @Mock private UserRepository userRepository;
    @Mock private VoucherRepository voucherRepository;
    @Mock private WalletRepository walletRepository;
    @Mock private WalletTransactionRepository walletTransactionRepository;
    @Mock private DataSeederService dataSeederService;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> redisValues;
    @Mock private FlashSaleService flashSaleService;
    @InjectMocks private OrderService orderService;

    @Test
    void checkoutRejectsSecondBuyerWhenLastItemWasAlreadyTaken() {
        arrangeCheckoutFixtures();
        arrangeSaveStubs();
        when(cartRepository.findByUserCode("KH002")).thenReturn(Optional.of(cart("KH002")));
        when(userRepository.findByUserCode("KH002")).thenReturn(Optional.of(User.builder()
            .userCode("KH002").fullName("Customer 2").phone("0900000001").build()));
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenReturn(updated(), unchanged());

        assertEquals("HD007", orderService.checkout("KH001", checkoutForm("COD")).getOrderCode());
        assertThrows(IllegalArgumentException.class,
            () -> orderService.checkout("KH002", checkoutForm("COD")));

        ArgumentCaptor<Query> stockQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate, times(2))
            .updateFirst(stockQuery.capture(), any(Update.class), eq(Toy.class));
        Document filter = stockQuery.getAllValues().get(0).getQueryObject();
        assertEquals(1, filter.get("stock_quantity", Document.class).getInteger("$gte"));
        verify(orderRepository, times(1)).save(any(Order.class));
    }

    @Test
    void simultaneousBuyersCannotBothPurchaseTheLastUnit() throws Exception {
        arrangeConcurrentCheckouts();
        AtomicInteger stock = new AtomicInteger(1);
        Object stockLock = new Object();
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenAnswer(invocation -> {
                Query query = invocation.getArgument(0);
                Update update = invocation.getArgument(1);
                int required = query.getQueryObject().get("stock_quantity", Document.class).getInteger("$gte");
                int decrement = update.getUpdateObject().get("$inc", Document.class).getInteger("stock_quantity");
                synchronized (stockLock) {
                    if (stock.get() < required) return unchanged();
                    stock.addAndGet(decrement);
                    return updated();
                }
            });

        List<CheckoutOutcome> outcomes = runConcurrentCheckouts("KH001", "KH002", "COD");

        assertEquals(1, outcomes.stream().filter(outcome -> outcome.order() != null).count());
        assertEquals(1, outcomes.stream().filter(outcome ->
            outcome.error() instanceof IllegalArgumentException).count());
        assertEquals(0, stock.get());
        verify(orderRepository, times(1)).save(any(Order.class));
    }

    @Test
    void walletDebitUsesAtomicBalanceGuardAndRejectsInsufficientConcurrentDebit() {
        arrangeCheckoutFixtures();
        arrangeSaveStubs();
        when(cartRepository.findByUserCode("KH001"))
            .thenReturn(Optional.of(cart("KH001")), Optional.of(cart("KH001")));
        when(walletRepository.findByUserCode("KH001")).thenReturn(Optional.of(Wallet.builder()
            .walletCode("WAL_KH001").userCode("KH001").balance(50_000L).status("ACTIVE").build()));
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenReturn(updated(), updated());
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
            any(FindAndModifyOptions.class), eq(Wallet.class)))
            .thenReturn(Wallet.builder().balance(50_000L).build(), null);

        assertEquals("HD007", orderService.checkout("KH001", checkoutForm("WALLET")).getOrderCode());
        assertThrows(IllegalArgumentException.class,
            () -> orderService.checkout("KH001", checkoutForm("WALLET")));

        ArgumentCaptor<Query> walletQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate, times(2))
            .findAndModify(walletQuery.capture(), any(Update.class),
                any(FindAndModifyOptions.class), eq(Wallet.class));
        Document filter = walletQuery.getAllValues().get(1).getQueryObject();
        assertEquals(1_000L, filter.get("balance", Document.class).getLong("$gte"));
        verify(orderRepository, times(1)).save(any(Order.class));
    }

    @Test
    void simultaneousWalletPaymentsCannotOverdrawBalance() throws Exception {
        arrangeConcurrentCheckouts();
        when(walletRepository.findByUserCode("KH001")).thenReturn(Optional.of(Wallet.builder()
            .walletCode("WAL_KH001").userCode("KH001").balance(1_500L)
            .status("ACTIVE").build()));
        AtomicInteger stock = new AtomicInteger(2);
        Object stockLock = new Object();
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenAnswer(invocation -> {
                Query query = invocation.getArgument(0);
                Update update = invocation.getArgument(1);
                int required = query.getQueryObject().get("stock_quantity", Document.class).getInteger("$gte");
                int decrement = update.getUpdateObject().get("$inc", Document.class).getInteger("stock_quantity");
                synchronized (stockLock) {
                    if (stock.get() < required) return unchanged();
                    stock.addAndGet(decrement);
                    return updated();
                }
            });
        AtomicLong balance = new AtomicLong(1_500L);
        Object walletLock = new Object();
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
            any(FindAndModifyOptions.class), eq(Wallet.class)))
            .thenAnswer(invocation -> {
                Query query = invocation.getArgument(0);
                Update update = invocation.getArgument(1);
                long minimum = query.getQueryObject().get("balance", Document.class).getLong("$gte");
                long change = update.getUpdateObject().get("$inc", Document.class).getLong("balance");
                synchronized (walletLock) {
                    if (balance.get() < minimum) return null;
                    Wallet previousWallet = Wallet.builder().userCode("KH001")
                        .walletCode("WAL_KH001").balance(balance.get()).build();
                    balance.addAndGet(change);
                    return previousWallet;
                }
            });

        List<CheckoutOutcome> outcomes = runConcurrentCheckouts("KH001", "KH001", "WALLET");

        assertEquals(1, outcomes.stream().filter(outcome -> outcome.order() != null).count());
        assertEquals(1, outcomes.stream().filter(outcome ->
            outcome.error() instanceof IllegalArgumentException).count());
        assertEquals(500L, balance.get());
        verify(orderRepository, times(1)).save(any(Order.class));
    }

    @Test
    void simultaneousSuccessfulWalletPaymentsRecordCorrectSequentialBalances() throws Exception {
        arrangeConcurrentCheckouts();
        AtomicInteger stock = new AtomicInteger(2);
        Object stockLock = new Object();
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenAnswer(invocation -> {
                Query query = invocation.getArgument(0);
                Update update = invocation.getArgument(1);
                int required = query.getQueryObject().get("stock_quantity", Document.class).getInteger("$gte");
                int decrement = update.getUpdateObject().get("$inc", Document.class).getInteger("stock_quantity");
                synchronized (stockLock) {
                    if (stock.get() < required) return unchanged();
                    stock.addAndGet(decrement);
                    return updated();
                }
            });
        when(walletRepository.findByUserCode("KH001")).thenReturn(Optional.of(Wallet.builder()
            .walletCode("WAL_KH001").userCode("KH001").balance(2_500L)
            .status("ACTIVE").build()));
        AtomicLong balance = new AtomicLong(2_500L);
        Object walletLock = new Object();
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
            any(FindAndModifyOptions.class), eq(Wallet.class)))
            .thenAnswer(invocation -> {
                Query query = invocation.getArgument(0);
                Update update = invocation.getArgument(1);
                long minimum = query.getQueryObject().get("balance", Document.class).getLong("$gte");
                long change = update.getUpdateObject().get("$inc", Document.class).getLong("balance");
                synchronized (walletLock) {
                    if (balance.get() < minimum) return null;
                    Wallet previousWallet = Wallet.builder().userCode("KH001")
                        .walletCode("WAL_KH001").balance(balance.get()).build();
                    balance.addAndGet(change);
                    return previousWallet;
                }
            });

        runConcurrentCheckouts("KH001", "KH001", "WALLET");

        assertEquals(500L, balance.get());
        ArgumentCaptor<com.toystore.model.WalletTransaction> transactions =
            ArgumentCaptor.forClass(com.toystore.model.WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(transactions.capture());
        assertEquals(List.of(1_500L, 2_500L), transactions.getAllValues().stream()
            .map(com.toystore.model.WalletTransaction::getBalanceBefore).sorted().toList());
        assertEquals(List.of(500L, 1_500L), transactions.getAllValues().stream()
            .map(com.toystore.model.WalletTransaction::getBalanceAfter).sorted().toList());
    }

    @Test
    void checkoutRejectsVoucherWhenAtomicUsageLimitUpdateLosesRace() {
        arrangeCheckoutFixtures();
        when(voucherRepository.findByVoucherCode("SAVE")).thenReturn(Optional.of(Voucher.builder()
            .voucherCode("SAVE").isActive(true).endDate(new Date(System.currentTimeMillis() + 60_000))
            .minOrderValue(0L).usageLimit(1).usedCount(0).discountType("AMOUNT")
            .discountValue(500L).build()));
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenReturn(updated());
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Voucher.class)))
            .thenReturn(unchanged());

        assertThrows(IllegalArgumentException.class,
            () -> orderService.checkout("KH001", checkoutForm("COD", "SAVE")));

        ArgumentCaptor<Query> voucherQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).updateFirst(voucherQuery.capture(), any(Update.class), eq(Voucher.class));
        Document filter = voucherQuery.getValue().getQueryObject();
        assertEquals(1, filter.get("used_count", Document.class).getInteger("$lt"));
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void voucherPreviewUsesCheckoutPriceAndReturnsDiscountedTotalWithoutConsumingVoucher() {
        when(cartRepository.findByUserCode("KH001")).thenReturn(Optional.of(cart("KH001")));
        when(toyRepository.findByToyCode("TOY001")).thenReturn(Optional.of(Toy.builder()
            .toyCode("TOY001").name("Toy").status("AVAILABLE").salePrice(500_000L)
            .basePrice(500_000L).stockQuantity(1).build()));
        when(flashSaleService.reservedPrice("KH001", "TOY001", 1)).thenReturn(null);
        when(voucherRepository.findByVoucherCode("SAVE")).thenReturn(Optional.of(Voucher.builder()
            .voucherCode("SAVE").title("Giảm 10%").isActive(true)
            .endDate(new Date(System.currentTimeMillis() + 60_000))
            .minOrderValue(0L).usageLimit(10).usedCount(0).discountType("PERCENT")
            .discountValue(10L).build()));
        ReflectionTestUtils.setField(orderService, "freeShippingThreshold", 500_000L);
        ReflectionTestUtils.setField(orderService, "shippingFee", 30_000L);

        OrderService.VoucherQuote quote = orderService.previewVoucher("KH001", " save ");

        assertEquals("SAVE", quote.voucherCode());
        assertEquals(500_000L, quote.subtotal());
        assertEquals(0L, quote.shippingFee());
        assertEquals(50_000L, quote.discountAmount());
        assertEquals(450_000L, quote.totalAmount());
        verify(mongoTemplate, never()).updateFirst(any(Query.class), any(Update.class), eq(Voucher.class));
    }

    @Test
    void zeroAmountVnpayOrderIsRejectedBeforeReservingStock() {
        arrangeCheckoutFixtures();
        ReflectionTestUtils.setField(orderService, "vnpayEnabled", true);
        ReflectionTestUtils.setField(orderService, "vnpayTmnCode", "TEST");
        ReflectionTestUtils.setField(orderService, "vnpayHashSecret", "TEST_SECRET");
        when(toyRepository.findByToyCode("TOY001")).thenReturn(Optional.of(Toy.builder()
            .toyCode("TOY001").name("Toy").status("AVAILABLE").salePrice(500_000L)
            .basePrice(500_000L).stockQuantity(1).build()));
        when(voucherRepository.findByVoucherCode("FREE")).thenReturn(Optional.of(Voucher.builder()
            .voucherCode("FREE").isActive(true).endDate(new Date(System.currentTimeMillis() + 60_000))
            .minOrderValue(0L).usageLimit(1).usedCount(0).discountType("AMOUNT")
            .discountValue(500_000L).build()));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> orderService.checkout("KH001", checkoutForm("VNPAY", "FREE")));

        assertEquals("Đơn hàng 0đ không thể thanh toán qua VNPay.", exception.getMessage());
        verify(mongoTemplate, never()).updateFirst(any(Query.class), any(Update.class), eq(Toy.class));
    }

    @Test
    void customerCannotCancelAnotherCustomersOrder() {
        Order order = Order.builder().orderCode("HD001").status("PENDING")
            .customer(new CustomerSnapshot("KH001", "Customer", "0900000000", "", ""))
            .items(List.of(OrderItem.builder().toyCode("TOY001").quantity(1).build()))
            .paymentStatus("UNPAID").build();
        when(orderRepository.findByOrderCode("HD001")).thenReturn(Optional.of(order));

        assertThrows(IllegalArgumentException.class,
            () -> orderService.cancelOrder("HD001", "KH002", "Changed mind", false));

        verify(mongoTemplate, never()).updateFirst(any(Query.class), any(Update.class), eq(Order.class));
    }

    @Test
    void customerCannotReadAnotherCustomersOrder() {
        Order order = Order.builder().orderCode("HD001")
            .customer(new CustomerSnapshot("KH001", "Customer", "0900000000", "", ""))
            .build();
        when(orderRepository.findByOrderCode("HD001")).thenReturn(Optional.of(order));

        var exception = assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> orderService.requireCustomerOrder("HD001", "KH002"));

        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void secondCancellationDoesNotRestoreStockAgain() {
        Order order = Order.builder().orderCode("HD001").status("PENDING")
            .customer(new CustomerSnapshot("KH001", "Customer", "0900000000", "", ""))
            .items(List.of(OrderItem.builder().toyCode("TOY001").quantity(1).build()))
            .paymentStatus("UNPAID").build();
        Order cancelled = Order.builder().orderCode("HD001").status("CANCELLED")
            .customer(order.getCustomer()).items(order.getItems()).paymentStatus("UNPAID").build();
        when(orderRepository.findByOrderCode("HD001"))
            .thenReturn(Optional.of(order), Optional.of(cancelled), Optional.of(cancelled));
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Order.class)))
            .thenReturn(updated(), unchanged());
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Toy.class)))
            .thenReturn(updated());

        assertEquals("CANCELLED",
            orderService.cancelOrder("HD001", "KH001", "Changed mind", false).getStatus());
        assertThrows(IllegalArgumentException.class,
            () -> orderService.cancelOrder("HD001", "KH001", "Changed mind again", false));

        verify(mongoTemplate, times(1))
            .updateFirst(any(Query.class), any(Update.class), eq(Toy.class));
    }

    private void arrangeCheckoutFixtures() {
        when(redis.opsForValue()).thenReturn(redisValues);
        when(redisValues.setIfAbsent(anyString(), anyString(), any(java.time.Duration.class))).thenReturn(true);
        when(cartRepository.findByUserCode("KH001")).thenReturn(Optional.of(cart("KH001")));
        when(userRepository.findByUserCode("KH001")).thenReturn(Optional.of(User.builder()
            .userCode("KH001").fullName("Customer").phone("0900000000").build()));
        when(toyRepository.findByToyCode("TOY001")).thenReturn(Optional.of(Toy.builder()
            .toyCode("TOY001").name("Toy").status("AVAILABLE").salePrice(1_000L)
            .basePrice(1_000L).stockQuantity(1).build()));
        when(flashSaleService.reservedPrice(anyString(), eq("TOY001"), eq(1))).thenReturn(null);
    }

    private void arrangeSaveStubs() {
        when(dataSeederService.nextSequence("orders")).thenReturn(7L);
        when(orderRepository.save(any(Order.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(cartRepository.save(any(Cart.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void arrangeConcurrentCheckouts() {
        AtomicLong orderSequence = new AtomicLong(6);
        when(redis.opsForValue()).thenReturn(redisValues);
        when(redisValues.setIfAbsent(anyString(), anyString(), any(java.time.Duration.class))).thenReturn(true);
        when(dataSeederService.nextSequence("orders")).thenAnswer(invocation -> orderSequence.incrementAndGet());
        when(cartRepository.findByUserCode(anyString()))
            .thenAnswer(invocation -> Optional.of(cart(invocation.getArgument(0))));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findByUserCode(anyString()))
            .thenAnswer(invocation -> Optional.of(User.builder()
                .userCode(invocation.getArgument(0)).fullName("Customer")
                .phone("0900000000").build()));
        when(toyRepository.findByToyCode("TOY001")).thenReturn(Optional.of(Toy.builder()
            .toyCode("TOY001").name("Toy").status("AVAILABLE").salePrice(1_000L)
            .basePrice(1_000L).stockQuantity(2).build()));
        when(flashSaleService.reservedPrice(anyString(), eq("TOY001"), eq(1))).thenReturn(null);
        when(orderRepository.save(any(Order.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private List<CheckoutOutcome> runConcurrentCheckouts(String firstUser, String secondUser,
                                                         String paymentMethod) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<CheckoutOutcome> first = executor.submit(() ->
                awaitAndCheckout(firstUser, paymentMethod, ready, start));
            Future<CheckoutOutcome> second = executor.submit(() ->
                awaitAndCheckout(secondUser, paymentMethod, ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both buyers should reach the checkout barrier.");
            start.countDown();
            List<CheckoutOutcome> outcomes = new ArrayList<>();
            outcomes.add(first.get(10, TimeUnit.SECONDS));
            outcomes.add(second.get(10, TimeUnit.SECONDS));
            return outcomes;
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private CheckoutOutcome awaitAndCheckout(String userCode, String paymentMethod,
                                             CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to start concurrent checkouts.");
            }
            return new CheckoutOutcome(orderService.checkout(userCode, checkoutForm(paymentMethod)), null);
        } catch (Exception exception) {
            return new CheckoutOutcome(null, exception);
        }
    }

    private record CheckoutOutcome(Order order, Throwable error) {}

    private Cart cart(String userCode) {
        return Cart.builder().userCode(userCode).items(List.of(CartItem.builder()
            .toyCode("TOY001").toyName("Toy").quantity(1).build())).build();
    }

    private CheckoutForm checkoutForm(String method) {
        return checkoutForm(method, null);
    }

    private CheckoutForm checkoutForm(String method, String voucherCode) {
        CheckoutForm form = new CheckoutForm();
        form.setPaymentMethod(method);
        form.setVoucherCode(voucherCode);
        form.setRequestToken(UUID.randomUUID().toString());
        return form;
    }

    private UpdateResult updated() {
        return UpdateResult.acknowledged(1, 1L, null);
    }

    private UpdateResult unchanged() {
        return UpdateResult.acknowledged(0, 0L, null);
    }
}
