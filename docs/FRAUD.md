# The fraud check

[En español](es/FRAUD.md)

## What it looks at

| Reason | When | Points |
|---|---|---|
| `HIGH_AMOUNT_TO_NEW_PAYEE` | 1,000 € or more, counting what went to the same payee that day, to somebody first paid less than a day ago, or never | 40 |
| `NAME_DOES_NOT_MATCH` | The payee's bank said that the name is not that of the account | 40 |
| `MONEY_PASSING_THROUGH` | 500 € or more came in within a day, and 90 % of it is leaving | 40 |
| `MOST_OF_THE_BALANCE` | 300 € or more that are at least 80 % of the balance | 30 |
| `MANY_PAYMENTS` | The fifth payment, or a later one, in ten minutes | 30 |

From 60 points the customer reads the reasons, each with something to check, and decides. From 100 the payment does not go out. No
reason is enough on its own. The numbers are in one place, `Rules.CURRENT`, with a version.

A warning read is good for that one order, for a quarter of an hour, and only if the rules would say the same again. The same
amount to the same payee under a new order key is a new warning: reading one does not open the door to repeating the payment.

## How well it works

With **invented** customers: 20,000 people, three months. Their habits, and the tricks of whoever deceives them, are guesses written
before looking at the result. **This says nothing about real fraud**; it shows what these rules see and what they do not.

| What it was | Payments | Warned | Stopped | Noticed, of the payments | Noticed, of the money |
|---|---|---|---|---|---|
| `HONEST` | 304855 | 1404 | 41 | 0.5 % | 8.6 % |
| `FAKE_BANK_CALL` | 60 | 31 | 17 | 80.0 % | 83.5 % |
| `FAKE_SALE` | 65 | 0 | 0 | 0.0 % | 0.0 % |
| `STOLEN_ACCESS` | 399 | 67 | 7 | 18.5 % | 18.7 % |
| `BORROWED_ACCOUNT` | 68 | 51 | 1 | 76.5 % | 82.9 % |

A test works these figures out again and fails if this page says anything else.

What they say:

- **A fake sale goes unnoticed, always.** It looks like any purchase: a medium amount to somebody new. Seeing it takes something
  that these rules do not have, such as other customers' complaints about the same account.
- **With stolen access, the first payments get through.** The fifth in ten minutes is noticed, if something else is odd too. The bank
  tells the check how many it has already sent, so the fifth is seen even before its events have arrived.
- **A large amount in parts is counted as a whole** (rules 2026-12-26): three payments of 400 € to the same new payee in a day are
  1,200 € for the first rule. It changed none of the figures above, because nobody in the invented set pays that way; it is there
  because real fraud does.
- **Eight of every nine warnings go to honest customers**, even though only one honest payment in two hundred is disturbed. Fraud is
  rare, so it always happens; it is why the warning asks and explains instead of accusing.
- **The fake bank call and the borrowed account, those with the largest payments, are noticed three times out of four or more.** In the call,
  a calm question also helps: somebody is on the phone telling the customer to hurry.

We have not adjusted the rules to improve the table: with data we invented ourselves, that would only be cheating.

## When it says stop

A stopped payment cannot be forced from the page: the customer is told that the money is still in the account and that, if we are
wrong, they should call the bank, where a person can look at the stored decision and at the customer. In this demonstration nobody
answers the phone. The same payment can be tried again later, and will go through when what the rules look at has changed: the
name checked, the payee no longer new, fewer payments in the last minutes.

## When it does not answer

The bank waits 300 ms. After that, a payment under 500 € goes out and is marked as not checked; a larger one does not, and the
customer is told to try later.

## Explaining a decision months later

Each answer is stored with everything the rules saw, the version of the rules and the result, and the database does not let anybody
change it. The same facts and the same version always give the same result: a test checks it.
