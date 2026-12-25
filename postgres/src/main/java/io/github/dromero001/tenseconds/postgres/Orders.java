package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;

/** The columns that every table of payments has. */
final class Orders {

    static final String COLUMNS = "id, time_stamp, payer_bank, payee_bank, payer, payer_name, payee, payee_name, cents";

    private Orders() {
    }

    static PaymentOrder read(ResultSet row) throws SQLException {
        return new PaymentOrder(id(row), Session.instant(row, "time_stamp"), new BankId(row.getString("payer_bank")),
                new BankId(row.getString("payee_bank")), new Iban(row.getString("payer")), row.getString("payer_name"),
                new Iban(row.getString("payee")), row.getString("payee_name"), Money.ofCents(row.getLong("cents")));
    }

    static PaymentId id(ResultSet row) throws SQLException {
        return new PaymentId(row.getObject("id", UUID.class));
    }

    /** The values of {@link #COLUMNS}, followed by others. */
    static Object[] values(PaymentOrder order, Object... others) {
        Object[] own = {order.id().value(), order.timeStamp(), order.payerBank().code(), order.payeeBank().code(),
                order.payer().value(), order.payerName(), order.payee().value(), order.payeeName(), order.amount().cents()};
        Object[] all = Arrays.copyOf(own, own.length + others.length);
        System.arraycopy(others, 0, all, own.length, others.length);
        return all;
    }
}
