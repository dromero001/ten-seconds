package io.github.dromero001.tenseconds.apps;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * What has to be done over and over: look at the deadlines, ask, send. Each task has its own thread, so none waits for another.
 * Whatever a task throws, it runs again next time; the health of the program says when each one last ran without failing.
 */
public final class Work implements HealthIndicator, AutoCloseable {

    /** @param run what to do, over and over */
    public record Task(String name, Runnable run) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(Work.class);
    private static final long PAUSE_MILLIS = 50;
    /** The whole trace once, then once in a while: a database that is down would otherwise fill the log twenty times a second. */
    private static final Duration TRACE_EVERY = Duration.ofMinutes(1);
    /** A task that has not succeeded for this long makes the program unhealthy. */
    static final Duration UNHEALTHY_AFTER = Duration.ofSeconds(10);

    /** How one task is doing. */
    private static final class State {
        final AtomicReference<Instant> lastSuccess;
        final AtomicLong failuresInARow = new AtomicLong();
        volatile Instant lastTrace = Instant.MIN;

        State(Instant now) {
            lastSuccess = new AtomicReference<>(now);
        }
    }

    private final Clock clock;
    private final Map<String, State> states = new LinkedHashMap<>();
    private final ScheduledExecutorService threads;

    public Work(Clock clock, Task... tasks) {
        this.clock = clock;
        threads = Executors.newScheduledThreadPool(tasks.length, Thread.ofPlatform().name("work-", 0).daemon().factory());
        for (Task task : tasks) {
            State state = new State(clock.instant());
            states.put(task.name(), state);
            threads.scheduleWithFixedDelay(() -> runOnce(task, state), PAUSE_MILLIS, PAUSE_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    public Work(Clock clock, List<Task> tasks) {
        this(clock, tasks.toArray(Task[]::new));
    }

    private void runOnce(Task task, State state) {
        try {
            task.run().run();
            state.lastSuccess.set(clock.instant());
            if (state.failuresInARow.getAndSet(0) > 0) {
                LOG.info("{} works again", task.name());
            }
        } catch (Throwable e) { // an Error too: a scheduled task that throws is never run again
            long failures = state.failuresInARow.incrementAndGet();
            Instant now = clock.instant();
            if (failures == 1 || !state.lastTrace.plus(TRACE_EVERY).isAfter(now)) {
                state.lastTrace = now;
                LOG.warn("{} failed {} time(s) in a row and will try again", task.name(), failures, e);
            }
        }
    }

    /** When each task last ran without failing; down if one has not managed it for a while. */
    @Override
    public Health health() {
        Instant now = clock.instant();
        Health.Builder health = Health.up();
        states.forEach((name, state) -> {
            Instant last = state.lastSuccess.get();
            health.withDetail(name, Map.of("lastSuccess", last.toString(), "failuresInARow", state.failuresInARow.get()));
            if (!last.plus(UNHEALTHY_AFTER).isAfter(now)) {
                health.down();
            }
        });
        return health.build();
    }

    @Override
    public void close() {
        threads.shutdown();
        try {
            threads.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
