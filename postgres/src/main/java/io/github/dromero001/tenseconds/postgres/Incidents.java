package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.PaymentId;
import java.util.List;
import java.util.UUID;

/** Messages that made no sense, kept for a person to look at. The same table in the banks and in the clearing system. */
public final class Incidents {

    private Incidents() {
    }

    static void add(Session session, Incident incident) {
        session.one("insert into incident (payment, kind, at) values (?, ?, ?)", incident.payment().value(), incident.kind().name(), incident.at());
    }

    /** The latest ones first. */
    public static List<Incident> latest(Session session, int atMost) {
        return session.list("select payment, kind, at from incident order by id desc limit ?",
                row -> new Incident(new PaymentId(row.getObject("payment", UUID.class)), Incident.Kind.valueOf(row.getString("kind")),
                        Session.instant(row, "at")), atMost);
    }
}
