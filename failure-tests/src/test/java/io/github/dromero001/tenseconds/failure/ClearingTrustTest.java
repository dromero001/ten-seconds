package io.github.dromero001.tenseconds.failure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.github.dromero001.tenseconds.clearing.ClearedPayment;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("The clearing system takes from each bank only what is that bank's to say")
class ClearingTrustTest {

    private final World world = World.inMemory();
    private Iban ane;
    private Iban jon;

    @BeforeEach
    void twoCustomers() {
        ane = world.open(World.A, 1, "Ane Etxebarria", 10_000);
        jon = world.open(World.B, 1, "Jon Agirre", 0);
    }

    @Test
    @DisplayName("an order that names another bank as the payer's is refused, and that bank's cover is not touched")
    void ordersInSomebodyElsesName() {
        Money coverOfB = world.clearingBooks.cover(World.B);
        PaymentOrder order = new PaymentOrder(new PaymentId(UUID.randomUUID()), world.now(), World.B, World.A, jon, "Jon Agirre",
                ane, "Ane Etxebarria", Money.ofCents(2_500));
        assertThatThrownBy(() -> world.clearingReceives(World.A, new Message.Order(order)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(world.clearingBooks.cover(World.B)).isEqualTo(coverOfB);
        Optional<ClearedPayment> kept = world.clearingBooks.run(data -> data.payment(order.id()));
        assertThat(kept).isEmpty();
    }

    @Test
    @DisplayName("an answer to an order it never passed on is not an error: it is noted for a person to look at")
    void answersToNothing() {
        PaymentId unknown = new PaymentId(UUID.randomUUID());
        world.clearingReceives(World.B, new Message.PayeeBankAnswer(unknown, Outcome.accepted()));
        assertThat(world.clearingBooks.incidents()).extracting(Incident::payment, Incident::kind)
                .containsExactly(tuple(unknown, Incident.Kind.UNKNOWN_PAYMENT));
    }

    @Test
    @DisplayName("an answer from a bank that is not the payee's is refused, and the payment stays open")
    void answersForSomebodyElse() {
        world.network = e -> e.message() instanceof Message.PayeeBankAnswer ? List.of() : List.of(Duration.ofMillis(20));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(1));
        assertThatThrownBy(() -> world.clearingReceives(World.A, new Message.PayeeBankAnswer(payment, Outcome.accepted())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(world.clearingBooks.payment(payment).outcome()).isEmpty();
        world.pass(Duration.ofSeconds(60));
        assertThat(world.balance(jon)).isZero();
    }
}
