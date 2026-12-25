-- empty: it went out without being checked, because the check did not answer
alter table outgoing_payment add column fraud_decision uuid;

create table event (
    id            bigint generated always as identity primary key,
    kind          text not null check (kind in ('SENT', 'ARRIVED', 'RETURNED', 'RECEIVED')),
    payment       uuid not null,
    account       text not null,
    other         text not null,
    cents         bigint not null,
    at            timestamptz not null,
    published_at  timestamptz,
    unique (payment, kind)
);
create index on event (id) where published_at is null;
