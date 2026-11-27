package com.openclassrooms.mddapi.identity.internal;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

final class LoginAttempts {
    static final Duration WINDOW = Duration.ofMinutes(5);
    private final Cache<String, AtomicInteger> byAddress;
    private final Cache<String, AtomicInteger> byIdentifier;

    LoginAttempts(Ticker ticker) {
        byAddress = counters(ticker);
        byIdentifier = counters(ticker);
    }

    private static Cache<String, AtomicInteger> counters(Ticker ticker) {
        return Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(WINDOW).ticker(ticker).build();
    }

    boolean allow(String address, String identifier) {
        return byAddress.get(address, key -> new AtomicInteger()).incrementAndGet() <= 60
            && byIdentifier.get(identifier.toLowerCase(Locale.ROOT), key -> new AtomicInteger()).incrementAndGet() <= 10;
    }
}
