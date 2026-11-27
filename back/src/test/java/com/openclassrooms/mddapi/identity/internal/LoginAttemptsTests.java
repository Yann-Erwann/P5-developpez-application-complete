package com.openclassrooms.mddapi.identity.internal;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptsTests {
    @Test
    void limitsAnIdentifierAcrossAddressesUntilTheWindowEnds() {
        var time = new AtomicLong();
        var attempts = new LoginAttempts(time::get);
        for (int i = 0; i < 10; i++) {
            assertThat(attempts.allow("address-" + i, "Camille")).isTrue();
        }
        time.set(LoginAttempts.WINDOW.toNanos() - 1);
        assertThat(attempts.allow("another-address", "CAMILLE")).isFalse();
        assertThat(attempts.allow("another-address", "luc")).isTrue();
        time.incrementAndGet();
        assertThat(attempts.allow("another-address", "camille")).isTrue();
    }

    @Test
    void limitsAttemptsFromOneAddressAcrossDistinctIdentifiers() {
        var attempts = new LoginAttempts(() -> 0);
        for (int i = 0; i < 60; i++) {
            assertThat(attempts.allow("address", "user-" + i)).isTrue();
        }
        assertThat(attempts.allow("address", "another-user")).isFalse();
        assertThat(attempts.allow("another-address", "another-user")).isTrue();
    }
}
