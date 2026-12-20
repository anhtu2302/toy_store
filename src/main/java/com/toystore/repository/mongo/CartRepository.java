package com.toystore.repository.mongo;

import com.toystore.model.Cart;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface CartRepository extends MongoRepository<Cart, String> {
    Optional<Cart> findByUserCode(String userCode);
    void deleteByUserCode(String userCode);
}
