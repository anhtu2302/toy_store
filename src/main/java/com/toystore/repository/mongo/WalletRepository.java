package com.toystore.repository.mongo;

import com.toystore.model.Wallet;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface WalletRepository extends MongoRepository<Wallet, String> {
    Optional<Wallet> findByUserCode(String userCode);
    Optional<Wallet> findByWalletCode(String walletCode);
}
