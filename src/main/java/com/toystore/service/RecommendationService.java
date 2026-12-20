package com.toystore.service;

import com.toystore.model.Toy;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.neo4j.ToyNodeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
@Slf4j
@RequiredArgsConstructor
public class RecommendationService {
    private final ToyNodeRepository toyNodeRepository;
    private final ToyRepository toyRepository;
    private final ToyCatalogService catalogService;
    private final StringRedisTemplate redis;
    private final RedisTemplate<String, Object> objectRedis;

    public List<Toy> forCustomer(String userCode, int limit) {
        if (userCode != null && !userCode.isBlank()) {
            try {
                List<Toy> graph = resolve(toyNodeRepository.findRecommendedForCustomer(userCode, limit));
                if (!graph.isEmpty()) return graph;
            } catch (Exception exception) {
                log.warn("[Neo4j] Không lấy được gợi ý cho {}: {}", userCode, exception.getMessage());
            }
        }
        return bestSellers(limit);
    }

    public List<Toy> boughtTogether(String toyCode, int limit) {
        try {
            List<Toy> graph = resolve(toyNodeRepository.findFrequentlyBoughtTogether(toyCode, limit));
            if (!graph.isEmpty()) return graph;
        } catch (Exception exception) {
            log.warn("[Neo4j] Không lấy được sản phẩm mua cùng {}: {}", toyCode, exception.getMessage());
        }
        return bestSellers(limit).stream().filter(toy -> !toyCode.equals(toy.getToyCode())).limit(limit).toList();
    }

    public List<Toy> similarByCategory(String toyCode, int limit) {
        try {
            List<Toy> graph = resolve(toyNodeRepository.findSimilarByCategory(toyCode, limit));
            if (!graph.isEmpty()) return graph;
        } catch (Exception exception) {
            log.warn("[Neo4j] Không lấy được sản phẩm tương tự {}: {}", toyCode, exception.getMessage());
        }
        return bestSellers(limit).stream().filter(toy -> !toyCode.equals(toy.getToyCode())).limit(limit).toList();
    }

    public List<Toy> recent(String userCode, int limit) {
        if (userCode == null || userCode.isBlank()) return List.of();
        try {
            List<String> codes = redis.opsForList().range("recent:" + userCode, 0, Math.max(0, limit - 1));
            if (codes == null || codes.isEmpty()) return List.of();
            return toyRepository.findByToyCodeIn(codes).stream()
                .filter(toy -> "AVAILABLE".equals(toy.getStatus()))
                .sorted(java.util.Comparator.comparingInt(toy -> codes.indexOf(toy.getToyCode())))
                .toList();
        } catch (Exception exception) {
            log.warn("[Redis] Không đọc được lịch sử xem: {}", exception.getMessage());
            return List.of();
        }
    }

    public List<Toy> bestSellers(int limit) {
        try {
            List<String> ranked = objectRedis.opsForZSet()
                .reverseRange("rank:bestseller", 0, Math.max(0, limit - 1)).stream()
                .filter(Objects::nonNull).map(String::valueOf).toList();
            List<Toy> fromRedis = ranked.isEmpty() ? List.of() : toyRepository.findByToyCodeIn(ranked).stream()
                .filter(toy -> "AVAILABLE".equals(toy.getStatus()))
                .sorted(java.util.Comparator.comparingInt(toy -> ranked.indexOf(toy.getToyCode())))
                .toList();
            if (!fromRedis.isEmpty()) return fromRedis;
        } catch (Exception exception) {
            log.warn("[Redis] Không đọc được bestseller, chuyển sang MongoDB: {}", exception.getMessage());
        }
        return catalogService.findAvailableBySort("best-selling", limit);
    }

    private List<Toy> resolve(List<com.toystore.neo4j.node.ToyNode> nodes) {
        List<String> codes = nodes.stream().map(com.toystore.neo4j.node.ToyNode::getToyCode).toList();
        if (codes.isEmpty()) return List.of();
        return toyRepository.findByToyCodeIn(codes).stream()
            .filter(toy -> "AVAILABLE".equals(toy.getStatus()))
            .sorted(java.util.Comparator.comparingInt(toy -> codes.indexOf(toy.getToyCode())))
            .toList();
    }
}
