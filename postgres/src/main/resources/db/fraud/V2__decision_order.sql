-- The key of the order each decision was about: a warning accepted is good for that one order only.
-- Decisions taken before this column existed have no key, and so can no longer be accepted.
alter table decision add column order_key text not null default '';
