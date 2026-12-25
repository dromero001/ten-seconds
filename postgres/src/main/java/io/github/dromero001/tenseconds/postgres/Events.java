package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Events waiting to be published. Written in the transaction that causes them; published at least once and in order. */
public final class Events {

    private record Waiting(long id, PaymentEvent event) {
    }

    private Events() {
    }

    static void add(Session session, PaymentEvent event) {
        session.one("insert into event (kind, payment, account, other, cents, at) values (?, ?, ?, ?, ?, ?)", event.kind().name(),
                event.payment().value(), event.account().value(), event.other().value(), event.amount().cents(), event.at());
    }

    /**
     * Publishes up to that many. The publisher returns when all of them are safe, or throws, and then all of them go again. Another
     * instance waits meanwhile: two at once would mix up the order.
     */
    public static int publishWaiting(Database database, Consumer<List<PaymentEvent>> publisher, int atMost) {
        return database.transaction(session -> {
            List<Waiting> waiting = session.list("select * from event where published_at is null order by id limit ? for update",
                    row -> new Waiting(row.getLong("id"), read(row)), atMost);
            if (!waiting.isEmpty()) {
                publisher.accept(waiting.stream().map(Waiting::event).toList());
                waiting.forEach(one -> session.one("update event set published_at = now() where id = ?", one.id()));
            }
            return waiting.size();
        });
    }

    private static PaymentEvent read(ResultSet row) throws SQLException {
        return new PaymentEvent(PaymentEvent.Kind.valueOf(row.getString("kind")), new PaymentId(row.getObject("payment", UUID.class)),
                new Iban(row.getString("account")), new Iban(row.getString("other")), Money.ofCents(row.getLong("cents")),
                Session.instant(row, "at"));
    }
}
