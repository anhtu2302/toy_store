package com.toystore.repository.mongo;

import com.toystore.model.Toy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ToyRepository extends MongoRepository<Toy, String> {
    Optional<Toy> findByToyCode(String toyCode);
    Optional<Toy> findBySlug(String slug);
    List<Toy> findByStatus(String status);
    Page<Toy> findByStatus(String status, Pageable pageable);
    @Query("{'category.category_code': ?0, 'status': 'AVAILABLE'}")
    List<Toy> findByCategoryCode(String categoryCode);
    @Query("{'brand.brand_code': ?0, 'status': 'AVAILABLE'}")
    List<Toy> findByBrandCode(String brandCode);
    @Query("{'toy_code': {$in: ?0}}")
    List<Toy> findByToyCodeIn(List<String> toyCodes);
    List<Toy> findByStockQuantityLessThanAndStatus(int threshold, String status);
}
