# 3. A confirmation that arrives after the money was released

- Status: accepted by the owner with the start of phase 1
- Date: 2026-12-24
- [En español](../es/adr/0003-late-confirmation.md)

## Context
At 10 s without an answer, the payer's bank releases the money and tells the customer, but it cannot declare the payment
rejected. If a positive confirmation arrives later, the payee has been paid and the payer may have spent the money. The
rulebook only requires informing the customer; the rest is up to the bank (EPC004-16 2025 v1.1, 1.4 step 8, and Annex III).

## Options
1. **Ignore it.** The bank silently loses the amount: the clearing system has already taken it from the cover.
2. **Debit the customer, always.** Simple, but it can leave an overdraft the customer did not cause.
3. **Debit if there is money; otherwise the bank carries it.** The shortfall goes to a "late confirmations to recover" account.

## Decision
Option 3. In one transaction: payment to `COMPLETED_LATE`; debit the customer if the available balance covers it; if not,
book the whole amount to the recovery account for a person to look into. The customer is told either way.

At 10 s the customer reads "we do not know yet whether it arrived; your money is available again, but the payment may still
complete: do not repeat it", never "the payment failed".

## Consequences
- The books balance in every case, and what the bank is owed is visible instead of lost.
- Whether a bank may debit after releasing the money depends on its contract with the customer. This is a modelling decision,
  not legal advice.
