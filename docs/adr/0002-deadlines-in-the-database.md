# 2. Deadlines live in the database, not in a timer

- Status: accepted
- Date: 2026-12-24
- [En español](../es/adr/0002-deadlines-in-the-database.md)

## Context
At ten seconds without an answer the payer's money must be released (EPC004-16 2025 v1.1, 4.2.3 D). An in-memory timer is
lost if the process stops at second six, and the customer's money stays blocked.

## Decision
The deadline is stored with the payment, in the transaction that reserves the money. A worker reads the list of expired
ones without locking them, then opens one transaction for each, which locks the payment and looks at its state again. An answer and
the deadline compete for that same lock, so exactly one of them wins. The time stamp is taken once, by the payer's bank. The clock is a port: tests move time forward, they do not sleep.

## Consequences
- After a restart, expired payments are closed at once. A payment in trouble does not hold up the others.
- Several instances can share the work; now and then two will look at the same payment, and the second one does nothing.
- Precision depends on how often the worker looks: every 50 ms.
