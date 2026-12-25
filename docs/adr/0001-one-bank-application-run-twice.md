# 1. One bank application, run twice

- Status: accepted
- Date: 2026-12-24
- [En español](../es/adr/0001-one-bank-application-run-twice.md)

## Context
An instant payment needs two banks that do not trust each other's memory. One application holding both would let a shortcut (a
shared table, one transaction for both sides) hide the problem the project is about.

## Decision
A single `bank` application started twice, each instance with its own database and identity. They only exchange messages.

## Consequences
- No distributed transaction exists: agreement is reached with messages, idempotency and reconciliation, as between real banks.
- One code base to maintain; both roles, paying and being paid, are always tested.
- More to start than a monolith. The demo does it with one command.
