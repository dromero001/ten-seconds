package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.bank.BankData;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.bank.Transactions;
import io.github.dromero001.tenseconds.domain.Holder;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.Posting;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** A bank's books in PostgreSQL. */
public final class PostgresBank implements Transactions {

    private final Database database;
    private final Iso20022Codec codec;

    public PostgresBank(Database database, Iso20022Codec codec) {
        this.database = database;
        this.codec = codec;
    }

    @Override
    public <T> T run(Function<BankData, T> work) {
        return database.transaction(session -> work.apply(new Data(session, codec)));
    }

    public void open(CustomerAccount account) {
        database.transaction(session -> {
            open(session, account);
            return true;
        });
    }

    /** Opens the account within a transaction that also does other things, such as writing who may use it. */
    public void open(Session session, CustomerAccount account) {
        session.one("insert into account (iban) values (?)", account.iban().value());
        for (int i = 0; i < account.holders().size(); i++) {
            Holder holder = account.holders().get(i);
            session.one("insert into holder (iban, position, name, kind) values (?, ?, ?, ?)", account.iban().value(), i,
                    holder.name(), holder.kind().name());
        }
    }

    /** The books within a transaction that also does other things. */
    public BankData in(Session session) {
        return new Data(session, codec);
    }

    private static final class Data implements BankData {

        private static final String PAYMENT = Orders.COLUMNS + ", status, reason, inquiries, next_inquiry";

        private final Session session;
        private final Iso20022Codec codec;
        /** What this transaction has read. The rest is new: if another one creates it first, ours must fail and look again. */
        private final Set<PaymentId> read = new HashSet<>();

        Data(Session session, Iso20022Codec codec) {
            this.session = session;
            this.codec = codec;
        }

        @Override
        public Optional<CustomerAccount> account(Iban iban) {
            List<Holder> holders = session.list("select name, kind from holder where iban = ? order by position",
                    row -> new Holder(row.getString("name"), Holder.Kind.valueOf(row.getString("kind"))), iban.value());
            return holders.isEmpty() ? Optional.empty() : Optional.of(new CustomerAccount(iban, holders));
        }

        @Override
        public Money balance(LedgerAccount account) {
            if (account instanceof LedgerAccount.Customer(Iban iban)) {
                // whoever is going to spend from this account waits here for the previous one to finish
                session.first("select iban from account where iban = ? for update", row -> true, iban.value());
            }
            return session.first("select coalesce(sum(cents), 0) as cents from posting where account = ?",
                    row -> Money.ofCents(row.getLong("cents")), name(account)).orElseThrow();
        }

        @Override
        public void append(JournalEntry entry) {
            long id = session.first("insert into journal_entry (reference, reason, payment) values (?, ?, ?) returning id",
                    row -> row.getLong("id"), entry.reference(), entry.reason().name(), entry.payment().map(PaymentId::value).orElse(null)).orElseThrow();
            for (int i = 0; i < entry.postings().size(); i++) {
                Posting posting = entry.postings().get(i);
                session.one("insert into posting (entry_id, line, account, cents) values (?, ?, ?, ?)", id, i,
                        name(posting.account()), posting.amount().cents());
            }
        }

        private static String name(LedgerAccount account) {
            return switch (account) {
                case LedgerAccount.Customer(Iban iban) -> iban.value();
                case LedgerAccount.Internal internal -> internal.name();
            };
        }

        @Override
        public Optional<OutgoingPayment> outgoing(PaymentId id) {
            return outgoingWhere("id = ?", id.value());
        }

        @Override
        public Optional<OutgoingPayment> outgoingByKey(String idempotencyKey) {
            return outgoingWhere("idempotency_key = ?", idempotencyKey);
        }

        private Optional<OutgoingPayment> outgoingWhere(String condition, Object value) {
            Optional<OutgoingPayment> payment = session.first(
                    "select " + PAYMENT + ", idempotency_key, fraud_decision, ordered_by, confirmation_id, answered_at from outgoing_payment where "
                            + condition + " for update",
                    row -> new OutgoingPayment(Orders.read(row), row.getString("idempotency_key"),
                            OutgoingPayment.Status.valueOf(row.getString("status")), reason(row), row.getInt("inquiries"),
                            Session.instant(row, "next_inquiry"), Optional.ofNullable(row.getObject("fraud_decision", UUID.class)),
                            Optional.ofNullable(row.getString("ordered_by")), Optional.ofNullable(row.getObject("confirmation_id", UUID.class)),
                            Optional.ofNullable(row.getObject("answered_at", OffsetDateTime.class)).map(OffsetDateTime::toInstant)), value);
            payment.ifPresent(p -> read.add(p.order().id()));
            return payment;
        }

        private static Optional<RejectReason> reason(ResultSet row) throws SQLException {
            return Optional.ofNullable(row.getString("reason")).map(RejectReason::valueOf);
        }

        @Override
        public void save(OutgoingPayment payment) {
            String reason = payment.reason().map(Enum::name).orElse(null);
            if (read.contains(payment.order().id())) {
                session.one("update outgoing_payment set status = ?, reason = ?, inquiries = ?, next_inquiry = ?, answered_at = ? where id = ?",
                        payment.status().name(), reason, payment.inquiries(), payment.nextInquiry(), payment.answeredAt().orElse(null),
                        payment.order().id().value());
            } else {
                session.one("insert into outgoing_payment (" + PAYMENT + ", idempotency_key, fraud_decision, ordered_by, confirmation_id, answered_at)"
                                + " values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        Orders.values(payment.order(), payment.status().name(), reason, payment.inquiries(), payment.nextInquiry(),
                                payment.idempotencyKey(), payment.fraudDecision().orElse(null), payment.orderedBy().orElse(null),
                                payment.code().orElse(null), payment.answeredAt().orElse(null)));
                read.add(payment.order().id());
            }
        }

        @Override
        public Optional<IncomingPayment> incoming(PaymentId id) {
            Optional<IncomingPayment> payment = session.first("select " + PAYMENT + " from incoming_payment where id = ? for update",
                    row -> new IncomingPayment(Orders.read(row), IncomingPayment.Status.valueOf(row.getString("status")), reason(row),
                            row.getInt("inquiries"), Session.instant(row, "next_inquiry")), id.value());
            payment.ifPresent(p -> read.add(id));
            return payment;
        }

        @Override
        public void save(IncomingPayment payment) {
            String reason = payment.reason().map(Enum::name).orElse(null);
            if (read.contains(payment.order().id())) {
                session.one("update incoming_payment set status = ?, reason = ?, inquiries = ?, next_inquiry = ? where id = ?",
                        payment.status().name(), reason, payment.inquiries(), payment.nextInquiry(), payment.order().id().value());
            } else {
                session.one("insert into incoming_payment (" + PAYMENT + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        Orders.values(payment.order(), payment.status().name(), reason, payment.inquiries(), payment.nextInquiry()));
                read.add(payment.order().id());
            }
        }

        @Override
        public int outgoingSince(Iban payer, Instant since) {
            return session.first("select count(*)::int as n from outgoing_payment where payer = ? and time_stamp >= ?", row -> row.getInt("n"),
                    payer.value(), since).orElseThrow();
        }

        @Override
        public List<PaymentId> sentUntil(Instant timeStamp, int atMost) {
            return session.list("select id from outgoing_payment where status = 'SENT' and time_stamp <= ? order by time_stamp limit ?",
                    Orders::id, timeStamp, atMost);
        }

        @Override
        public List<PaymentId> outgoingToAskAbout(Instant now, int atMost) {
            return session.list("""
                    select id from outgoing_payment where status in ('SENT', 'UNCONFIRMED') and next_inquiry <= ?
                    order by next_inquiry limit ?""", Orders::id, now, atMost);
        }

        @Override
        public List<PaymentId> incomingToAskAbout(Instant now, int atMost) {
            return session.list("select id from incoming_payment where status = 'ACCEPTED' and next_inquiry <= ? order by next_inquiry limit ?",
                    Orders::id, now, atMost);
        }

        @Override
        public void send(Envelope envelope) {
            Outbox.add(session, codec, envelope);
        }

        @Override
        public void publish(PaymentEvent event) {
            Events.add(session, event);
        }

        @Override
        public void report(Incident incident) {
            Incidents.add(session, incident);
        }
    }
}
