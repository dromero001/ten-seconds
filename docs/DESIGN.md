# Ten Seconds — design

[En español](es/DESIGN.md)

SEPA instant payments between two simulated banks: the payee's name is verified before the customer authorises, explainable
rules look for fraud, and the money arrives, or comes back, within ten seconds. When a message gets lost, nobody loses a cent.

Status: approved by the owner (24/12/2026). The three phases are done, except for the optional AI assistant.

## Why this project

Since 9 October 2025, banks in the euro area must check the payee's name before a transfer (Regulation (EU) 2024/886). The
easy half of an instant payment is the one where everything works. This project is about the other half: a bank that answers
late, or never, while a customer is looking at the screen.

It complements [SEPA Ledger](https://github.com/dromero001/sepa-ledger), a Kotlin desktop application for batch transfers and
payment files. This one is a set of Java services with a web app.

## Owner decisions (24/12/2026)

- One repository: instant payments, fraud checks and an accessible web app.
- The web app speaks Spanish, Basque, English and French.
- Java, Spring Boot, PostgreSQL, Kafka, Docker and Angular.
- No name, logo or colours of a real bank.
- All documentation in Spanish and English.

## The rules we implement

Read in the primary documents, not in summaries, which disagree with each other:

| Rule | Value | Source |
|---|---|---|
| Verification of payee: maximum response time | 5 s, preferably 1 s or less | EPC218-23 v1.0, 3.3.2 |
| Verification results | `MTCH`, `CMTC` (with the registered name), `NMTC`, `NOAP` | EPC103-24 v1.1.1, 4.2.5 |
| How to compare names | clean-up, match, close match, no match | EPC288-23 v1.0 |
| Clock starts | when the bank receives the authorised order (Time Stamp) | EPC004-16 2025 v1.1, 4.2.1 |
| Target execution time | 5 s | same, 4.2.3 B |
| Hard time-out: the payee's bank must have confirmed to the clearing system | 7 s | same, 4.2.3 C |
| The confirmation must reach the payer's bank | 9 s | same, 4.2.3 C |
| No answer: the payer's money is released and the payer is told | 10 s | same, 4.2.3 D |

Two consequences shape the whole design:

1. **The payer's bank cannot decide on its own that a payment failed** (4.2.3 C). At 10 s it gives the customer the money back,
   but the payment is *unconfirmed*, not *rejected*, and the cover at the clearing system stays reserved.
2. **A positive answer may arrive after those 10 s** (1.4, step 8). The payee has been paid and the payer has the money back. The
   rulebook leaves what happens next to the bank, so it is a decision of ours: see [ADR 3](adr/0003-late-confirmation.md).

## The parts

```
  web ──► Bank A ──► clearing system ──► Bank B
            │  ◄── name check, directly ──►  │
            ├── PostgreSQL A   PostgreSQL C  ├── PostgreSQL B
            └── fraud check A                └── fraud check B     (each fed through Kafka, with its own PostgreSQL)
```

- **bank**: one Spring Boot application, started twice with different configuration, each with its own database. Both can pay
  and be paid. The two share no tables and no memory: they only exchange messages.
- **clearing system**: reserves each bank's cover, passes the messages on, applies the 7 s limit, and can misbehave on
  request: delay, lose or duplicate messages. It stands for a real clearing system; it is not one.
- **web**: an Angular application served by each bank, for its customers and for its own people, who have the controls that break the
  network.

## Phase 1: payments

1. **Accounts and ledger.** Double entry, append-only, balances derived from postings. A reservation is a posting to a
   "payments in flight" account, so the available balance is always right.
2. **Verification of payee.** Bank A asks bank B before the customer authorises. Close match returns the registered name; no
   match warns in plain words and lets the customer decide; no answer in 5 s is shown as "could not be checked", never as a match.
   Each account can ask 30 times an hour, and the bank asked answers about each of its accounts at most a hundred times an hour,
   so the check cannot be used to find out who owns an account, not from the page and not by talking to a bank directly. The check is the bank's
   duty, not the customer's choice: an order whose name the customer did not check, or checked and then changed, is checked by
   the bank before it is judged.
3. **Payment.** Authorise → reserve → send → confirm. An idempotency key per order: pressing twice pays once.

```
SENT ──► COMPLETED
  ├────► REJECTED         (money released)
  └────► UNCONFIRMED      (10 s, money released)
             ├────► REJECTED
             └────► COMPLETED_LATE  (ADR 3)
```

   Reserving and sending are one transaction, so a payment is born `SENT`. A refused order (not enough money, unknown bank)
   records nothing: the customer corrects it and tries again.

4. **Survives a crash.** Messages leave through an outbox written in the same transaction as the ledger. What an incoming
   message does depends on the state of its payment, so a duplicate changes nothing; two answers that contradict each other
   leave the payment as it was and are kept as an incident for a person, instead of choosing one. Deadlines live in the database:
   after a restart, a payment that passed its 10 s is closed at once.
5. **ISO 20022 messages** between banks and clearing system (`pacs.008.001.08`, `pacs.002.001.10`,
   `pacs.028.001.03`), checked against the official schemas when written and when read.

**Done when** a test runs thousands of payments while the simulator delays, loses, duplicates and reorders messages and a bank
restarts in the middle, and at the end the books of both banks and the clearing system agree to the cent, with no payment
applied twice.

## Phase 2: explainable fraud checks

How it ended up: [the fraud check](FRAUD.md) and [ADR 6](adr/0006-fraud-check-apart-fed-by-events.md).

- Runs between authorisation and reservation, with a budget of 300 ms inside the ten seconds.
- **Rules with a name, not a black box**: new payee with a high amount, name that did not match, many payments in few minutes,
  most of the balance leaving at once, account that receives and empties. Each one gives points and a reason.
- Result: allow, warn the customer (says why and what to check), or stop. Thresholds are configuration, versioned; each
  decision stores the rules, their version and the data they saw, so it can be explained and replayed months later.
- **If the check fails or is late**, payments under a configured amount go through and are marked; the rest are refused.
- Kafka enters here: payment events feed the per-customer and per-account history that the rules read.
- Measured with an invented, labelled data set: how much fraud it catches and how many honest customers it bothers. Both
  figures are published, good or bad. An invented set says nothing about real fraud, and the README will say so.
- Optional AI assistant: rewrites the stored reason in the customer's words and language. It never decides, never sees names or
  IBANs, and without it there is a fixed text for each rule.

## Phase 3: web

How it ended up: [accessibility](ACCESSIBILITY.md) and [ADR 7](adr/0007-sign-in-and-one-time-codes.md).

- **Customer**: sign in, accounts, pay (payee, name check, amount, confirm), live progress during the ten seconds, history.
- **Confirming a payment** shows amount and payee and the confirmation is valid only for those two: change one and it must be
  confirmed again. The one-time code is simulated on screen, clearly labelled.
- **Operations**: payments by state, unconfirmed and late ones, controls of the clearing simulator.
- **Accessible**: WCAG 2.2 AA. Large type without breaking, full use with keyboard and screen reader, status never told by colour
  alone, plain words. Automatic checks with axe in CI, plus a manual pass; the automatic ones do not find everything.
- **Four languages**, switchable without reloading, with dates and amounts in each one's format. A test fails if a text is missing
  in any. **Basque and French are reviewed by a speaker before being announced as supported.**

Phases 1 and 2 include the smallest screens they need to be shown; phase 3 makes them a product.

## Technology

| | Choice | Why |
|---|---|---|
| Language | Java 25 (LTS) | What Spanish banking job adverts ask for |
| Framework | Spring Boot 4.2 | Same |
| Database | PostgreSQL, plain SQL | Constraints and locks do real work here; no ORM hiding them |
| Messages | HTTP + outbox (phase 1), Kafka (phase 2) | Kafka enters when there is something to feed with it |
| Web | Angular 22 | Same as Java |
| Build | Gradle, one module per part | Same as the owner's other projects |
| Tests | JUnit, embedded PostgreSQL, Playwright + axe | Everything but the full stack runs without Docker |
| Operation | Docker Compose, GitHub Actions; health and the five-second figure on the Operations page | One command to try it; no tracing, which a real deployment would add |

## Known limits

- The clearing system sends messages one at a time. A bank that takes the connection and does not answer delays each message by up
  to 2 s, the other bank's too. The money stays safe, but payments would miss their deadlines.
- The limit on name checks, their latest results, the sessions and the one-time codes are kept in memory: when the bank restarts,
  customers sign in again and a name already checked counts as "could not be checked".
- The programs do not identify themselves to each other, except for the demonstration's controls and the fraud check's questions,
  which only a bank may send ([ADR 8](adr/0008-demo-controls-go-through-the-bank.md)); there is no HTTPS and the demonstration's
  password is public. That is why they only listen on the computer they run on. Concretely, a program on that same computer could
  send a bank a `pacs.002` as if it were the clearing system and complete or reject a payment, or send the clearing system an order
  in a bank's name (the clearing system does check that the sender named in the message is the bank whose cover it spends, [ADR 4](adr/0004-the-clearing-system-decides-once.md),
  but not that the message really came from it). The demonstration is only worth anything if nothing hostile runs on the same
  machine. Real participants sign their messages and talk over mutually authenticated connections; this one does not.
- Every deadline counts from the time stamp the payer's bank puts, so the clocks of the three programs are assumed to be kept in time
  (NTP). A time stamp more than two seconds in the future is refused by the clearing system and by the payee's bank, because it
  would give the payment more time than it has; a clock behind only makes payments look older, and so time out sooner.
- `:demo:run` starts an embedded PostgreSQL that trusts every local connection as superuser and a Kafka broker without
  authentication. Any program on the same computer can read and change the invented money, and PostgreSQL can run commands with
  the identity of whoever started the demo. Harmless for a demonstration run as an ordinary user; never run it with
  administrator privileges.

## What it is not

Not a bank and not certified: no real connection to a clearing system or another bank, invented customers and money, simulated
strong authentication, no sanctions screening, no refunds or recalls. The README lists this at the top.

## Risks

- **Scope.** Three phases that can each be shown alone; stopping after the first still leaves a complete story.
- **Rules misread.** Each rule cites its section in the test that checks it.
- **Looks like a tutorial.** What sets it apart is the failure test and the late confirmation, so they come first.
