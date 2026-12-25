-- What the bank's events say. The same event twice is one row.
create table movement (
    payment  uuid not null,
    kind     text not null check (kind in ('SENT', 'ARRIVED', 'RETURNED', 'RECEIVED')),
    account  text not null,
    other    text not null,
    cents    bigint not null,
    at       timestamptz not null,
    primary key (payment, kind)
);
create index on movement (account, kind, at);
create index on movement (account, other) where kind = 'ARRIVED';

-- Every answer, with all it takes to explain it and to repeat it.
create table decision (
    id                  uuid primary key,
    at                  timestamptz not null,
    payer               text not null,
    payee               text not null,
    accepted_warning    uuid references decision,
    amount_cents        bigint not null,
    balance_cents       bigint not null,
    name_check          text not null,
    payee_known_seconds bigint,
    recent_payments     int not null,
    received_cents      bigint not null,
    sent_cents          bigint not null,
    rules_version       text not null,
    verdict             text not null check (verdict in ('ALLOW', 'WARN', 'STOP')),
    points              int not null,
    reasons             text not null,
    warning_accepted    boolean not null
);
create index on decision (payer, at desc);

create function decisions_do_not_change() returns trigger language plpgsql as $$
begin
    raise exception 'a decision is never changed';
end $$;
create trigger decision_append_only before update or delete or truncate on decision
    for each statement execute function decisions_do_not_change();
