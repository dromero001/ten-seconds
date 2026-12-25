# 8. The demonstration's controls go through the bank

- Status: accepted
- Date: 2026-12-25
- [En español](../es/adr/0008-demo-controls-go-through-the-bank.md)

## Context
Operations can break the network (delay, lose or duplicate messages at the clearing system) and silence a fraud check, to show what
the banks do then. Until now the page called the clearing system and the fraud check directly, and those two accepted the call from
anybody: any customer, or any program on the computer, could silence the fraud check of both banks. The fraud check's questions
were open too: anybody could ask it, and every question is stored for ever.

## Options
1. **Leave them open.** It is a demonstration. But it is also a demonstration of what a bank should look like, and a fraud check that
   anybody can switch off does not look like one.
2. **Give the clearing system and the fraud check a sign-in of their own.** More users, more pages, more to explain.
3. **Only the banks talk to them, with a secret shared by configuration, and the bank asks Operations who they are.**

## Decision
Option 3. The bank offers the controls under `/api/operations`, for the Operations role only and with the page's token; it passes
them on to the clearing system and to its fraud check with the header `X-Demo-Controls`, whose value comes from the configuration of
the three programs (`controls.secret`). Those two refuse without it the faults, the silence and the fraud check's questions. What
stays open is what must be: the messages between the programs (the known limits of the design say why) and their health.

The demonstration started with one command invents the secret each time it starts. Docker Compose writes it in the file: nothing in
it is a secret worth the name, since the programs listen only on the computer they run on.

## Consequences
- The page talks only to its own bank: the content security policy allows nothing else, and the clearing system and the fraud check
  no longer need to know which pages exist.
- A program on the same computer can still read and change the invented money in the databases, and the messages between the
  programs still carry no signature. The secret closes the controls, not the rest.
