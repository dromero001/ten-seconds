-- What the customer had already sent to the same payee that day: a large amount in parts is still a large amount (rules 2026-12-26).
alter table decision add column sent_to_payee_cents bigint not null default 0;
