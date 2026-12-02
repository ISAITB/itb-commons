package eu.europa.ec.itb.validation.commons.war.auth;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CaffeineNonceRegistryTest {

    @Test
    void testReplayDetected() {
        var registry = new CaffeineNonceRegistry();
        assertTrue(registry.register("n1", Duration.ofMinutes(1)));
        assertFalse(registry.register("n1", Duration.ofMinutes(1)));
        assertTrue(registry.register("n2", Duration.ofMinutes(1)));
    }

    @Test
    void testNonceExpires() throws InterruptedException {
        var registry = new CaffeineNonceRegistry();
        assertTrue(registry.register("n1", Duration.ofMillis(50)));
        Thread.sleep(200);
        assertTrue(registry.register("n1", Duration.ofMinutes(1)));
    }

    @Test
    void testConcurrentRegistrationSucceedsOnce() throws Exception {
        var registry = new CaffeineNonceRegistry();
        int threads = 16;
        var start = new CountDownLatch(1);
        var successes = new AtomicInteger();
        var executor = Executors.newFixedThreadPool(threads);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    if (registry.register("same", Duration.ofMinutes(1))) {
                        successes.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }
        assertEquals(1, successes.get());
    }

}
