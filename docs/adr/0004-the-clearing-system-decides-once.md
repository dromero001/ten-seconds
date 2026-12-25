# 4. The clearing system decides once; whoever has no answer asks

- Status: accepted
- Date: 2026-12-24
- [En español](../es/adr/0004-the-clearing-system-decides-once.md)

## Context
With messages that can be lost, the two banks cannot agree by talking to each other: however many confirmations are added, the
last one can always be the lost one. Somebody has to be the reference.

## Decision
The clearing system fixes the outcome of each payment in one transaction and never changes it. Messages only spread that
outcome. A bank without an answer asks from second nine (EPC004-16 2025 v1.1, 4.2.3 D), more and more slowly and for as long as
it takes, and always gets the same reply.

If a bank asks about a payment that never arrived, the clearing system closes it as rejected before answering. If the order
turns up later, delayed on the way, it does not go ahead.

The payee's bank says yes, but gives the money only when it knows that its yes arrived in time.

## Consequences
- Losing any message only costs time.
- While the clearing system is down, doubtful payments stay doubtful. No bank guesses.
- The clearing system takes from each bank only what is that bank's to say: an order spends the cover of the bank that sends it,
  and only the payee's bank may answer for its customer. Anything else is refused as not valid and never sent again.
