-- Who ordered each payment and with which one-time code, for the day somebody asks.
alter table outgoing_payment add column ordered_by text, add column confirmation_id uuid;

-- Every attempt to come in, so that a quarter of an hour's closed door leaves a trace after a restart.
create table sign_in (
    id        bigint generated always as identity primary key,
    username  text not null,
    at        timestamptz not null default now(),
    outcome   text not null check (outcome in ('SIGNED_IN', 'WRONG_PASSWORD', 'DOOR_CLOSED'))
);
create index on sign_in (at desc);
create trigger sign_in_append_only before update or delete or truncate on sign_in
    for each statement execute function the_past_does_not_change();
