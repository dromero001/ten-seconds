package io.github.dromero001.tenseconds.bank;

import java.util.List;
import java.util.UUID;

/** What the fraud check said of an order. */
public sealed interface Screening {

    /** Nothing against it, or the customer has read what there is. */
    record Allowed(UUID decision) implements Screening {
    }

    /**
     * @param decision to be sent back by a customer who wants to go ahead
     * @param conclusive whether the customer cannot go ahead
     * @param reasons the codes of the rules; the texts belong to the page
     */
    record Suspicious(UUID decision, boolean conclusive, List<String> reasons) implements Screening {
        public Suspicious {
            reasons = List.copyOf(reasons);
        }
    }

    /** It failed or took too long. */
    record NotAvailable() implements Screening {
    }
}
