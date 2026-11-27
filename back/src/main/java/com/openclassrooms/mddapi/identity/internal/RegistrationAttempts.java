package com.openclassrooms.mddapi.identity.internal;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

final class RegistrationAttempts {
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Ticker ticker;
    private final Cache<String, Usage> bySession;
    private final Cache<String, Usage> byAddress;

    RegistrationAttempts(Ticker ticker) {
        this.ticker = ticker;
        bySession = counters(ticker);
        byAddress = counters(ticker);
    }

    private static Cache<String, Usage> counters(Ticker ticker) {
        return Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(WINDOW).ticker(ticker).build();
    }

    // Reserve both slots together. A blocked session must not exhaust the shared proxy allowance.
    synchronized long reserveOrRetryAfterSeconds(String sessionId, String address) {
        long now = ticker.read();
        Usage session = currentUsage(bySession, sessionId, now);
        Usage peer = currentUsage(byAddress, address, now);
        long wait = Math.max(session.remainingIfFull(10, now), peer.remainingIfFull(60, now));
        if (wait > 0) {
            return Math.ceilDiv(wait, TimeUnit.SECONDS.toNanos(1));
        }
        bySession.put(sessionId, session.increment());
        byAddress.put(address, peer.increment());
        return 0;
    }

    private static Usage currentUsage(Cache<String, Usage> counters, String key, long now) {
        Usage usage = counters.getIfPresent(key);
        return usage == null || now - usage.start >= WINDOW.toNanos() ? new Usage(now, 0) : usage;
    }

    private record Usage(long start, int count) {
        long remainingIfFull(int maximum, long now) {
            return count >= maximum ? WINDOW.toNanos() - (now - start) : 0;
        }

        Usage increment() {
            return new Usage(start, count + 1);
        }
    }
}
