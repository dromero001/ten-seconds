package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** History and decisions for the tests, with the same meaning as the real ones: the contract test checks it. */
final class InMemory implements FraudTransactions, FraudData {

    enum Kind { SENT, ARRIVED, RETURNED, RECEIVED }

    record Movement(UUID payment, Kind kind, Iban account, Iban other, Money amount, Instant at) {
    }

    private record Key(UUID payment, Kind kind) {
    }

    /** By account, as the real one is indexed: three months of twenty thousand customers must stay quick. */
    private final Map<Iban, List<Movement>> byAccount = new HashMap<>();
    private final Set<Key> known = new HashSet<>();
    final Map<UUID, Decision> decisions = new HashMap<>();

    /** The same movement twice is one. */
    void learn(Movement movement) {
        if (known.add(new Key(movement.payment(), movement.kind()))) {
            byAccount.computeIfAbsent(movement.account(), _ -> new ArrayList<>()).add(movement);
        }
    }

    /** A payment that went out and arrived. */
    void sent(Iban payer, Iban payee, Money amount, Instant at) {
        UUID payment = UUID.randomUUID();
        learn(new Movement(payment, Kind.SENT, payer, payee, amount, at));
        learn(new Movement(payment, Kind.ARRIVED, payer, payee, amount, at));
    }

    void received(Iban payee, Iban payer, Money amount, Instant at) {
        learn(new Movement(UUID.randomUUID(), Kind.RECEIVED, payee, payer, amount, at));
    }

    @Override
    public <T> T run(Function<FraudData, T> work) {
        return work.apply(this);
    }

    private List<Movement> of(Iban account, Kind kind, Instant since) {
        return byAccount.getOrDefault(account, List.of()).stream().filter(m -> m.kind() == kind && !m.at().isBefore(since)).toList();
    }

    private boolean has(UUID payment, Kind kind) {
        return known.contains(new Key(payment, kind));
    }

    private static Money total(List<Movement> some) {
        return some.stream().map(Movement::amount).reduce(Money.ZERO, Money::plus);
    }

    @Override
    public Optional<Instant> firstPaid(Iban payer, Iban payee) {
        return of(payer, Kind.ARRIVED, Instant.MIN).stream().filter(m -> m.other().equals(payee)).map(Movement::at).min(Instant::compareTo);
    }

    @Override
    public int paymentsSince(Iban payer, Instant since) {
        return of(payer, Kind.SENT, since).size();
    }

    /** Without what came back, unless it turned out later that it had arrived. */
    @Override
    public Money sentSince(Iban payer, Instant since) {
        return total(of(payer, Kind.SENT, since).stream()
                .filter(m -> !has(m.payment(), Kind.RETURNED) || has(m.payment(), Kind.ARRIVED)).toList());
    }

    @Override
    public Money sentToSince(Iban payer, Iban payee, Instant since) {
        return total(of(payer, Kind.SENT, since).stream().filter(m -> m.other().equals(payee))
                .filter(m -> !has(m.payment(), Kind.RETURNED) || has(m.payment(), Kind.ARRIVED)).toList());
    }

    @Override
    public Money receivedSince(Iban account, Instant since) {
        return total(of(account, Kind.RECEIVED, since));
    }

    @Override
    public void add(Decision decision) {
        decisions.put(decision.id(), decision);
    }

    @Override
    public Optional<Decision> find(UUID id) {
        return Optional.ofNullable(decisions.get(id));
    }
}
