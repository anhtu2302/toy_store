package com.toystore.service;

import com.toystore.model.Toy;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class FlashSaleService {
    private static final DefaultRedisScript<Long> RESERVE_SCRIPT = new DefaultRedisScript<>("""
        local ttl = redis.call('TTL', KEYS[1])
        if ttl <= 0 then return -1 end
        local remaining = tonumber(redis.call('GET', KEYS[1]))
        if not remaining or remaining <= 0 then return -2 end
        local after = redis.call('DECR', KEYS[1])
        redis.call('INCR', KEYS[2])
        redis.call('EXPIRE', KEYS[2], ttl)
        return after
        """, Long.class);
    private static final DefaultRedisScript<Long> ROLLBACK_RESERVE_SCRIPT = new DefaultRedisScript<>("""
        if redis.call('EXISTS', KEYS[1]) == 1 then redis.call('INCR', KEYS[1]) end
        if redis.call('EXISTS', KEYS[2]) == 1 then
            local count = tonumber(redis.call('GET', KEYS[2]))
            if count and count > 0 then redis.call('DECR', KEYS[2]) end
        end
        return 1
        """, Long.class);
    private static final DefaultRedisScript<Long> RESTORE_CAPACITY_SCRIPT = new DefaultRedisScript<>("""
        if redis.call('TTL', KEYS[1]) <= 0 then return 0 end
        return redis.call('INCRBY', KEYS[1], ARGV[1])
        """, Long.class);

    private final StringRedisTemplate redis;
    private final ToyRepository toyRepository;
    private final CartService cartService;

    public void start(String toyCode, long price, int units, int durationMinutes) {
        Toy toy = toyRepository.findByToyCode(toyCode)
            .filter(item -> "AVAILABLE".equals(item.getStatus()))
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm đang bán."));
        if (price >= toy.getSalePrice() || price <= 0) {
            throw new IllegalArgumentException("Giá flash sale phải thấp hơn giá bán hiện tại.");
        }
        if (units > toy.getStockQuantity() || durationMinutes > 1440) {
            throw new IllegalArgumentException("Số suất vượt tồn kho hoặc thời lượng vượt quá 24 giờ.");
        }
        Duration ttl = Duration.ofMinutes(durationMinutes);
        redis.opsForValue().set(key(toyCode, "price"), Long.toString(price), ttl);
        redis.opsForValue().set(key(toyCode, "remaining"), Integer.toString(units), ttl);
        redis.opsForValue().set(key(toyCode, "ends"), Instant.now().plus(ttl).toString(), ttl);
    }

    public Reservation reserve(String toyCode, String userCode) {
        String price = redis.opsForValue().get(key(toyCode, "price"));
        String ends = redis.opsForValue().get(key(toyCode, "ends"));
        if (price == null || ends == null) throw new IllegalArgumentException("Flash sale đã kết thúc.");
        Long remaining = redis.execute(RESERVE_SCRIPT,
            List.of(key(toyCode, "remaining"), reservationKey(toyCode, userCode)));
        if (remaining == null || remaining == -1) {
            throw new IllegalArgumentException("Flash sale đã kết thúc.");
        }
        if (remaining == -2) {
            throw new IllegalArgumentException("Flash sale đã hết suất.");
        }
        try {
            cartService.addItem(userCode, toyCode, 1);
        } catch (RuntimeException exception) {
            redis.execute(ROLLBACK_RESERVE_SCRIPT,
                List.of(key(toyCode, "remaining"), reservationKey(toyCode, userCode)));
            throw exception;
        }
        return new Reservation(toyCode, Long.parseLong(price), remaining, Instant.parse(ends));
    }

    public Long reservedPrice(String userCode, String toyCode, int quantity) {
        String reservedValue = redis.opsForValue().get(reservationKey(toyCode, userCode));
        if (reservedValue == null) return null;
        int reserved = Integer.parseInt(reservedValue);
        if (reserved < quantity) {
            throw new IllegalArgumentException("Giỏ hàng vượt số suất flash sale đã giữ cho sản phẩm " + toyCode + ".");
        }
        String price = redis.opsForValue().get(key(toyCode, "price"));
        return price == null ? null : Long.parseLong(price);
    }

    public void clearReservation(String userCode, String toyCode) {
        redis.delete(reservationKey(toyCode, userCode));
    }

    public void restoreCapacity(String toyCode, int quantity) {
        redis.execute(RESTORE_CAPACITY_SCRIPT, List.of(key(toyCode, "remaining")),
            Integer.toString(quantity));
    }

    public List<FlashSaleOffer> activeOffers() {
        Set<String> keys = redis.keys("flashsale:*:price");
        if (keys == null || keys.isEmpty()) return List.of();
        List<FlashSaleOffer> offers = new ArrayList<>();
        for (String key : keys) {
            String toyCode = key.substring("flashsale:".length(), key.length() - ":price".length());
            String price = redis.opsForValue().get(key);
            String remaining = redis.opsForValue().get(key(toyCode, "remaining"));
            Long ttl = redis.getExpire(key);
            Toy toy = toyRepository.findByToyCode(toyCode).orElse(null);
            if (price != null && remaining != null && ttl != null && ttl > 0 && toy != null) {
                offers.add(new FlashSaleOffer(toy, Long.parseLong(price),
                    Integer.parseInt(remaining), ttl));
            }
        }
        return offers;
    }

    private String key(String toyCode, String property) {
        return "flashsale:" + toyCode + ":" + property;
    }

    private String reservationKey(String toyCode, String userCode) {
        return "flashsale:" + toyCode + ":reserved:" + userCode;
    }

    public record Reservation(String toyCode, long price, long remaining, Instant endsAt) {}
    public record FlashSaleOffer(Toy toy, long price, int remaining, long ttlSeconds) {}
}
