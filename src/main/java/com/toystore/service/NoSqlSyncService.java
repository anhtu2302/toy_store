package com.toystore.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toystore.model.Order;
import com.toystore.model.Toy;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ToyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@Slf4j
@RequiredArgsConstructor
public class NoSqlSyncService {
    private final GraphSyncService graphSyncService;
    private final NoSqlActivityService activityService;
    private final ToyRepository toyRepository;
    private final OrderRepository orderRepository;
    private final CategoryRepository categoryRepository;
    private final RedisTemplate<String, Object> redis;
    private final StringRedisTemplate stringRedis;
    private final ObjectMapper objectMapper;

    public String synchronize() {
        graphSyncService.sync();
        synchronizeRedis();
        int failures = synchronizeOrderTimelines();
        return failures == 0
            ? "Đã đồng bộ Neo4j, Redis và lịch sử Cassandra từ MongoDB."
            : "Neo4j và Redis đã đồng bộ; còn " + failures
                + " sự kiện Cassandra chưa ghi được (xem log rồi thử đồng bộ lại).";
    }

    private void synchronizeRedis() {
        redis.delete("rank:bestseller");
        for (Toy toy : toyRepository.findAll()) {
            redis.opsForZSet().add("rank:bestseller", toy.getToyCode(),
                toy.getSoldCount() == null ? 0 : toy.getSoldCount());
        }
        try {
            stringRedis.opsForValue().set("cache:categories",
                objectMapper.writeValueAsString(categoryRepository.findByIsActive(true)),
                Duration.ofHours(24));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Không thể tạo cache danh mục.", exception);
        }
    }

    private int synchronizeOrderTimelines() {
        int failures = 0;
        for (Order order : orderRepository.findAll()) {
            if (order.getStatusHistory() == null) continue;
            for (var entry : order.getStatusHistory()) {
                if (entry.getChangedAt() == null) {
                    failures++;
                    continue;
                }
                if (!activityService.recordOrderStatus(order.getOrderCode(), entry.getFromStatus(),
                        entry.getToStatus(), entry.getChangedBy(), entry.getChangedAt().toInstant())) {
                    failures++;
                }
            }
        }
        return failures;
    }
}
