package com.toystore.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final StringRedisTemplate redisTemplate;

    @Value("${toystore.security.max-login-attempts:5}")
    private int maxAttempts;

    @Value("${toystore.security.lockout-duration-seconds:300}")
    private long lockDurationSeconds;

    public boolean isBlocked(String identifier, String remoteAddress) {
        String value = redisTemplate.opsForValue().get(key(identifier, remoteAddress));
        return value != null && parseAttempts(value) >= maxAttempts;
    }

    public long remainingSeconds(String identifier, String remoteAddress) {
        Long ttl = redisTemplate.getExpire(key(identifier, remoteAddress), TimeUnit.SECONDS);
        return ttl == null || ttl < 0 ? lockDurationSeconds : ttl;
    }

    public long recordFailure(String identifier, String remoteAddress) {
        String key = key(identifier, remoteAddress);
        Long attempts = redisTemplate.opsForValue().increment(key);
        if (attempts == null) {
            throw new IllegalStateException("Không thể cập nhật giới hạn đăng nhập trong Redis.");
        }
        if (attempts == 1) {
            redisTemplate.expire(key, Duration.ofSeconds(lockDurationSeconds));
        }
        return attempts;
    }

    public void clear(String identifier, String remoteAddress) {
        redisTemplate.delete(key(identifier, remoteAddress));
    }

    private String key(String identifier, String remoteAddress) {
        String normalized = identifier == null ? "" : identifier.trim().toLowerCase(Locale.ROOT);
        String address = remoteAddress == null ? "unknown" : remoteAddress;
        return "ratelimit:login:" + normalized + ":" + address;
    }

    private int parseAttempts(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Giá trị giới hạn đăng nhập trong Redis không hợp lệ.", e);
        }
    }
}
