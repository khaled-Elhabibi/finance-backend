-- Optional time of day for a transaction, as the user saw it (the receipt's wall clock): no time zone, no seconds.
-- Null means "time unknown", which is what every transaction saved before this has.
alter table transactions add column occurred_time time(0);

-- The list sorts by time within a day; a transaction without one sorts as midnight, the end of its day.
drop index transactions_list_idx;
create index transactions_list_idx
    on transactions (occurred_on desc, coalesce(occurred_time, cast('00:00' as time(0))) desc, created_at desc, id desc);
