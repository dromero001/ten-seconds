create table outbox (
    id            bigint generated always as identity primary key,
    recipient     text not null,
    role          text not null,
    xml           text not null,
    created_at    timestamptz not null default now(),
    attempts      int not null default 0,
    next_attempt  timestamptz not null default '-infinity',
    sent_at       timestamptz
);
create index on outbox (id) where sent_at is null;
