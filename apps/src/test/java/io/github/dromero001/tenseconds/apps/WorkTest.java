package io.github.dromero001.tenseconds.apps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

@DisplayName("The repeated tasks")
class WorkTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-25T10:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    @Test
    @DisplayName("a task that throws an Error, not only an exception, runs again next time")
    void survivesAnError() throws Exception {
        CountDownLatch ranTwice = new CountDownLatch(2);
        AtomicInteger runs = new AtomicInteger();
        try (Work work = new Work(clock, new Work.Task("failing once", () -> {
            ranTwice.countDown();
            if (runs.incrementAndGet() == 1) {
                throw new AssertionError("the first time");
            }
        }))) {
            assertThat(ranTwice.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(work.health().getStatus()).isEqualTo(Status.UP);
        }
    }

    @Test
    @DisplayName("a task that has not managed to run for a while makes the program unhealthy, and is named")
    void unhealthy() throws Exception {
        CountDownLatch failedThrice = new CountDownLatch(3);
        try (Work work = new Work(clock, new Work.Task("fine", () -> { }), new Work.Task("stuck", () -> {
            failedThrice.countDown();
            throw new IllegalStateException("the database is down");
        }))) {
            assertThat(failedThrice.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(work.health().getStatus()).as("not for a while yet").isEqualTo(Status.UP);
            now.set(now.get().plus(Work.UNHEALTHY_AFTER));
            assertThat(work.health().getStatus()).isEqualTo(Status.DOWN);
            assertThat(work.health().getDetails()).containsKeys("fine", "stuck");
            assertThat(work.health().getDetails().get("stuck").toString()).contains("failuresInARow");
        }
    }
}
