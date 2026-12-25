package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.fraud.Assessment;
import io.github.dromero001.tenseconds.fraud.Candidate;
import io.github.dromero001.tenseconds.fraud.Decision;
import io.github.dromero001.tenseconds.fraud.Facts;
import io.github.dromero001.tenseconds.fraud.FraudData;
import io.github.dromero001.tenseconds.fraud.FraudTransactions;
import io.github.dromero001.tenseconds.fraud.NameCheck;
import io.github.dromero001.tenseconds.fraud.Reason;
import io.github.dromero001.tenseconds.fraud.Verdict;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What the fraud check knows and what it has decided, in PostgreSQL. */
public final class PostgresFraud implements FraudTransactions {

    private final Database database;

    public PostgresFraud(Database database) {
        this.database = database;
    }

    /** Learning the same event twice is learning it once. */
    public void learn(PaymentEvent event) {
        database.transaction(s -> s.first("""
                insert into movement (payment, kind, account, other, cents, at) values (?, ?, ?, ?, ?, ?)
                on conflict do nothing returning cents""", row -> true, event.payment().value(), event.kind().name(),
                event.account().value(), event.other().value(), event.amount().cents(), event.at()));
    }

    @Override
    public <T> T run(Function<FraudData, T> work) {
        return database.transaction(session -> work.apply(new Data(session)));
    }

    private record Data(Session session) implements FraudData {

        @Override
        public Optional<Instant> firstPaid(Iban payer, Iban payee) {
            return session.first("select at from movement where account = ? and other = ? and kind = 'ARRIVED' order by at limit 1",
                    row -> Session.instant(row, "at"), payer.value(), payee.value());
        }

        @Override
        public int paymentsSince(Iban payer, Instant since) {
            return session.first("select count(*)::int as n from movement where account = ? and kind = 'SENT' and at >= ?",
                    row -> row.getInt("n"), payer.value(), since).orElseThrow();
        }

        /** Without what came back, unless it turned out later that it had arrived. */
        @Override
        public Money sentSince(Iban payer, Instant since) {
            return total("""
                    select coalesce(sum(cents), 0) as cents from movement m where account = ? and kind = 'SENT' and at >= ?
                    and (not exists (select 1 from movement r where r.payment = m.payment and r.kind = 'RETURNED')
                         or exists (select 1 from movement a where a.payment = m.payment and a.kind = 'ARRIVED'))""", payer, since);
        }

        @Override
        public Money sentToSince(Iban payer, Iban payee, Instant since) {
            return session.first("""
                    select coalesce(sum(cents), 0) as cents from movement m where account = ? and other = ? and kind = 'SENT' and at >= ?
                    and (not exists (select 1 from movement r where r.payment = m.payment and r.kind = 'RETURNED')
                         or exists (select 1 from movement a where a.payment = m.payment and a.kind = 'ARRIVED'))""",
                    row -> Money.ofCents(row.getLong("cents")), payer.value(), payee.value(), since).orElseThrow();
        }

        @Override
        public Money receivedSince(Iban account, Instant since) {
            return total("select coalesce(sum(cents), 0) as cents from movement where account = ? and kind = 'RECEIVED' and at >= ?", account, since);
        }

        private Money total(String sql, Iban account, Instant since) {
            return session.first(sql, row -> Money.ofCents(row.getLong("cents")), account.value(), since).orElseThrow();
        }

        @Override
        public void add(Decision d) {
            Facts f = d.facts();
            // a warning that does not exist is not worth an error: it simply does not count
            UUID accepted = d.candidate().acceptedWarning().filter(id -> find(id).isPresent()).orElse(null);
            session.one("""
                    insert into decision (id, at, order_key, payer, payee, accepted_warning, amount_cents, balance_cents, name_check,
                    payee_known_seconds, recent_payments, received_cents, sent_cents, sent_to_payee_cents, rules_version, verdict, points, reasons,
                    warning_accepted)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", d.id(), d.at(), d.candidate().order(),
                    d.candidate().payer().value(), d.candidate().payee().value(), accepted, f.amount().cents(), f.balance().cents(),
                    f.name().name(), f.payeeKnownFor().map(Duration::toSeconds).orElse(null), f.recentPayments(),
                    f.receivedInADay().cents(), f.sentInADay().cents(), f.sentToPayeeInADay().cents(), d.rulesVersion(), d.assessment().verdict().name(),
                    d.assessment().points(), d.assessment().reasons().stream().map(Enum::name).collect(Collectors.joining(",")),
                    d.warningAccepted());
        }

        @Override
        public Optional<Decision> find(UUID id) {
            return session.first("select * from decision where id = ?", Data::read, id);
        }

        private static Decision read(ResultSet row) throws SQLException {
            Money amount = Money.ofCents(row.getLong("amount_cents"));
            Money balance = Money.ofCents(row.getLong("balance_cents"));
            NameCheck name = NameCheck.valueOf(row.getString("name_check"));
            Optional<Duration> known = Optional.ofNullable(row.getObject("payee_known_seconds", Long.class)).map(Duration::ofSeconds);
            List<Reason> reasons = Stream.of(row.getString("reasons").split(",")).filter(r -> !r.isEmpty()).map(Reason::valueOf).toList();
            return new Decision(row.getObject("id", UUID.class), Session.instant(row, "at"),
                    new Candidate(row.getString("order_key"), new Iban(row.getString("payer")), new Iban(row.getString("payee")), amount, balance, name,
                            Optional.ofNullable(row.getObject("accepted_warning", UUID.class)), row.getInt("recent_payments")),
                    new Facts(amount, balance, name, known, row.getInt("recent_payments"), Money.ofCents(row.getLong("received_cents")),
                            Money.ofCents(row.getLong("sent_cents")), Money.ofCents(row.getLong("sent_to_payee_cents"))),
                    row.getString("rules_version"), new Assessment(Verdict.valueOf(row.getString("verdict")), row.getInt("points"), reasons),
                    row.getBoolean("warning_accepted"));
        }
    }
}
