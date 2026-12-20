package com.toystore.repository.mongo;

import com.toystore.model.Voucher;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface VoucherRepository extends MongoRepository<Voucher, String> {
    Optional<Voucher> findByVoucherCode(String voucherCode);
    List<Voucher> findByIsActive(Boolean isActive);
}
