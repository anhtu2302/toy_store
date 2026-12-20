package com.toystore.repository.mongo;

import com.toystore.model.Review;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReviewRepository extends MongoRepository<Review, String> {
    Optional<Review> findByReviewCode(String reviewCode);
    List<Review> findByToyCodeAndStatusOrderByCreatedAtDesc(String toyCode, String status);
    List<Review> findByToyCodeOrderByCreatedAtDesc(String toyCode);
    List<Review> findByUserCode(String userCode);
    Optional<Review> findByUserCodeAndToyCode(String userCode, String toyCode);
    boolean existsByUserCodeAndToyCode(String userCode, String toyCode);
}
