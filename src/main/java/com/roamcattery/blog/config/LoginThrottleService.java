package com.roamcattery.blog.config;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Service;

/**
 * 后台口令防爆破：同一来源在时间窗内最多尝试 MAX_FAILURES 次，超过后暂时拒绝登录。
 * 每次尝试在验证口令前原子预占一个计数，成功登录后清零，避免并发请求绕过限制。
 */
@Service
public class LoginThrottleService {

    private static final int MAX_FAILURES = 8;
    private static final long WINDOW_MILLIS = Duration.ofMinutes(15).toMillis();
    private static final int MAX_TRACKED_CLIENTS = 4096;

    private record Attempts(long windowStart, int failures) {
    }

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottleService(Clock clock) {
        this.clock = clock;
    }

    /**
     * 原子地占用一次尝试机会；返回 false 表示该来源已被暂时限制。
     */
    public boolean tryAcquire(String key) {
        if (key == null) {
            return true;
        }
        long now = clock.millis();
        AtomicBoolean allowed = new AtomicBoolean(true);
        attempts.compute(key, (k, current) -> {
            if (current == null || now - current.windowStart() >= WINDOW_MILLIS) {
                return new Attempts(now, 1);
            }
            if (current.failures() >= MAX_FAILURES) {
                allowed.set(false);
                return current;
            }
            return new Attempts(current.windowStart(), current.failures() + 1);
        });
        if (attempts.size() > MAX_TRACKED_CLIENTS) {
            attempts.entrySet().removeIf(entry -> now - entry.getValue().windowStart() >= WINDOW_MILLIS);
        }
        return allowed.get();
    }

    public boolean isBlocked(String key) {
        if (key == null) {
            return false;
        }
        Attempts current = attempts.get(key);
        if (current == null) {
            return false;
        }
        if (clock.millis() - current.windowStart() >= WINDOW_MILLIS) {
            attempts.remove(key, current);
            return false;
        }
        return current.failures() >= MAX_FAILURES;
    }

    public void clear(String key) {
        if (key != null) {
            attempts.remove(key);
        }
    }
}
