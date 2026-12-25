# 5. Messages leave through the database, already written

- Status: accepted
- Date: 2026-12-24
- [En español](../es/adr/0005-messages-leave-through-the-database.md)

## Context
Reserving the money and telling the clearing system are two different things, and the process can stop between them. Sent first,
the message may speak of a payment that does not exist; sent afterwards, it may never leave.

## Options
1. **Send inside the transaction.** The message cannot be taken back if the transaction fails.
2. **Send after it.** A stop in between loses the message.
3. **Write the message in the same transaction and let another task send it.** A stop in between sends it again.

## Decision
Option 3, in a table of each program's own database. The final ISO 20022 text is stored, not the data to build it: what was sent
can be read later exactly as it was, and sending it again sends the same. A message that cannot be delivered is tried again, more
and more slowly, up to every two seconds, and given up after fifty tries: by then something is wrong that trying again will not
mend. One that its reader refuses as not valid is marked with the answer it got and not sent again. Operations sees how many
messages ended either way.

A message that arrives and contradicts what its reader already knows (a payment completed that is now said to be rejected, a
settlement for a payment never received) is not an error for the sender to retry for ever: the reader leaves the payment as it
was, keeps the message as an incident for a person to look at and answers that it has read it.

`pacs.002` serves for three different things: the payee bank's answer, the result for the payer's bank and the notice for the
payee's bank. Which one it is travels in the `Message-Role` header, as each clearing system does in its own envelope.

## Consequences
- Messages may arrive twice, never zero times while there is somebody to receive them. Their readers must not mind, and do not.
- Kafka is not needed for this, and phase 1 has one piece less to run.
- Sent messages stay in the table. Cleaning them up is not done yet.
