package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.util.List;

/**
 * Messages waiting to be sent. They are written in the transaction that causes them and marked as sent after sending them: a stop
 * in between sends them again, never loses them. One that its reader refuses, or that cannot be delivered after many tries, is
 * marked as such and not sent again; Operations sees how many.
 */
public final class Outbox {

    /** What became of one attempt to deliver a message. */
    public sealed interface Delivery {
        /** It got through. */
        record Delivered() implements Delivery {
        }

        /** Nobody took it this time: it will be tried again, a little later. */
        record NotNow() implements Delivery {
        }

        /** Its reader will never accept it, and said why with this status. */
        record Refused(int status) implements Delivery {
        }
    }

    /** Sends one message and says what became of it. */
    public interface Sender {
        Delivery send(BankId recipient, WireMessage message);
    }

    /** After this many attempts a message is given up: something is wrong that trying again will not mend. */
    public static final int ATTEMPTS = 50;

    private record Waiting(long id, BankId recipient, WireMessage message, int attempts) {
    }

    private Outbox() {
    }

    static void add(Session session, Iso20022Codec codec, Envelope envelope) {
        WireMessage wire = codec.write(envelope);
        session.one("insert into outbox (recipient, role, xml) values (?, ?, ?)", envelope.to().code(), wire.role().name(), wire.xml());
    }

    /** Sends up to that many waiting messages. What could not be delivered waits a little longer each time, up to two seconds. */
    public static int sendWaiting(Database database, Sender sender, int atMost) {
        return database.transaction(session -> {
            // another instance may be sending too: each one takes what the other has not
            List<Waiting> waiting = session.list("""
                    select id, recipient, role, xml, attempts from outbox
                    where sent_at is null and given_up_at is null and next_attempt <= now() order by id limit ? for update skip locked""",
                    row -> new Waiting(row.getLong("id"), new BankId(row.getString("recipient")),
                            new WireMessage(WireMessage.Role.valueOf(row.getString("role")), row.getString("xml")),
                            row.getInt("attempts")), atMost);
            for (Waiting one : waiting) {
                switch (sender.send(one.recipient(), one.message())) {
                    case Delivery.Delivered() ->
                            session.one("update outbox set sent_at = now(), attempts = attempts + 1 where id = ?", one.id());
                    case Delivery.Refused(int status) ->
                            session.one("update outbox set sent_at = now(), refused_status = ?, attempts = attempts + 1 where id = ?", status, one.id());
                    case Delivery.NotNow() -> {
                        if (one.attempts() + 1 >= ATTEMPTS) {
                            session.one("update outbox set given_up_at = now(), attempts = attempts + 1 where id = ?", one.id());
                        } else {
                            long wait = Math.min(2_000, 50L << Math.min(one.attempts(), 6));
                            session.one("update outbox set attempts = attempts + 1, next_attempt = now() + ? * interval '1 millisecond' where id = ?",
                                    wait, one.id());
                        }
                    }
                }
            }
            return waiting.size();
        });
    }

    /** Messages that will never be delivered: refused by their reader, or given up. */
    public static int notDelivered(Session session) {
        return session.first("select count(*)::int as n from outbox where refused_status is not null or given_up_at is not null",
                row -> row.getInt("n")).orElseThrow();
    }
}
