package com.toystore.repository.mongo;

import com.toystore.model.Brand;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface BrandRepository extends MongoRepository<Brand, String> {
    Optional<Brand> findByBrandCode(String brandCode);
    List<Brand> findByIsActive(Boolean isActive);
}
