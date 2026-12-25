-- How a message that did not get through ended: refused by its reader (its status), or given up after too many tries.
alter table outbox add column refused_status int, add column given_up_at timestamptz;

-- Messages that said something that cannot be true about a payment we know, or spoke of one we do not. For a person to look at.
create table incident (
    id       bigint generated always as identity primary key,
    payment  uuid not null,
    kind     text not null check (kind in ('CONTRADICTION', 'UNKNOWN_PAYMENT')),
    at       timestamptz not null
);
create function an_incident_is_for_ever() returns trigger language plpgsql as $$
begin
    raise exception 'incidents are never changed';
end $$;
create trigger incident_append_only before update or delete or truncate on incident
    for each statement execute function an_incident_is_for_ever();
