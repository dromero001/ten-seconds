package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.clearing.ClearedPayment;
import io.github.dromero001.tenseconds.clearing.ClearingData;
import io.github.dromero001.tenseconds.clearing.ClearingTransactions;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** The clearing system's books in PostgreSQL. */
public final class PostgresClearing implements ClearingTransactions {

    private final Database database;
    private final Iso20022Codec codec;

    public PostgresClearing(Database database, Iso20022Codec codec) {
        this.database = database;
        this.codec = codec;
    }

    @Override
    public <T> T run(Function<ClearingData, T> work) {
        return database.transaction(session -> work.apply(new Data(session, codec)));
    }

    public void admit(BankId bank, Money cover) {
        database.transaction(session -> {
            session.one("insert into participant (bank, cents) values (?, ?)", bank.code(), cover.cents());
            return true;
        });
    }

    private static final class Data implements ClearingData {

        private final Session session;
        private final Iso20022Codec codec;
        private final Set<PaymentId> read = new HashSet<>();

        Data(Session session, Iso20022Codec codec) {
            this.session = session;
            this.codec = codec;
        }

        @Override
        public boolean takesPart(BankId bank) {
            return session.first("select bank from participant where bank = ?", row -> true, bank.code()).isPresent();
        }

        @Override
        public Optional<Money> cover(BankId bank) {
            return session.first("select cents from participant where bank = ? for update",
                    row -> Money.ofCents(row.getLong("cents")), bank.code());
        }

        @Override
        public void changeCover(BankId bank, Money change) {
            session.one("update participant set cents = cents + ? where bank = ?", change.cents(), bank.code());
        }

        @Override
        public Optional<ClearedPayment> payment(PaymentId id) {
            Optional<ClearedPayment> payment = session.first(
                    "select " + Orders.COLUMNS + ", outcome, reason from payment where id = ? for update", Data::read, id.value());
            payment.ifPresent(p -> read.add(id));
            return payment;
        }

        private static ClearedPayment read(ResultSet row) throws SQLException {
            Optional<PaymentOrder> order = row.getString("payer") == null ? Optional.empty() : Optional.of(Orders.read(row));
            String outcome = row.getString("outcome");
            return new ClearedPayment(Orders.id(row), order, outcome == null ? Optional.empty()
                    : Optional.of("ACCEPTED".equals(outcome) ? Outcome.accepted()
                            : Outcome.rejected(RejectReason.valueOf(row.getString("reason")))));
        }

        @Override
        public void save(ClearedPayment payment) {
            String outcome = payment.outcome().map(o -> o instanceof Outcome.Accepted ? "ACCEPTED" : "REJECTED").orElse(null);
            String reason = payment.outcome().map(o -> o instanceof Outcome.Rejected(RejectReason why) ? why.name() : null).orElse(null);
            if (read.contains(payment.id())) {
                session.one("update payment set outcome = ?, reason = ? where id = ?", outcome, reason, payment.id().value());
                return;
            }
            if (payment.order().isPresent()) {
                session.one("insert into payment (" + Orders.COLUMNS + ", outcome, reason) values (?,?,?,?,?,?,?,?,?,?,?)",
                        Orders.values(payment.order().get(), outcome, reason));
            } else {
                session.one("insert into payment (id, outcome, reason) values (?, ?, ?)", payment.id().value(), outcome, reason);
            }
            read.add(payment.id());
        }

        @Override
        public List<PaymentId> openBefore(Instant timeStamp, int atMost) {
            return session.list("select id from payment where outcome is null and time_stamp < ? order by time_stamp limit ?",
                    Orders::id, timeStamp, atMost);
        }

        @Override
        public void send(Envelope envelope) {
            Outbox.add(session, codec, envelope);
        }

        @Override
        public void report(Incident incident) {
            Incidents.add(session, incident);
        }
    }
}
