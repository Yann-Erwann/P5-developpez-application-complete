package com.openclassrooms.mddapi.identity.internal;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

final class RequestBudget {
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Ticker ticker;
    private final int clientLimit;
    private final int groupLimit;
    private final Cache<String, Usage> byClient;
    private final Cache<String, Usage> byGroup;

    RequestBudget(Ticker ticker, int clientLimit, int groupLimit) {
        this.clientLimit = clientLimit;
        this.groupLimit = groupLimit;
        this.ticker = ticker;
        byClient = counters(ticker);
        byGroup = counters(ticker);
    }

    private static Cache<String, Usage> counters(Ticker ticker) {
        return Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(WINDOW).ticker(ticker).build();
    }

    // Reserve both slots together. A blocked client must not consume the shared allowance.
    synchronized long reserveOrRetryAfterSeconds(String clientKey, String groupKey) {
        long now = ticker.read();
        Usage client = currentUsage(byClient, clientKey, now);
        Usage group = currentUsage(byGroup, groupKey, now);
        long wait = Math.max(client.remainingIfFull(clientLimit, now), group.remainingIfFull(groupLimit, now));
        if (wait > 0) {
            return Math.ceilDiv(wait, TimeUnit.SECONDS.toNanos(1));
        }
        byClient.put(clientKey, client.increment());
        byGroup.put(groupKey, group.increment());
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
