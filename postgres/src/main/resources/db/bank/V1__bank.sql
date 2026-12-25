create table account (
    iban       text primary key,
    opened_at  timestamptz not null default now()
);

create table holder (
    iban       text not null references account,
    position   int  not null,
    name       text not null,
    kind       text not null check (kind in ('PERSON', 'COMPANY')),
    primary key (iban, position)
);

create table journal_entry (
    id          bigint generated always as identity primary key,
    reference   text not null,
    reason      text not null,
    recorded_at timestamptz not null default now()
);
create index on journal_entry (reference);

create table posting (
    entry_id  bigint not null references journal_entry,
    line      int    not null,
    -- an IBAN, or the name of an internal account
    account   text   not null,
    cents     bigint not null,
    primary key (entry_id, line)
);
create index on posting (account) include (cents);

-- The last line of defence: whatever the program does, the books balance and the past does not change.
create function entry_must_balance() returns trigger language plpgsql as $$
begin
    if (select coalesce(sum(cents), 1) from posting where entry_id = new.id) <> 0 then
        raise exception 'journal entry % does not balance', new.id;
    end if;
    return null;
end $$;
create constraint trigger entry_balances after insert on journal_entry
    deferrable initially deferred for each row execute function entry_must_balance();

create function posting_only_in_its_transaction() returns trigger language plpgsql as $$
begin
    if (select xmin::text from journal_entry where id = new.entry_id) <> (pg_current_xact_id()::xid)::text then
        raise exception 'journal entry % is closed', new.entry_id;
    end if;
    return new;
end $$;
create trigger posting_on_time before insert on posting
    for each row execute function posting_only_in_its_transaction();

create function the_past_does_not_change() returns trigger language plpgsql as $$
begin
    raise exception 'the ledger is append-only';
end $$;
create trigger journal_entry_append_only before update or delete or truncate on journal_entry
    for each statement execute function the_past_does_not_change();
create trigger posting_append_only before update or delete or truncate on posting
    for each statement execute function the_past_does_not_change();

create table outgoing_payment (
    id               uuid primary key,
    idempotency_key  text not null unique,
    time_stamp       timestamptz not null,
    payer_bank       text not null,
    payee_bank       text not null,
    payer            text not null references account,
    payer_name       text not null,
    payee            text not null,
    payee_name       text not null,
    cents            bigint not null check (cents > 0),
    status           text not null check (status in ('SENT', 'COMPLETED', 'REJECTED', 'UNCONFIRMED', 'COMPLETED_LATE')),
    reason           text,
    inquiries        int not null,
    next_inquiry     timestamptz not null,
    check ((status = 'REJECTED') = (reason is not null))
);
create index on outgoing_payment (time_stamp) where status = 'SENT';
create index on outgoing_payment (next_inquiry) where status in ('SENT', 'UNCONFIRMED');
create index on outgoing_payment (payer, time_stamp desc);

create table incoming_payment (
    id               uuid primary key,
    time_stamp       timestamptz not null,
    payer_bank       text not null,
    payee_bank       text not null,
    payer            text not null,
    payer_name       text not null,
    -- not a reference: it may be an account we do not have
    payee            text not null,
    payee_name       text not null,
    cents            bigint not null check (cents > 0),
    status           text not null check (status in ('ACCEPTED', 'CREDITED', 'REJECTED', 'CANCELLED')),
    reason           text,
    inquiries        int not null,
    next_inquiry     timestamptz not null,
    check ((status = 'REJECTED') = (reason is not null))
);
create index on incoming_payment (next_inquiry) where status = 'ACCEPTED';
create index on incoming_payment (payee, time_stamp desc);
