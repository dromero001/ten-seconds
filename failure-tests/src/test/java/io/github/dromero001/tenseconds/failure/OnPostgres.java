package io.github.dromero001.tenseconds.failure;

import io.github.dromero001.tenseconds.bank.BankData;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.clearing.ClearingData;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Events;
import io.github.dromero001.tenseconds.postgres.Incidents;
import io.github.dromero001.tenseconds.postgres.Outbox;
import io.github.dromero001.tenseconds.postgres.PostgresBank;
import io.github.dromero001.tenseconds.postgres.PostgresClearing;
import io.github.dromero001.tenseconds.postgres.TestDatabase;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** The same books in real PostgreSQL databases, with the messages in ISO 20022, and processes that also die there. */
final class OnPostgres {

    private OnPostgres() {
    }

    /** The port itself, except that the process may die before any write. */
    private static <T> T mortal(Class<T> port, T data, Runnable beforeEachWrite) {
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port}, (_, method, arguments) -> {
            if (method.getReturnType() == void.class) {
                beforeEachWrite.run();
            }
            try {
                return method.invoke(data, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
    }

    private static void post(Database database, Iso20022Codec codec, Consumer<List<Envelope>> postman) {
        List<Envelope> waiting = new ArrayList<>();
        Outbox.sendWaiting(database, (BankId to, WireMessage message) -> {
            waiting.add(codec.read(message));
            return new Outbox.Delivery.Delivered();
        }, 1_000);
        // what the postman leaves in the list has to go again; here, at once
        while (!waiting.isEmpty()) {
            postman.accept(waiting);
        }
    }

    static final class Bank implements BankBooks {

        private final Database database = Database.ofBank(TestDatabase.empty());
        private final Iso20022Codec codec;
        private final PostgresBank store;
        private final Runnable beforeEachWrite;
        private final List<CustomerAccount> accounts = new ArrayList<>();

        Bank(Clock clock, Runnable beforeEachWrite) {
            this.codec = new Iso20022Codec(clock);
            this.store = new PostgresBank(database, codec);
            this.beforeEachWrite = beforeEachWrite;
        }

        @Override
        public <T> T run(Function<BankData, T> work) {
            return store.run(data -> work.apply(mortal(BankData.class, data, beforeEachWrite)));
        }

        @Override
        public void open(CustomerAccount account) {
            store.open(account);
            accounts.add(account);
        }

        @Override
        public void append(JournalEntry entry) {
            store.run(data -> {
                data.append(entry);
                return true;
            });
        }

        @Override
        public Money balance(LedgerAccount account) {
            return store.run(data -> data.balance(account));
        }

        @Override
        public Collection<CustomerAccount> accounts() {
            return accounts;
        }

        private List<PaymentId> ids(String table) {
            return database.transaction(s -> s.list("select id from " + table, row -> new PaymentId(row.getObject("id", UUID.class))));
        }

        @Override
        public Collection<OutgoingPayment> allOutgoing() {
            List<PaymentId> ids = ids("outgoing_payment");
            return store.run(data -> ids.stream().map(id -> data.outgoing(id).orElseThrow()).toList());
        }

        @Override
        public Collection<IncomingPayment> allIncoming() {
            List<PaymentId> ids = ids("incoming_payment");
            return store.run(data -> ids.stream().map(id -> data.incoming(id).orElseThrow()).toList());
        }

        @Override
        public long entries(JournalEntry.Reason reason) {
            return database.transaction(s -> s.first("select count(*) as n from journal_entry where reason = ?", row -> row.getLong("n"),
                    reason.name())).orElseThrow();
        }

        @Override
        public List<PaymentEvent> events() {
            List<PaymentEvent> all = new ArrayList<>();
            while (Events.publishWaiting(database, all::addAll, 1_000) > 0) {
                // until there are none left
            }
            return all;
        }

        @Override
        public void post(Consumer<List<Envelope>> postman) {
            OnPostgres.post(database, codec, postman);
        }

        @Override
        public List<Incident> incidents() {
            return database.transaction(s -> Incidents.latest(s, 1_000));
        }
    }

    static final class Clearing implements ClearingBooks {

        private final Database database = Database.ofClearing(TestDatabase.empty());
        private final Iso20022Codec codec;
        private final PostgresClearing store;
        private final Runnable beforeEachWrite;

        Clearing(Clock clock, Runnable beforeEachWrite) {
            this.codec = new Iso20022Codec(clock);
            this.store = new PostgresClearing(database, codec);
            this.beforeEachWrite = beforeEachWrite;
        }

        @Override
        public <T> T run(Function<ClearingData, T> work) {
            return store.run(data -> work.apply(mortal(ClearingData.class, data, beforeEachWrite)));
        }

        @Override
        public void admit(BankId bank, Money cover) {
            store.admit(bank, cover);
        }

        @Override
        public void post(Consumer<List<Envelope>> postman) {
            OnPostgres.post(database, codec, postman);
        }

        @Override
        public List<Incident> incidents() {
            return database.transaction(s -> Incidents.latest(s, 1_000));
        }
    }
}
