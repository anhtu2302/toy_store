package com.toystore.repository.mongo;

import com.toystore.model.WalletTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalletTransactionRepository extends MongoRepository<WalletTransaction, String> {
    Optional<WalletTransaction> findByTxnCode(String txnCode);
    List<WalletTransaction> findByUserCodeOrderByCreatedAtDesc(String userCode);
    Page<WalletTransaction> findByUserCodeOrderByCreatedAtDesc(String userCode, Pageable pageable);
    boolean existsByVnpTxnNo(String vnpTxnNo);
}
