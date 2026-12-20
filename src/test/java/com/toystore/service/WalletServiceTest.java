package com.toystore.service;

import com.toystore.model.User;
import com.toystore.model.Wallet;
import com.toystore.model.WalletTransaction;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {
    @Mock private WalletRepository walletRepository;
    @Mock private WalletTransactionRepository transactionRepository;
    @Mock private UserRepository userRepository;
    @Mock private MongoTemplate mongoTemplate;
    @Mock private DataSeederService dataSeederService;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> values;
    @InjectMocks private WalletService walletService;

    @Test
    void successiveTopUpsRecordTheActualBalanceBeforeAndAfterEachCredit() {
        ReflectionTestUtils.setField(walletService, "minTopUp", 10_000L);
        ReflectionTestUtils.setField(walletService, "maxTopUp", 20_000_000L);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(java.time.Duration.class)))
            .thenReturn(true, true);
        when(userRepository.findByUserCode("KH001"))
            .thenReturn(Optional.of(User.builder().userCode("KH001").build()));
        when(walletRepository.findByUserCode("KH001")).thenReturn(Optional.of(Wallet.builder()
            .userCode("KH001").walletCode("WAL_KH001").balance(0L).status("ACTIVE").build()));
        when(dataSeederService.nextSequence("wallet_transactions")).thenReturn(1L, 2L);
        when(transactionRepository.save(any(WalletTransaction.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        AtomicLong balance = new AtomicLong();
        Object walletLock = new Object();
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
            any(FindAndModifyOptions.class), eq(Wallet.class)))
            .thenAnswer(invocation -> {
                Update update = invocation.getArgument(1);
                long credit = ((Number) update.getUpdateObject().get("$inc", org.bson.Document.class)
                    .get("balance")).longValue();
                synchronized (walletLock) {
                    Wallet previous = Wallet.builder().userCode("KH001")
                        .walletCode("WAL_KH001").balance(balance.get()).build();
                    balance.addAndGet(credit);
                    return previous;
                }
            });

        walletService.directTopUp("KH001", 10_000L, UUID.randomUUID().toString());
        walletService.directTopUp("KH001", 20_000L, UUID.randomUUID().toString());

        assertEquals(30_000L, balance.get());
        ArgumentCaptor<WalletTransaction> transactions = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(transactionRepository, times(2)).save(transactions.capture());
        assertEquals(0L, transactions.getAllValues().get(0).getBalanceBefore());
        assertEquals(10_000L, transactions.getAllValues().get(0).getBalanceAfter());
        assertEquals(10_000L, transactions.getAllValues().get(1).getBalanceBefore());
        assertEquals(30_000L, transactions.getAllValues().get(1).getBalanceAfter());
    }
}
