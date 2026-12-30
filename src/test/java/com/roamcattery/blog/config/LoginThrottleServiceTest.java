package com.roamcattery.blog.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LoginThrottleServiceTest {

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @Test
    void allowsEightAttemptsThenBlocksUntilClear() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T00:00:00Z"));
        LoginThrottleService service = new LoginThrottleService(clock);
        for (int i = 0; i < 8; i++) {
            assertTrue(service.tryAcquire("203.0.113.7"), "attempt " + i);
        }
        assertFalse(service.tryAcquire("203.0.113.7"));
        assertTrue(service.isBlocked("203.0.113.7"));
        assertTrue(service.tryAcquire("203.0.113.8"), "other clients are independent");
        service.clear("203.0.113.7");
        assertTrue(service.tryAcquire("203.0.113.7"), "successful login clears counter");
    }

    @Test
    void windowExpiresAfterFifteenMinutes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T00:00:00Z"));
        LoginThrottleService service = new LoginThrottleService(clock);
        for (int i = 0; i < 8; i++) {
            assertTrue(service.tryAcquire("client"));
        }
        assertFalse(service.tryAcquire("client"));
        clock.advance(Duration.ofMinutes(15));
        assertFalse(service.isBlocked("client"));
        assertTrue(service.tryAcquire("client"));
    }

    @Test
    void concurrentAttemptsCannotExceedLimit() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T00:00:00Z"));
        LoginThrottleService service = new LoginThrottleService(clock);
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    if (service.tryAcquire("concurrent-client")) {
                        allowed.incrementAndGet();
                    }
                });
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
        } finally {
            pool.shutdown();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertEquals(8, allowed.get());
    }
}
