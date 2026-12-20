package com.toystore.service;

import com.datastax.oss.driver.api.core.CqlSession;
import com.toystore.model.Order;
import com.toystore.repository.mongo.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class NoSqlDemoService {
    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final RedisTemplate<String, Object> objectRedis;
    private final Neo4jClient neo4j;
    private final CqlSession cassandra;
    private final OrderRepository orderRepository;

    public Map<String, String> connectionStatuses() {
        Map<String, String> statuses = new LinkedHashMap<>();
        check(statuses, "MongoDB", () -> mongo.getDb().runCommand(new org.bson.Document("ping", 1)));
        checkRedis(statuses);
        check(statuses, "Neo4j", () -> neo4j.query("RETURN 1 AS ok").fetch().one()
            .orElseThrow(() -> new IllegalStateException("Không nhận được kết quả")));
        check(statuses, "Cassandra", () -> {
            if (cassandra.execute("SELECT release_version FROM system.local").one() == null) {
                throw new IllegalStateException("Không nhận được kết quả");
            }
        });
        return statuses;
    }

    public List<String> predefinedQueryResults() {
        List<String> results = new ArrayList<>();
        try {
            Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.group("status").count().as("count"),
                Aggregation.project("count").and("_id").as("status"));
            AggregationResults<Map> groups = mongo.aggregate(aggregation, "orders", Map.class);
            results.add("MongoDB aggregation orders by status: " + groups.getMappedResults());
        } catch (Exception exception) {
            results.add("MongoDB aggregation lỗi: truy vấn hiện không khả dụng.");
            log.error("[MongoDB] Truy vấn minh họa lỗi: {}", exception.getMessage(), exception);
        }
        try {
            Long ttl = redis.getExpire("rank:bestseller");
            var top = objectRedis.opsForZSet().reverseRangeWithScores("rank:bestseller", 0, 4);
            results.add("Redis ZSET rank:bestseller (TTL " + ttl + "s): " + top);
        } catch (Exception exception) {
            results.add("Redis ZSET lỗi: truy vấn hiện không khả dụng.");
            log.error("[Redis] Truy vấn minh họa lỗi: {}", exception.getMessage(), exception);
        }
        try {
            var graph = neo4j.query("MATCH (t:Toy) RETURN t.toyCode AS toyCode, t.name AS name LIMIT 5")
                .fetch().all();
            results.add("Neo4j Cypher MATCH Toy LIMIT 5: " + graph);
        } catch (Exception exception) {
            results.add("Neo4j query lỗi: truy vấn hiện không khả dụng.");
            log.error("[Neo4j] Truy vấn minh họa lỗi: {}", exception.getMessage(), exception);
        }
        try {
            var rows = cassandra.execute("""
                SELECT changed_at, from_status, to_status, changed_by
                FROM toystore_log.order_status_history WHERE order_code = 'HD001' LIMIT 5
                """);
            List<String> events = new ArrayList<>();
            rows.forEach(row -> events.add(row.getInstant("changed_at") + " "
                + row.getString("from_status") + " → " + row.getString("to_status")
                + " (" + row.getString("changed_by") + ")"));
            results.add("Cassandra partition order_status_history(HD001): " + events);
        } catch (Exception exception) {
            results.add("Cassandra CQL lỗi: truy vấn hiện không khả dụng.");
            log.error("[Cassandra] Truy vấn minh họa lỗi: {}", exception.getMessage(), exception);
        }
        return results;
    }

    public List<Map<String, Object>> dailyViewCounts() {
        String day = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();
        try {
            var rows = cassandra.execute(
                "SELECT toy_code, view_count FROM toystore_log.view_counts_by_day WHERE day = ?", day);
            List<Map<String, Object>> values = new ArrayList<>();
            rows.forEach(row -> {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("toyCode", row.getString("toy_code"));
                entry.put("count", row.getLong("view_count"));
                values.add(entry);
            });
            values.sort((left, right) -> Long.compare(
                (long) right.get("count"), (long) left.get("count")));
            return values.stream().limit(10).toList();
        } catch (Exception exception) {
            log.error("[Cassandra] Không đọc được view_counts_by_day: {}",
                exception.getMessage(), exception);
            return List.of();
        }
    }

    public List<Map<String, Object>> dailySearchKeywords() {
        String day = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();
        try {
            var rows = cassandra.execute(
                "SELECT keyword, result_count FROM toystore_log.search_logs_by_day WHERE day = ?", day);
            Map<String, Integer> counts = new LinkedHashMap<>();
            Map<String, Integer> results = new LinkedHashMap<>();
            rows.forEach(row -> {
                String keyword = row.getString("keyword");
                if (keyword != null) {
                    counts.merge(keyword, 1, Integer::sum);
                    results.put(keyword, row.getInt("result_count"));
                }
            });
            return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(10)
                .map(entry -> {
                    Map<String, Object> value = new LinkedHashMap<>();
                    value.put("keyword", entry.getKey());
                    value.put("count", entry.getValue());
                    value.put("results", results.get(entry.getKey()));
                    return value;
                }).toList();
        } catch (Exception exception) {
            log.error("[Cassandra] Không đọc được search_logs_by_day: {}",
                exception.getMessage(), exception);
            return List.of();
        }
    }

    public List<Order> recentOrders() {
        return orderRepository.findAll(org.springframework.data.domain.Sort.by(
            org.springframework.data.domain.Sort.Direction.DESC, "orderDate")).stream().limit(6).toList();
    }

    private void check(Map<String, String> statuses, String name, Runnable operation) {
        try {
            operation.run();
            statuses.put(name, "UP");
        } catch (Exception exception) {
            statuses.put(name, "DOWN");
            log.warn("[NoSQL demo] {} kiểm tra thất bại: {}", name, exception.getMessage());
        }
    }

    private void checkRedis(Map<String, String> statuses) {
        try {
            String pong = redis.execute((RedisCallback<String>) connection -> connection.ping());
            statuses.put("Redis", "PONG".equalsIgnoreCase(pong) ? "UP" : "DOWN");
        } catch (Exception exception) {
            statuses.put("Redis", "DOWN");
            log.warn("[Redis] Health check thất bại: {}", exception.getMessage());
        }
    }
}
