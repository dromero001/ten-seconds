-- The payment each entry belongs to, as a key with an index: statements no longer compare the reference with the id as text.
alter table journal_entry add column payment uuid;
-- the only change the past ever gets: the same fact, the id each entry already carried as text, in a column of its own
alter table journal_entry disable trigger journal_entry_append_only;
update journal_entry set payment = reference::uuid where reference ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$';
alter table journal_entry enable trigger journal_entry_append_only;
create index on journal_entry (payment) where payment is not null;
