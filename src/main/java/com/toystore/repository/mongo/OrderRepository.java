package com.toystore.repository.mongo;

import com.toystore.model.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends MongoRepository<Order, String> {
    Optional<Order> findByOrderCode(String orderCode);
    boolean existsByVnpTxnNo(String vnpTxnNo);
    @Query("{'customer.user_code': ?0}")
    List<Order> findByCustomerUserCode(String userCode);
    @Query("{'customer.user_code': ?0}")
    Page<Order> findByCustomerUserCode(String userCode, Pageable pageable);
    @Query("{'status': ?0}")
    List<Order> findByStatus(String status);
    @Query("{'status': ?0}")
    Page<Order> findByStatus(String status, Pageable pageable);
    @Query("{'payment_method': 'VNPAY', 'payment_status': 'UNPAID'}")
    List<Order> findPendingVnpayOrders();
}
