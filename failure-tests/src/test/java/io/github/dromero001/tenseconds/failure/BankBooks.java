package io.github.dromero001.tenseconds.failure;

import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.bank.Transactions;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/** A bank's books as the tests need them: the port, and a way to look inside. */
interface BankBooks extends Transactions {

    void open(CustomerAccount account);

    void append(JournalEntry entry);

    Money balance(LedgerAccount account);

    Collection<CustomerAccount> accounts();

    Collection<OutgoingPayment> allOutgoing();

    Collection<IncomingPayment> allIncoming();

    long entries(JournalEntry.Reason reason);

    /** Everything published so far. */
    List<PaymentEvent> events();

    /** Messages that made no sense, for a person to look at. */
    List<Incident> incidents();

    /** Hands over the messages waiting to be sent. */
    void post(Consumer<List<Envelope>> postman);
}
