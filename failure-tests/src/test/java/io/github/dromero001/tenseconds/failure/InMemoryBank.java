package io.github.dromero001.tenseconds.failure;

import io.github.dromero001.tenseconds.bank.BankData;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

final class InMemoryBank implements BankData, BankBooks {

    private final Map<Iban, CustomerAccount> accounts = new LinkedHashMap<>();
    private final Map<LedgerAccount, Money> balances = new HashMap<>();
    private final Map<PaymentId, OutgoingPayment> outgoing = new LinkedHashMap<>();
    private final Map<String, PaymentId> keys = new HashMap<>();
    private final Map<PaymentId, IncomingPayment> incoming = new LinkedHashMap<>();
    private final Set<PaymentId> openOutgoing = new LinkedHashSet<>();
    private final Set<PaymentId> openIncoming = new LinkedHashSet<>();
    private final List<JournalEntry> journal = new ArrayList<>();
    private final List<Envelope> outbox = new ArrayList<>();
    private final List<PaymentEvent> events = new ArrayList<>();
    private final List<Incident> incidents = new ArrayList<>();
    private final Undo undo;

    InMemoryBank(Runnable beforeEachWrite) {
        this.undo = new Undo(beforeEachWrite);
    }

    @Override
    public void open(CustomerAccount account) {
        accounts.put(account.iban(), account);
    }

    @Override
    public Collection<CustomerAccount> accounts() {
        return accounts.values();
    }

    @Override
    public Collection<OutgoingPayment> allOutgoing() {
        return outgoing.values();
    }

    @Override
    public long entries(JournalEntry.Reason reason) {
        return journal.stream().filter(e -> e.reason() == reason).count();
    }

    @Override
    public void post(Consumer<List<Envelope>> postman) {
        postman.accept(outbox);
    }

    @Override
    public Collection<IncomingPayment> allIncoming() {
        return incoming.values();
    }

    @Override
    public <T> T run(Function<BankData, T> work) {
        return undo.transaction(() -> work.apply(this));
    }

    @Override
    public Optional<CustomerAccount> account(Iban iban) {
        return Optional.ofNullable(accounts.get(iban));
    }

    @Override
    public Money balance(LedgerAccount account) {
        return balances.getOrDefault(account, Money.ZERO);
    }

    @Override
    public void append(JournalEntry entry) {
        undo.write(() -> {
            journal.add(entry);
            entry.postings().forEach(p -> balances.merge(p.account(), p.amount(), Money::plus));
        }, () -> {
            journal.removeLast();
            entry.postings().forEach(p -> balances.merge(p.account(), p.amount().negated(), Money::plus));
        });
    }

    @Override
    public Optional<OutgoingPayment> outgoing(PaymentId id) {
        return Optional.ofNullable(outgoing.get(id));
    }

    @Override
    public Optional<OutgoingPayment> outgoingByKey(String idempotencyKey) {
        return Optional.ofNullable(keys.get(idempotencyKey)).map(outgoing::get);
    }

    @Override
    public void save(OutgoingPayment payment) {
        PaymentId id = payment.order().id();
        OutgoingPayment before = outgoing.get(id);
        undo.write(() -> {
            outgoing.put(id, payment);
            keys.put(payment.idempotencyKey(), id);
            keepOpen(openOutgoing, id, !payment.status().isFinal());
        }, () -> {
            restore(outgoing, id, before);
            if (before == null) {
                keys.remove(payment.idempotencyKey());
            }
            keepOpen(openOutgoing, id, before != null && !before.status().isFinal());
        });
    }

    @Override
    public Optional<IncomingPayment> incoming(PaymentId id) {
        return Optional.ofNullable(incoming.get(id));
    }

    @Override
    public void save(IncomingPayment payment) {
        PaymentId id = payment.order().id();
        IncomingPayment before = incoming.get(id);
        undo.write(() -> {
            incoming.put(id, payment);
            keepOpen(openIncoming, id, payment.status() == IncomingPayment.Status.ACCEPTED);
        }, () -> {
            restore(incoming, id, before);
            keepOpen(openIncoming, id, before != null && before.status() == IncomingPayment.Status.ACCEPTED);
        });
    }

    static void keepOpen(Set<PaymentId> open, PaymentId id, boolean isOpen) {
        if (isOpen) {
            open.add(id);
        } else {
            open.remove(id);
        }
    }

    static <V> void restore(Map<PaymentId, V> map, PaymentId id, V before) {
        if (before == null) {
            map.remove(id);
        } else {
            map.put(id, before);
        }
    }

    @Override
    public int outgoingSince(Iban payer, Instant since) {
        return (int) outgoing.values().stream().filter(p -> p.order().payer().equals(payer) && !p.order().timeStamp().isBefore(since)).count();
    }

    @Override
    public List<PaymentId> sentUntil(Instant timeStamp, int atMost) {
        return openOutgoing.stream().map(outgoing::get).filter(p -> p.status() == OutgoingPayment.Status.SENT)
                .filter(p -> !p.order().timeStamp().isAfter(timeStamp)).map(p -> p.order().id()).limit(atMost).toList();
    }

    @Override
    public List<PaymentId> outgoingToAskAbout(Instant now, int atMost) {
        return openOutgoing.stream().map(outgoing::get).filter(p -> !p.nextInquiry().isAfter(now))
                .map(p -> p.order().id()).limit(atMost).toList();
    }

    @Override
    public List<PaymentId> incomingToAskAbout(Instant now, int atMost) {
        return openIncoming.stream().map(incoming::get)
                .filter(p -> !p.nextInquiry().isAfter(now)).map(p -> p.order().id()).limit(atMost).toList();
    }

    @Override
    public void send(Envelope envelope) {
        undo.write(() -> outbox.add(envelope), outbox::removeLast);
    }

    @Override
    public void publish(PaymentEvent event) {
        undo.write(() -> events.add(event), events::removeLast);
    }

    @Override
    public List<PaymentEvent> events() {
        return events;
    }

    @Override
    public void report(Incident incident) {
        undo.write(() -> incidents.add(incident), incidents::removeLast);
    }

    @Override
    public List<Incident> incidents() {
        return incidents;
    }
}
