# 6. The fraud check is a separate program, fed by events

- Status: accepted
- Date: 2026-12-25
- [En español](../es/adr/0006-fraud-check-apart-fed-by-events.md)

## Context
The rules need the customer's history, and must never be the reason why nobody can pay. They will also change far more often than
the ledger.

## Options
1. **Inside the bank, reading its tables.** Always up to date. But a slow query holds up payments, and every change to a rule is a
   new version of the program that keeps the money.
2. **Apart, asking the bank for the history each time.** Two more calls within the ten seconds.
3. **Apart, with its own copy of the history, fed by the bank's events.** It answers from its own database.

## Decision
Option 3, one for each bank. The bank writes each event in the transaction that causes it and then publishes it in Kafka, with the
account as key so that each account's events are read in order. The fraud check keeps them, once each.

The bank asks before reserving, with no transaction open, and then looks again at what it checks itself (the key, the amount, the
accounts, the balance, which may have changed); the fraud check's answer is not asked for twice. It waits
300 ms. What the name check said is taken from the bank's own memory, not from the page; and if the customer skipped it, or paid a
name other than the one checked, the bank asks itself before judging the order.

## Consequences
- With Kafka or the fraud check down, payments go on, with the limits in [the fraud check](../FRAUD.md#when-it-does-not-answer). The
  events wait in the bank's database.
- The history is a moment behind. Several payments ordered within the same second may not see each other, and somebody who has
  stolen an access would order them exactly like that. So the bank sends with each question its own count of the payer's payments
  in the last minutes, and the check uses the higher of the two.
- An event may arrive twice and must not count twice. The database makes sure of it.
- Events carry accounts and amounts, never names.
- The topic belongs to the fraud check, which reads it: it creates it, with its partitions, and the bank only writes. A bank that
  starts before its fraud check finds the topic created on its first event with the broker's defaults; the fraud check then raises
  the partitions to its own number when it starts. In Docker Compose the fraud checks start with the clearing system, before the
  banks.
- The question carries the order's key, and a warning the customer accepted counts only for that key: it cannot be reused to repeat
  the payment.
