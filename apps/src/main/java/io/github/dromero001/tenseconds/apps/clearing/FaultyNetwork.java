package io.github.dromero001.tenseconds.apps.clearing;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.iso20022.WireMessage.Role;
import io.github.dromero001.tenseconds.postgres.Outbox;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/** The way out of the clearing system, which can be told to misbehave. */
public final class FaultyNetwork implements Outbox.Sender, AutoCloseable {

    /** What goes wrong, and with which messages. With no roles, with all. */
    public record Faults(int lossPercent, int duplicatePercent, int delayMillis, Set<Role> roles) {

        public static final Faults NONE = new Faults(0, 0, 0, Set.of());

        public Faults {
            roles = roles == null ? Set.of() : Set.copyOf(roles);
            if (lossPercent < 0 || lossPercent > 100 || duplicatePercent < 0 || duplicatePercent > 100
                    || delayMillis < 0 || delayMillis > 60_000) {
                throw new IllegalArgumentException("percentages from 0 to 100 and a delay of up to a minute");
            }
        }

        boolean affect(Role role) {
            return roles.isEmpty() || roles.contains(role);
        }
    }

    private final Outbox.Sender sender;
    private final ScheduledExecutorService later = Executors.newScheduledThreadPool(2, Thread.ofPlatform().daemon().factory());
    private volatile Faults faults = Faults.NONE;

    FaultyNetwork(Outbox.Sender sender) {
        this.sender = sender;
    }

    public Faults faults() {
        return faults;
    }

    public void misbehave(Faults how) {
        faults = how;
    }

    /** A lost or delayed message counts as delivered: that is the fault. What the delayed copy meets later is not tried again. */
    @Override
    public Outbox.Delivery send(BankId recipient, WireMessage message) {
        Faults now = faults;
        if (!now.affect(message.role())) {
            return sender.send(recipient, message);
        }
        if (happens(now.lossPercent())) {
            return new Outbox.Delivery.Delivered(); // we believe it was sent
        }
        if (happens(now.duplicatePercent())) {
            sender.send(recipient, message);
        }
        if (now.delayMillis() > 0) {
            later.schedule(() -> sender.send(recipient, message), now.delayMillis(), TimeUnit.MILLISECONDS);
            return new Outbox.Delivery.Delivered();
        }
        return sender.send(recipient, message);
    }

    private static boolean happens(int percent) {
        return ThreadLocalRandom.current().nextInt(100) < percent;
    }

    @Override
    public void close() {
        later.shutdownNow();
    }
}
