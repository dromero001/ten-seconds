create table participant (
    bank   text primary key,
    -- what it can still use as cover; never below zero, whatever the program does
    cents  bigint not null check (cents >= 0)
);

create table payment (
    id          uuid primary key,
    -- all null when a bank asked about an order that never arrived
    time_stamp  timestamptz,
    payer_bank  text,
    payee_bank  text,
    payer       text,
    payer_name  text,
    payee       text,
    payee_name  text,
    cents       bigint check (cents > 0),
    outcome     text check (outcome in ('ACCEPTED', 'REJECTED')),
    reason      text,
    check (num_nulls(time_stamp, payer_bank, payee_bank, payer, payer_name, payee, payee_name, cents) in (0, 8)),
    check (time_stamp is not null or outcome is not null),
    check ((outcome is not distinct from 'REJECTED') = (reason is not null))
);
create index on payment (time_stamp) where outcome is null;

create function an_outcome_is_for_ever() returns trigger language plpgsql as $$
begin
    raise exception 'payment % is already closed', old.id;
end $$;
create trigger payment_closed_once before update on payment
    for each row when (old.outcome is not null) execute function an_outcome_is_for_ever();
