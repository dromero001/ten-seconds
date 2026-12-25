package io.github.dromero001.tenseconds.iso20022;

import java.util.Objects;

/**
 * A message as it travels: the ISO 20022 document and what it is for. Two messages may use the same document
 * ({@code pacs.002}): the role, which goes in the envelope and not in the document, tells them apart.
 */
public record WireMessage(Role role, String xml) {

    public enum Role {
        ORDER, PAYEE_BANK_ANSWER, PAYMENT_RESULT, SETTLEMENT_NOTICE, PAYER_BANK_INQUIRY, PAYEE_BANK_INQUIRY
    }

    public WireMessage {
        Objects.requireNonNull(role);
        Objects.requireNonNull(xml);
    }
}
