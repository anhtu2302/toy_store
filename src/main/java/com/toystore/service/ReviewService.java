package com.toystore.service;

import com.toystore.form.ReviewForm;
import com.toystore.model.Order;
import com.toystore.model.Review;
import com.toystore.model.Toy;
import com.toystore.model.embedded.OrderItem;
import com.toystore.model.embedded.RatingSummary;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.ToyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Date;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ReviewService {

    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final ToyRepository toyRepository;
    private final MongoTemplate mongoTemplate;
    private final DataSeederService dataSeederService;
    private final AccountService accountService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public Review create(String userCode, ReviewForm form) {
        Order order = orderRepository.findByOrderCode(form.getOrderCode())
            .filter(item -> "COMPLETED".equals(item.getStatus()))
            .filter(item -> item.getCustomer() != null && userCode.equals(item.getCustomer().getUserCode()))
            .orElseThrow(() -> new IllegalArgumentException("Chỉ người mua mới có thể đánh giá đơn đã hoàn tất."));
        boolean purchased = order.getItems().stream()
            .anyMatch(item -> form.getToyCode().equals(item.getToyCode()));
        if (!purchased) {
            throw new IllegalArgumentException("Sản phẩm không thuộc đơn hàng đã chọn.");
        }
        if (reviewRepository.existsByUserCodeAndToyCode(userCode, form.getToyCode())) {
            throw new IllegalArgumentException("Bạn đã đánh giá sản phẩm này.");
        }
        Toy toy = toyRepository.findByToyCode(form.getToyCode())
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm."));
        Review review = reviewRepository.save(Review.builder()
            .reviewCode(String.format(Locale.ROOT, "REV%03d", dataSeederService.nextSequence("reviews")))
            .toyCode(toy.getToyCode())
            .orderCode(order.getOrderCode())
            .userCode(userCode)
            .fullName(accountService.requireUser(userCode).getFullName())
            .rating(form.getRating())
            .comment(form.getComment().trim())
            .status("VISIBLE")
            .createdAt(new Date())
            .build());
        recalculateRating(toy.getToyCode());
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        return review;
    }

    @Transactional
    public void setVisibility(String reviewCode, boolean visible) {
        Review review = reviewRepository.findByReviewCode(reviewCode)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đánh giá."));
        review.setStatus(visible ? "VISIBLE" : "HIDDEN");
        reviewRepository.save(review);
        recalculateRating(review.getToyCode());
        eventPublisher.publishEvent(new GraphDataChangedEvent());
    }

    public void recalculateRating(String toyCode) {
        List<Review> visible = reviewRepository.findByToyCodeOrderByCreatedAtDesc(toyCode).stream()
            .filter(review -> review.getStatus() == null || "VISIBLE".equals(review.getStatus()))
            .toList();
        double average = visible.stream().mapToInt(Review::getRating).average().orElse(0.0);
        mongoTemplate.updateFirst(
            Query.query(Criteria.where("toy_code").is(toyCode)),
            new Update().set("rating_summary", new RatingSummary(average, visible.size())),
            Toy.class
        );
    }
}
