package io.github.dromero001.tenseconds.protocol;

import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;

/**
 * What the banks and the clearing system tell each other. Any message may arrive late, twice, out of order or never, so
 * each one says everything its reader needs, and reading it twice changes nothing.
 */
public sealed interface Message {

    PaymentId paymentId();

    /** Payer's bank → clearing → payee's bank ({@code pacs.008}). */
    record Order(PaymentOrder order) implements Message {
        @Override
        public PaymentId paymentId() {
            return order.id();
        }
    }

    /** Payee's bank → clearing: whether it can credit the account ({@code pacs.002}). */
    record PayeeBankAnswer(PaymentId paymentId, Outcome outcome) implements Message {
    }

    /** Clearing → payer's bank: how the payment ended ({@code pacs.002}). */
    record PaymentResult(PaymentId paymentId, Outcome outcome) implements Message {
    }

    /**
     * Clearing → payee's bank: whether its answer arrived in time. Without this certainty the payee's bank must not make the
     * money available (EPC004-16 2025 v1.1, 1.4 step 5 and 4.2.3 C).
     */
    record SettlementNotice(PaymentId paymentId, Outcome outcome) implements Message {
    }

    /** A bank → clearing: "I have no answer, how did it end?" ({@code pacs.028}; EPC004-16 2025 v1.1, 4.2.3 D). */
    record Inquiry(PaymentId paymentId, Side asking) implements Message {
    }

    enum Side { PAYER_BANK, PAYEE_BANK }
}
