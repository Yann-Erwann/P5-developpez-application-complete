package com.openclassrooms.mddapi.identity.internal;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RegistrationAttemptsTests {
    @Test
    void limitsThePeerAcrossSessionsAndWaitsUntilBothQuotasAreAvailable() {
        var clock = new AtomicLong();
        var attempts = new RegistrationAttempts(clock::get);
        for (int session = 0; session < 5; session++) {
            for (int count = 0; count < 10; count++) {
                assertThat(attempts.reserveOrRetryAfterSeconds("browser-" + session, "proxy")).isZero();
            }
            assertThat(attempts.reserveOrRetryAfterSeconds("browser-" + session, "proxy")).isEqualTo(300);
        }
        clock.set(TimeUnit.MILLISECONDS.toNanos(40_500));
        for (int count = 0; count < 10; count++) {
            assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isZero();
        }
        assertThat(attempts.reserveOrRetryAfterSeconds("new-browser", "proxy")).isEqualTo(260);
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isEqualTo(300);
        assertThat(attempts.reserveOrRetryAfterSeconds("other-browser", "other-proxy")).isZero();
        clock.set(TimeUnit.SECONDS.toNanos(300));
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isEqualTo(41);
        assertThat(attempts.reserveOrRetryAfterSeconds("new-browser", "proxy")).isZero();
        clock.set(TimeUnit.MILLISECONDS.toNanos(340_500));
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isZero();
    }
}
