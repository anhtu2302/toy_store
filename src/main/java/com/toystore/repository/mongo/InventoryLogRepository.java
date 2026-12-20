package com.toystore.repository.mongo;

import com.toystore.model.InventoryLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface InventoryLogRepository extends MongoRepository<InventoryLog, String> {
    Optional<InventoryLog> findByLogCode(String logCode);
    Page<InventoryLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
