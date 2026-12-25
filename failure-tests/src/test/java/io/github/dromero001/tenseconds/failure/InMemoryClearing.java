package io.github.dromero001.tenseconds.failure;

import io.github.dromero001.tenseconds.clearing.ClearedPayment;
import io.github.dromero001.tenseconds.clearing.ClearingData;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

final class InMemoryClearing implements ClearingBooks {

    private final Map<BankId, Money> cover = new HashMap<>();
    private final Map<PaymentId, ClearedPayment> payments = new LinkedHashMap<>();
    private final Set<PaymentId> open = new LinkedHashSet<>();
    private final List<Envelope> outbox = new ArrayList<>();
    private final List<Incident> incidents = new ArrayList<>();
    private final Undo undo;
    private final Data data = new Data();

    InMemoryClearing(Runnable beforeEachWrite) {
        this.undo = new Undo(beforeEachWrite);
    }

    @Override
    public void admit(BankId bank, Money amount) {
        cover.put(bank, amount);
    }

    @Override
    public <T> T run(Function<ClearingData, T> work) {
        return undo.transaction(() -> work.apply(data));
    }

    @Override
    public void post(Consumer<List<Envelope>> postman) {
        postman.accept(outbox);
    }

    private final class Data implements ClearingData {

        @Override
        public boolean takesPart(BankId bank) {
            return cover.containsKey(bank);
        }

        @Override
        public Optional<Money> cover(BankId bank) {
            return Optional.ofNullable(cover.get(bank));
        }

        @Override
        public void changeCover(BankId bank, Money change) {
            undo.write(() -> cover.merge(bank, change, Money::plus), () -> cover.merge(bank, change.negated(), Money::plus));
        }

        @Override
        public Optional<ClearedPayment> payment(PaymentId id) {
            return Optional.ofNullable(payments.get(id));
        }

        @Override
        public void save(ClearedPayment payment) {
            ClearedPayment before = payments.get(payment.id());
            undo.write(() -> {
                payments.put(payment.id(), payment);
                InMemoryBank.keepOpen(open, payment.id(), payment.outcome().isEmpty());
            }, () -> {
                InMemoryBank.restore(payments, payment.id(), before);
                InMemoryBank.keepOpen(open, payment.id(), before != null && before.outcome().isEmpty());
            });
        }

        @Override
        public List<PaymentId> openBefore(Instant timeStamp, int atMost) {
            return open.stream().map(payments::get).filter(p -> p.order().orElseThrow().timeStamp().isBefore(timeStamp))
                    .map(ClearedPayment::id).limit(atMost).toList();
        }

        @Override
        public void send(Envelope envelope) {
            undo.write(() -> outbox.add(envelope), outbox::removeLast);
        }

        @Override
        public void report(Incident incident) {
            undo.write(() -> incidents.add(incident), incidents::removeLast);
        }
    }

    @Override
    public List<Incident> incidents() {
        return incidents;
    }
}
