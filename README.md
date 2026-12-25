# Ten Seconds

SEPA instant payments between two simulated banks: the payee's name is checked, rules that can be explained look for fraud, and the money arrives or comes back
within ten seconds, even when messages get lost. [En español](LEEME.md)

**Status: the three phases are done.** Payments, name check, explainable fraud check and an accessible web app in four languages.
Basque and French have not been reviewed by a speaker yet, and the app says so.

> A portfolio project. Not a bank, not certified, not connected to any real payment system. All customers and money are invented.

## Why "Ten Seconds"

Because ten seconds is the promise of a European instant payment: counted from the moment the bank receives the order, the money
has reached the payee or it is available to the payer again. It is the law in the euro area (Regulation (EU) 2024/886) and the
number that shapes everything here: what happens at second five, seven, nine and ten, and above all at second twelve.

## The question it answers

Ten seconds pass and nobody has said whether the payment arrived. The rules say: give the customer the money back. Two seconds
later the answer comes: *it did arrive*. Now the payee has been paid and the payer has the money too. Who pays?

[Our answer](docs/adr/0003-late-confirmation.md), and [how three systems that lose messages agree](docs/adr/0004-the-clearing-system-decides-once.md).

## Try it

With Java 25 and nothing else, not even a database, Kafka or Node:

```
./gradlew :demo:run
```

Open bank A at http://localhost:8101 and bank B at http://localhost:8102, in two windows. The sign-in
page has test people to choose from. Send a payment. Then sign in as Operations, choose "The answer takes twelve seconds" and send
another one. To meet the fraud check, send 2,100 € to somebody new: with the 2,500 € the test people start with, that is a high
amount to a stranger and most of the balance at once, which is what it takes to be warned.

With Docker instead, and data that stays: `docker compose up --build`.

Everybody knows the password and there is no HTTPS, so the programs only listen on your own computer. `:demo:run` also starts a
PostgreSQL and a Kafka of its own, without a password, that any program on your computer can reach: run it as an ordinary user,
never as an administrator.

## Proof, not promises

`./gradlew :failure-tests:test` puts 5,000 orders through two banks and a clearing system, eight times, while the network
loses, repeats, delays and reorders messages and the processes die in the middle of a transaction. Then once more, with 1,500
orders, on real PostgreSQL databases and with the official ISO 20022 messages. At the end it checks, to the cent, that:

- the three sets of books agree on every payment, and no payment was applied twice;
- the customers have, between them, exactly the money they started with, plus what the banks carry for them;
- nobody was left with an overdraft, or waiting;
- the trouble was real: late confirmations, money the bank had to carry and answers that came too late all happened.

It runs on a clock that only moves when told, so the same seed always tells the same story.

And the fraud check is measured, with invented customers, [with what it misses included](docs/FRAUD.md#how-well-it-works).

The web app is tried in a real browser: a payment only with the keyboard, ten seconds without an answer, the fraud warnings, and every page in
the four languages, light and dark, at 320 pixels wide and against the automatic checks of WCAG 2.2 AA. [What that does not
prove](docs/ACCESSIBILITY.md).

## What is here

| Module | |
|---|---|
| `domain` | Money, IBAN, name matching, double-entry ledger, deadlines. No dependencies |
| `protocol` | What the banks and the clearing system tell each other |
| `iso20022` | Those messages as ISO 20022 XML, checked against the official schemas |
| `bank` | Sending and receiving payments |
| `clearing` | The clearing system |
| `fraud` | The fraud rules and why they said what they said |
| `postgres` | The books and the messages waiting to be sent, in PostgreSQL |
| `apps` | The programs: HTTP, configuration and who may do what |
| `web` | The web app, in Angular |
| `demo` | Everything running with one command |
| `failure-tests` | One payment second by second, and the storm |

Java 25, Spring Boot, PostgreSQL, Kafka, Angular. `./gradlew check` runs everything.

[Design](docs/DESIGN.md) · [Fraud check](docs/FRAUD.md) · [Accessibility](docs/ACCESSIBILITY.md) · [Decisions](docs/adr) · [Glossary](docs/GLOSSARY.md) · [Questions and answers](docs/FAQ.md)

## Licence

[MIT](LICENSE). It does not cover the message schemas in `iso20022/src/main/resources/iso20022`: they are the official ones, published by
ISO 20022, and stay under its terms.
