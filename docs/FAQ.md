# Questions and answers

[En español](es/FAQ.md)

## Why is it called "Ten Seconds"?
Ten seconds is how long a European instant payment has to arrive or be undone, counted from the moment the bank receives the
order. The project is about what happens around that limit, so it is named after it. "Seconds" also says at once that this is
about time, not about yet another list of accounts. It is an English name because the vocabulary of the subject (*instant
payment*, *time-out*) is English in the official documents.

## Is it a real bank? Is it connected to one?
No. Two invented banks, an invented clearing system, invented people and money. The rules it follows are real and each one cites
the document it comes from.

## Why ten seconds and not five?
Both exist. Five is the target, ten is the limit after which the payer's money must be available again. In between, the payee's
bank has until second seven to answer the clearing system and its answer until second nine to reach the payer's bank. See
[the rules we implement](DESIGN.md#the-rules-we-implement).

## If there is no answer in ten seconds, has the payment failed?
Nobody knows yet, and that is the point. The payer gets the money back, but the payment is *unconfirmed*, not *rejected*.
See [ADR 3](adr/0003-late-confirmation.md).

## Why does the page say "do not repeat it"?
Because the first payment may still complete. Repeating it could pay twice.

## What happens if two answers contradict each other?
Nothing, to the payment: it stays as it was, because no program can tell which answer is the true one. The second answer is kept
as an incident, Operations sees it on their page, and a person finds out. See [ADR 5](adr/0005-messages-leave-through-the-database.md).

## Pressing "Send" twice, does it pay twice?
No. Each order carries its own key and the same key is the same payment.

## Why does a third party decide, instead of the two banks?
Because any "received" between two banks can also get lost, and so can the "received" of the "received".
See [ADR 4](adr/0004-the-clearing-system-decides-once.md).

## Why is the name only checked, and not used to stop the payment?
The European rules make the bank warn and let the customer decide. A name that does not match does count in
[the fraud check](FRAUD.md), which can stop a payment when there are more signs.

## Can I skip the name check?
The page always does it, and a program that talks to the bank directly cannot skip it either: an order whose name was not
checked, or was checked and then changed, is checked by the bank itself before the fraud rules look at it. The check is the
bank's duty under Regulation (EU) 2024/886, not the customer's choice.

## Why rules and not artificial intelligence, to look for fraud?
Because the customer is owed an explanation, and so is whoever reviews the case months later. "The model says so" is not one. With
rules, each warning says what was seen and what to check, and [we know what they miss](FRAUD.md#how-well-it-works).

## If the fraud check is down, can nobody pay?
Payments under 500 € go out, marked as not checked. Larger ones wait until it is back.

## Who can break the network?
Only somebody signed in as Operations, from the bank's own page. The clearing system and the fraud checks take those orders from
the banks alone, which send them a secret the configuration gives to the three programs. See
[ADR 8](adr/0008-demo-controls-go-through-the-bank.md).

## Why does it show the code that should go to my phone?
Because it is a demonstration and there is no phone. In a real bank the message would also say how much and to whom, which is what lets
the customer see that somebody has changed something. See [ADR 7](adr/0007-sign-in-and-one-time-codes.md).

## Is it accessible?
That is the aim, and [here is what has been checked and what has not](ACCESSIBILITY.md).

## How do you know it works?
A test with thousands of payments while everything fails, checked to the cent; and ten deliberate faults put into the code to see
whether the tests noticed. Nine were caught; the tenth led to one more test.

## Was it written with AI?
Yes, with an AI programming agent. The design and the decisions were reviewed and approved by the author.

## Why is TypeScript still on version 6 when 7 is out?
Because Angular 22 only builds with TypeScript 6.0.x, and the build refuses anything else. Dependabot proposed TypeScript 7 the day it was
switched on; the build failed, so that major version is excluded in `.github/dependabot.yml` until an Angular that accepts it is in.
