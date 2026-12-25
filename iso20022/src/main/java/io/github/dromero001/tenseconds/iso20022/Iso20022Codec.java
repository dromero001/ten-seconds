package io.github.dromero001.tenseconds.iso20022;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.iso20022.WireMessage.Role;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Message.Side;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Translates our messages to and from the ISO 20022 documents that the EPC guidelines name (EPC122-16, 2025 v1.0), with the
 * elements they make mandatory that make sense here.
 */
public final class Iso20022Codec {

    private static final DateTimeFormatter INSTANT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

    private final Clock clock;

    public Iso20022Codec(Clock clock) {
        this.clock = clock;
    }

    // --- writing -------------------------------------------------------------------------------------------------

    public WireMessage write(Envelope envelope) {
        WireMessage wire = switch (envelope.message()) {
            case Message.Order(PaymentOrder order) -> new WireMessage(Role.ORDER, order(envelope, order));
            case Message.PayeeBankAnswer(PaymentId id, Outcome outcome) ->
                    new WireMessage(Role.PAYEE_BANK_ANSWER, status(envelope, id, outcome));
            case Message.PaymentResult(PaymentId id, Outcome outcome) ->
                    new WireMessage(Role.PAYMENT_RESULT, status(envelope, id, outcome));
            case Message.SettlementNotice(PaymentId id, Outcome outcome) ->
                    new WireMessage(Role.SETTLEMENT_NOTICE, status(envelope, id, outcome));
            case Message.Inquiry(PaymentId id, Side asking) -> new WireMessage(
                    asking == Side.PAYER_BANK ? Role.PAYER_BANK_INQUIRY : Role.PAYEE_BANK_INQUIRY, inquiry(envelope, id));
        };
        schemaOf(wire.role()).parse(wire.xml()); // we do not send what we would not accept
        return wire;
    }

    private String order(Envelope envelope, PaymentOrder order) {
        String amount = BigDecimal.valueOf(order.amount().cents(), 2).toPlainString();
        Xml xml = new Xml(Schema.PACS_008).in("FIToFICstmrCdtTrf");
        xml.in("GrpHdr").put("MsgId", newReference()).put("CreDtTm", INSTANT.format(clock.instant())).put("NbOfTxs", "1")
                .euros("TtlIntrBkSttlmAmt", amount).put("IntrBkSttlmDt", DATE.format(order.timeStamp()))
                .put(new String[] {"SttlmInf", "SttlmMtd"}, "CLRG");
        instantPayment(xml);
        agent(xml, "InstgAgt", envelope.from());
        agent(xml, "InstdAgt", envelope.to());
        xml.out(1).in("CdtTrfTxInf")
                .in("PmtId").put("EndToEndId", "NOTPROVIDED").put("TxId", reference(order.id())).out(1)
                .euros("IntrBkSttlmAmt", amount).put("AccptncDtTm", INSTANT.format(order.timeStamp())).put("ChrgBr", "SLEV")
                .put(new String[] {"Dbtr", "Nm"}, order.payerName())
                .put(new String[] {"DbtrAcct", "Id", "IBAN"}, order.payer().value());
        agent(xml, "DbtrAgt", order.payerBank());
        agent(xml, "CdtrAgt", order.payeeBank());
        return xml.put(new String[] {"Cdtr", "Nm"}, order.payeeName())
                .put(new String[] {"CdtrAcct", "Id", "IBAN"}, order.payee().value()).finish();
    }

    private static void instantPayment(Xml xml) {
        xml.in("PmtTpInf").put(new String[] {"SvcLvl", "Cd"}, "SEPA").put(new String[] {"LclInstrm", "Cd"}, "INST").out(1);
    }

    private String status(Envelope envelope, PaymentId id, Outcome outcome) {
        Xml xml = new Xml(Schema.PACS_002).in("FIToFIPmtStsRpt");
        header(xml, envelope);
        xml.in("OrgnlGrpInfAndSts").put("OrgnlMsgId", reference(id)).put("OrgnlMsgNmId", Schema.PACS_008.message).out(1)
                .in("TxInfAndSts").put("StsId", newReference()).put("OrgnlEndToEndId", "NOTPROVIDED").put("OrgnlTxId", reference(id));
        switch (outcome) {
            case Outcome.Accepted() -> xml.put("TxSts", "ACCP");
            case Outcome.Rejected(var reason) -> {
                xml.put("TxSts", "RJCT").in("StsRsnInf")
                        .put(new String[] {"Orgtr", "Id", "OrgId", "AnyBIC"}, envelope.from().code())
                        .put(new String[] {"Rsn", "Cd"}, envelope.message() instanceof Message.SettlementNotice
                                ? ReasonCodes.TIME_OUT_FOR_THE_PAYEE_BANK : ReasonCodes.of(reason));
            }
        }
        return xml.finish();
    }

    private String inquiry(Envelope envelope, PaymentId id) {
        Xml xml = new Xml(Schema.PACS_028).in("FIToFIPmtStsReq");
        header(xml, envelope);
        return xml.in("OrgnlGrpInf").put("OrgnlMsgId", reference(id)).put("OrgnlMsgNmId", Schema.PACS_008.message).out(1)
                .in("TxInf").put("StsReqId", newReference()).put("OrgnlEndToEndId", "NOTPROVIDED")
                .put("OrgnlTxId", reference(id)).finish();
    }

    private void header(Xml xml, Envelope envelope) {
        xml.in("GrpHdr").put("MsgId", newReference()).put("CreDtTm", INSTANT.format(clock.instant()));
        agent(xml, "InstgAgt", envelope.from());
        agent(xml, "InstdAgt", envelope.to());
        xml.out(1);
    }

    private static void agent(Xml xml, String name, BankId bank) {
        xml.put(new String[] {name, "FinInstnId", "BICFI"}, bank.code());
    }

    /** References are limited to 35 characters: a UUID fits without its hyphens. */
    private static String reference(PaymentId id) {
        return id.toString().replace("-", "");
    }

    private static String newReference() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    // --- reading -------------------------------------------------------------------------------------------------

    /** Throws {@link InvalidMessageException} if it does not follow the schema or says something we do not understand. */
    public Envelope read(WireMessage wire) {
        Document document = schemaOf(wire.role()).parse(wire.xml());
        BankId from = new BankId(need(document, "GrpHdr", "InstgAgt", "FinInstnId", "BICFI"));
        BankId to = new BankId(need(document, "GrpHdr", "InstdAgt", "FinInstnId", "BICFI"));
        try {
            return new Envelope(from, to, switch (wire.role()) {
                case ORDER -> new Message.Order(readOrder(document));
                case PAYEE_BANK_ANSWER -> new Message.PayeeBankAnswer(statusId(document), outcome(document));
                case PAYMENT_RESULT -> new Message.PaymentResult(statusId(document), outcome(document));
                case SETTLEMENT_NOTICE -> new Message.SettlementNotice(statusId(document), outcome(document));
                case PAYER_BANK_INQUIRY -> new Message.Inquiry(id(need(document, "TxInf", "OrgnlTxId")), Side.PAYER_BANK);
                case PAYEE_BANK_INQUIRY -> new Message.Inquiry(id(need(document, "TxInf", "OrgnlTxId")), Side.PAYEE_BANK);
            });
        } catch (IllegalArgumentException | ArithmeticException | DateTimeException e) {
            throw new InvalidMessageException("a " + wire.role() + " we do not understand: " + e.getMessage(), e);
        }
    }

    private static PaymentOrder readOrder(Document document) {
        if (!"1".equals(need(document, "GrpHdr", "NbOfTxs"))) {
            throw new InvalidMessageException("an instant payment message carries one payment");
        }
        String tx = "CdtTrfTxInf";
        Element amount = (Element) find(document, tx, "IntrBkSttlmAmt").orElseThrow(() -> new InvalidMessageException("no amount"));
        if (!"EUR".equals(amount.getAttribute("Ccy"))) {
            throw new InvalidMessageException("only euros");
        }
        Instant timeStamp = OffsetDateTime.parse(need(document, tx, "AccptncDtTm")).toInstant().truncatedTo(ChronoUnit.MILLIS);
        return new PaymentOrder(id(need(document, tx, "PmtId", "TxId")), timeStamp,
                new BankId(need(document, tx, "DbtrAgt", "FinInstnId", "BICFI")),
                new BankId(need(document, tx, "CdtrAgt", "FinInstnId", "BICFI")),
                new Iban(need(document, tx, "DbtrAcct", "Id", "IBAN")), need(document, tx, "Dbtr", "Nm"),
                new Iban(need(document, tx, "CdtrAcct", "Id", "IBAN")), need(document, tx, "Cdtr", "Nm"),
                Money.ofCents(new BigDecimal(amount.getTextContent()).movePointRight(2).longValueExact()));
    }

    private static PaymentId statusId(Document document) {
        return id(need(document, "TxInfAndSts", "OrgnlTxId"));
    }

    private static Outcome outcome(Document document) {
        String status = need(document, "TxInfAndSts", "TxSts");
        return switch (status) {
            case "ACCP" -> Outcome.accepted();
            case "RJCT" -> Outcome.rejected(ReasonCodes.parse(need(document, "TxInfAndSts", "StsRsnInf", "Rsn", "Cd")));
            default -> throw new InvalidMessageException("unknown status " + status);
        };
    }

    private static PaymentId id(String reference) {
        if (reference.length() != 32) {
            throw new InvalidMessageException("not one of our payment references");
        }
        return new PaymentId(UUID.fromString(reference.substring(0, 8) + "-" + reference.substring(8, 12) + "-"
                + reference.substring(12, 16) + "-" + reference.substring(16, 20) + "-" + reference.substring(20)));
    }

    private static Schema schemaOf(Role role) {
        return switch (role) {
            case ORDER -> Schema.PACS_008;
            case PAYEE_BANK_ANSWER, PAYMENT_RESULT, SETTLEMENT_NOTICE -> Schema.PACS_002;
            case PAYER_BANK_INQUIRY, PAYEE_BANK_INQUIRY -> Schema.PACS_028;
        };
    }

    private static String need(Document document, String... path) {
        return find(document, path).map(Node::getTextContent)
                .orElseThrow(() -> new InvalidMessageException("missing " + String.join("/", path)));
    }

    /** The first element at that path under the message. Text between the elements, as in an indented document, is not an element. */
    private static Optional<Node> find(Document document, String... path) {
        Node node = firstElement(document.getDocumentElement().getFirstChild(), null);
        for (String name : path) {
            node = node == null ? null : firstElement(node.getFirstChild(), name);
        }
        return Optional.ofNullable(node);
    }

    /** From that node on, the first sibling that is an element, with that name if one is given. */
    private static Node firstElement(Node from, String name) {
        Node node = from;
        while (node != null && (node.getNodeType() != Node.ELEMENT_NODE || name != null && !name.equals(node.getLocalName()))) {
            node = node.getNextSibling();
        }
        return node;
    }
}
