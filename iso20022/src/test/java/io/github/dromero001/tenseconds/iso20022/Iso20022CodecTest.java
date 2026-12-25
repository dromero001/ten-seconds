package io.github.dromero001.tenseconds.iso20022;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.iso20022.WireMessage.Role;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Message.Side;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("ISO 20022 messages (EPC122-16, 2025 v1.0)")
class Iso20022CodecTest {

    private static final BankId A = new BankId("TSBKZZAA");
    private static final BankId B = new BankId("TSBKZZBB");
    private static final PaymentId ID = new PaymentId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));
    private static final PaymentOrder ORDER = new PaymentOrder(ID, Instant.parse("2026-12-24T10:00:00.123Z"), A, B,
            new Iban("ES9121000418450200051332"), "Ane Etxebarria", new Iban("DE89370400440532013000"), "Müller & Söhne <GmbH>",
            Money.ofCents(123_456));

    private final Iso20022Codec codec =
            new Iso20022Codec(Clock.fixed(Instant.parse("2026-12-24T10:00:01Z"), ZoneOffset.UTC));

    static Stream<Envelope> everyMessage() {
        return Stream.of(
                new Envelope(A, Envelope.CLEARING, new Message.Order(ORDER)),
                new Envelope(B, Envelope.CLEARING, new Message.PayeeBankAnswer(ID, Outcome.accepted())),
                new Envelope(B, Envelope.CLEARING, new Message.PayeeBankAnswer(ID, Outcome.rejected(RejectReason.UNKNOWN_ACCOUNT))),
                new Envelope(Envelope.CLEARING, A, new Message.PaymentResult(ID, Outcome.accepted())),
                new Envelope(Envelope.CLEARING, B, new Message.SettlementNotice(ID, Outcome.accepted())),
                new Envelope(Envelope.CLEARING, B, new Message.SettlementNotice(ID, Outcome.rejected(RejectReason.TIME_OUT))),
                new Envelope(A, Envelope.CLEARING, new Message.Inquiry(ID, Side.PAYER_BANK)),
                new Envelope(B, Envelope.CLEARING, new Message.Inquiry(ID, Side.PAYEE_BANK)));
    }

    @ParameterizedTest
    @MethodSource("everyMessage")
    @DisplayName("what is written follows the official schema and reads back the same")
    void roundTrip(Envelope envelope) {
        assertThat(codec.read(codec.write(envelope))).isEqualTo(envelope);
    }

    @ParameterizedTest
    @MethodSource("everyMessage")
    @DisplayName("the same document with line breaks and indentation, as another system might send it, reads the same")
    void prettyPrinted(Envelope envelope) {
        WireMessage wire = codec.write(envelope);
        assertThat(codec.read(new WireMessage(wire.role(), wire.xml().replace("><", ">\n  <")))).isEqualTo(envelope);
    }

    @ParameterizedTest
    @EnumSource(RejectReason.class)
    void everyReasonReadsBackTheSame(RejectReason reason) {
        Envelope envelope = new Envelope(Envelope.CLEARING, A, new Message.PaymentResult(ID, Outcome.rejected(reason)));
        assertThat(codec.read(codec.write(envelope))).isEqualTo(envelope);
    }

    @Test
    @DisplayName("2.2.1: a time-out is TM01 for the payee's bank and never TM01 for the payer's")
    void timeOutCodes() {
        Outcome timeOut = Outcome.rejected(RejectReason.TIME_OUT);
        assertThat(codec.write(new Envelope(Envelope.CLEARING, B, new Message.SettlementNotice(ID, timeOut))).xml()).contains("<Cd>TM01</Cd>");
        assertThat(codec.write(new Envelope(Envelope.CLEARING, A, new Message.PaymentResult(ID, timeOut))).xml()).contains("<Cd>AB05</Cd>");
    }

    @Test
    void theAmountIsWrittenWithItsCents() {
        assertThat(codec.write(new Envelope(A, Envelope.CLEARING, new Message.Order(ORDER))).xml())
                .contains("<IntrBkSttlmAmt Ccy=\"EUR\">1234.56</IntrBkSttlmAmt>");
    }

    @Test
    @DisplayName("a document that does not follow the schema is refused, not half understood")
    void refusesWhatIsNotTheSchema() {
        WireMessage good = codec.write(new Envelope(A, Envelope.CLEARING, new Message.Order(ORDER)));
        for (String bad : new String[] {
                "", "hello", good.xml().replace("<ChrgBr>SLEV</ChrgBr>", ""), good.xml().replace("1234.56", "-1234.56"),
                good.xml().replace("DE89370400440532013000", "DE88370400440532013000"),
                good.xml().replace("Ccy=\"EUR\"", "Ccy=\"USD\"")}) {
            assertThatThrownBy(() -> codec.read(new WireMessage(Role.ORDER, bad))).isInstanceOf(InvalidMessageException.class);
        }
        assertThatThrownBy(() -> codec.read(new WireMessage(Role.PAYMENT_RESULT, good.xml()))).isInstanceOf(InvalidMessageException.class);
    }

    @Test
    @DisplayName("a document cannot make us read files or expand entities")
    void noDoctype() {
        String xml = codec.write(new Envelope(A, Envelope.CLEARING, new Message.Order(ORDER))).xml()
                .replace("<Document", "<!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><Document").replace("Ane Etxebarria", "&x;");
        assertThatThrownBy(() -> codec.read(new WireMessage(Role.ORDER, xml))).isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("DOCTYPE");
    }
}
