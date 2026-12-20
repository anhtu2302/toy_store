package com.toystore.service;

import com.toystore.model.User;
import com.toystore.model.Wallet;
import com.toystore.model.WalletTransaction;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.time.Duration;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final MongoTemplate mongoTemplate;
    private final DataSeederService dataSeederService;
    private final StringRedisTemplate redis;

    @Value("${toystore.wallet.min-topup:10000}")
    private long minTopUp;

    @Value("${toystore.wallet.max-topup:20000000}")
    private long maxTopUp;

    @Transactional
    public WalletTransaction directTopUp(String userCode, long amount, String requestToken) {
        String token;
        try {
            token = java.util.UUID.fromString(requestToken).toString();
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Phiên nạp tiền không hợp lệ. Hãy tải lại trang.");
        }
        String key = "idempotency:topup:" + userCode + ":" + token;
        Boolean acquired = redis.opsForValue().setIfAbsent(key, "PROCESSING", Duration.ofMinutes(10));
        if (!Boolean.TRUE.equals(acquired)) {
            String txnCode = redis.opsForValue().get(key);
            if (txnCode != null && !"PROCESSING".equals(txnCode)) {
                return transactionRepository.findByTxnCode(txnCode)
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy giao dịch nạp trước đó."));
            }
            throw new IllegalArgumentException("Yêu cầu nạp tiền đang được xử lý. Vui lòng chờ.");
        }
        try {
            WalletTransaction transaction = createTopUp(userCode, amount);
            redis.opsForValue().set(key, transaction.getTxnCode(), Duration.ofHours(24));
            return transaction;
        } catch (RuntimeException exception) {
            redis.delete(key);
            throw exception;
        }
    }

    private WalletTransaction createTopUp(String userCode, long amount) {
        if (amount < minTopUp || amount > maxTopUp) {
            throw new IllegalArgumentException("Số tiền nạp phải từ "
                + minTopUp + "đ đến " + maxTopUp + "đ.");
        }
        User user = userRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        Wallet wallet = walletRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalArgumentException("Tài khoản chưa có ví."));
        Wallet previousWallet = mongoTemplate.findAndModify(
                Query.query(Criteria.where("user_code").is(userCode).and("status").is("ACTIVE")),
                new Update().inc("balance", amount).set("updated_at", new Date()),
                FindAndModifyOptions.options().returnNew(false),
                Wallet.class);
        if (previousWallet == null) {
            throw new IllegalArgumentException("Ví đang không hoạt động.");
        }
        long before = previousWallet.getBalance() == null ? 0L : previousWallet.getBalance();
        return transactionRepository.save(WalletTransaction.builder()
            .txnCode(String.format(Locale.ROOT, "WTXN_%03d",
                dataSeederService.nextSequence("wallet_transactions")))
            .walletCode(wallet.getWalletCode())
            .userCode(userCode)
            .type("TOP_UP")
            .method("DIRECT")
            .amount(amount)
            .balanceBefore(before)
            .balanceAfter(Math.addExact(before, amount))
            .note("Nạp tiền trực tiếp (demo)")
            .createdAt(new Date())
            .build());
    }
}
