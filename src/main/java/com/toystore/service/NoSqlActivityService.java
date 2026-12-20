package com.toystore.service;

import com.datastax.oss.driver.api.core.CqlSession;
import com.toystore.model.Order;
import com.toystore.model.Toy;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ToyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class NoSqlActivityService {
    private static final ZoneId LOCAL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final CqlSession cqlSession;
    private final StringRedisTemplate redis;
    private final RedisTemplate<String, Object> objectRedis;
    private final ToyRepository toyRepository;
    private final OrderRepository orderRepository;
    private final GraphSyncService graphSyncService;
    private final FlashSaleService flashSaleService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        recordOrderStatus(event.orderCode(), event.fromStatus(), event.toStatus(),
            event.changedBy(), event.changedAt());
        if ("PENDING".equals(event.toStatus()) || "CANCELLED".equals(event.toStatus())) {
            try {
                Order order = orderRepository.findByOrderCode(event.orderCode()).orElseThrow();
                for (var item : order.getItems()) {
                    if (!Boolean.TRUE.equals(item.getFlashSale())) continue;
                    if ("PENDING".equals(event.toStatus())) {
                        flashSaleService.clearReservation(order.getCustomer().getUserCode(), item.getToyCode());
                    } else {
                        flashSaleService.restoreCapacity(item.getToyCode(), item.getQuantity());
                    }
                }
            } catch (Exception exception) {
                log.error("[Redis] Không đồng bộ được suất flash sale cho đơn {}: {}",
                    event.orderCode(), exception.getMessage(), exception);
            }
        }
        if ("COMPLETED".equals(event.toStatus())) {
            try {
                graphSyncService.sync();
            } catch (Exception exception) {
                log.error("[Neo4j] Không đồng bộ được đơn hoàn tất {}: {}",
                    event.orderCode(), exception.getMessage(), exception);
            }
            try {
                Order order = orderRepository.findByOrderCode(event.orderCode()).orElseThrow();
                for (var item : order.getItems()) {
                    Toy toy = toyRepository.findByToyCode(item.getToyCode()).orElse(null);
                    if (toy != null) {
                        objectRedis.opsForZSet().incrementScore(
                            "rank:bestseller", toy.getToyCode(), item.getQuantity());
                    }
                }
            } catch (Exception exception) {
                log.error("[Redis] Không đồng bộ được bestseller sau đơn {}: {}",
                    event.orderCode(), exception.getMessage(), exception);
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onGraphDataChanged(GraphDataChangedEvent event) {
        try {
            graphSyncService.sync();
        } catch (Exception exception) {
            log.error("[Neo4j] Đồng bộ đồ thị sau khi MongoDB commit thất bại: {}",
                exception.getMessage(), exception);
        }
    }

    public boolean recordOrderStatus(String orderCode, String fromStatus, String toStatus,
                                     String changedBy, Instant changedAt) {
        String identity = fromStatus == null ? "INITIAL" : fromStatus;
        UUID eventId = UUID.nameUUIDFromBytes(
            (orderCode + ":" + identity + ":" + toStatus).getBytes(StandardCharsets.UTF_8));
        try {
            cqlSession.execute("""
                INSERT INTO toystore_log.order_status_history
                (order_code, changed_at, event_id, from_status, to_status, changed_by, note)
                VALUES (?, ?, ?, ?, ?, ?, ?) IF NOT EXISTS
                """, orderCode, changedAt, eventId, fromStatus == null ? "" : fromStatus,
                toStatus, changedBy == null ? "" : changedBy,
                fromStatus == null ? "Tạo đơn hàng" : fromStatus + " → " + toStatus);
            return true;
        } catch (Exception exception) {
            log.error("[Cassandra] Không ghi được timeline đơn {}: {}",
                orderCode, exception.getMessage(), exception);
            return false;
        }
    }

    public List<OrderStatusView> orderTimeline(Order order) {
        try {
            var rows = cqlSession.execute("""
                SELECT changed_at, from_status, to_status, changed_by, note
                FROM toystore_log.order_status_history WHERE order_code = ?
                """, order.getOrderCode());
            List<OrderStatusView> entries = new ArrayList<>();
            rows.forEach(row -> entries.add(new OrderStatusView(
                row.getInstant("changed_at"), row.getString("from_status"),
                row.getString("to_status"), row.getString("changed_by"), row.getString("note"))));
            if (!entries.isEmpty()) return entries;
        } catch (Exception exception) {
            log.error("[Cassandra] Không đọc được timeline đơn {}: {}",
                order.getOrderCode(), exception.getMessage(), exception);
        }
        if (order.getStatusHistory() == null) return List.of();
        return order.getStatusHistory().stream()
            .filter(entry -> entry.getChangedAt() != null)
            .map(entry -> new OrderStatusView(entry.getChangedAt().toInstant(), entry.getFromStatus(),
                entry.getToStatus(), entry.getChangedBy(), entry.getNote()))
            .sorted(Comparator.comparing(OrderStatusView::changedAt).reversed())
            .toList();
    }

    public void recordProductView(String toyCode, String userCode) {
        Instant now = Instant.now();
        String day = LocalDate.ofInstant(now, LOCAL_ZONE).toString();
        try {
            cqlSession.execute("""
                INSERT INTO toystore_log.product_views_by_day
                (toy_code, day, viewed_at, event_id, user_code)
                VALUES (?, ?, ?, ?, ?) USING TTL 7776000
                """, toyCode, day, now, UUID.randomUUID(), userCode == null ? "" : userCode);
            cqlSession.execute("""
                UPDATE toystore_log.view_counts_by_day
                SET view_count = view_count + 1 WHERE day = ? AND toy_code = ?
                """, day, toyCode);
        } catch (Exception exception) {
            log.error("[Cassandra] Không ghi được lượt xem {}: {}",
                toyCode, exception.getMessage(), exception);
        }
        if (userCode == null || userCode.isBlank()) return;
        try {
            String key = "recent:" + userCode;
            redis.opsForList().remove(key, 0, toyCode);
            redis.opsForList().leftPush(key, toyCode);
            redis.opsForList().trim(key, 0, 9);
            redis.expire(key, java.time.Duration.ofDays(30));
        } catch (Exception exception) {
            log.error("[Redis] Không cập nhật được lịch sử xem của {}: {}",
                userCode, exception.getMessage(), exception);
        }
        try {
            cqlSession.execute("""
                INSERT INTO toystore_log.user_activity_by_month
                (user_code, month, event_time, event_id, action, target_code, detail)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, userCode, LocalDate.ofInstant(now, LOCAL_ZONE).toString().substring(0, 7),
                now, UUID.randomUUID(), "VIEW", toyCode, "Xem sản phẩm");
        } catch (Exception exception) {
            log.error("[Cassandra] Không ghi được hoạt động xem của {}: {}",
                userCode, exception.getMessage(), exception);
        }
    }

    public void recordSearch(String keyword, String userCode, int resultCount) {
        if (keyword == null || keyword.isBlank()) return;
        Instant now = Instant.now();
        String day = LocalDate.ofInstant(now, LOCAL_ZONE).toString();
        String term = keyword.trim().substring(0, Math.min(100, keyword.trim().length()));
        try {
            cqlSession.execute("""
                INSERT INTO toystore_log.search_logs_by_day
                (day, searched_at, event_id, keyword, user_code, result_count)
                VALUES (?, ?, ?, ?, ?, ?) USING TTL 2592000
                """, day, now, UUID.randomUUID(), term, userCode == null ? "" : userCode, resultCount);
        } catch (Exception exception) {
            log.error("[Cassandra] Không ghi được từ khóa tìm kiếm: {}",
                exception.getMessage(), exception);
        }
        try {
            redis.opsForZSet().incrementScore("rank:search", term.toLowerCase(), 1);
        } catch (Exception exception) {
            log.error("[Redis] Không cập nhật được thứ hạng tìm kiếm: {}",
                exception.getMessage(), exception);
        }
    }

    public record OrderStatusView(Instant changedAt, String fromStatus, String toStatus,
                                  String changedBy, String note) {}
}
