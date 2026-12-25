# 7. A session in a cookie, and a code for each payment

- Status: accepted
- Date: 2026-12-25
- [En español](../es/adr/0007-sign-in-and-one-time-codes.md)

## Context
Signing in is not enough to move money: whoever finds the session open, or changes the payee on its way, could pay themselves.
European rules ask for a code linked to the amount and the payee, for a limit to wrong attempts and for closing the session after five
minutes of nobody being there (Regulation (EU) 2018/389, articles 4 and 5).

## Decision
- **Session**: a cookie that the page cannot read (`HttpOnly`, `SameSite=Strict`), kept by the bank. Not a token in the browser's
  storage, which any script on the page could take. Whatever changes something also needs a token that only our page receives.
- **Code**: six digits, for one payer, payee, name and amount. Three tries, five minutes, one payment. The same payment can be sent
  again with it, so that a lost answer or a fraud warning does not ask for another.
- **Five wrong passwords** close the door for a quarter of an hour, to that username.
- **Each to their own**: an account of somebody else's is answered as one that does not exist.
- The page also counts the minutes without anybody there, because it asks for news by itself and that would keep the session open.

## Consequences
- The code is shown on the page: this is a demonstration. In a real bank it would go to the phone with the amount and the payee, and
  that is where the customer would see that something had been changed.
- Anybody can close somebody else's door for a quarter of an hour by getting the password wrong. A real bank would combine it with where
  the attempts come from.
- The page can ask for as many codes as it likes: in the demonstration they cost nothing. A real bank, which sends them to a phone,
  would limit them per customer and hour.
- The bank's session ends five minutes after the last request, and the page asks for news by itself, so it is the page that counts
  the minutes without anybody there and signs out. A real bank would also end the session after an absolute time, whatever the page
  does.
- Sessions, codes and attempts are in memory: restarting the bank signs everybody out. What has to last does: each payment keeps who
  ordered it and with which code, and every attempt to sign in, failed or not, is written in the database. Operations sees the
  failed ones of the last day.
