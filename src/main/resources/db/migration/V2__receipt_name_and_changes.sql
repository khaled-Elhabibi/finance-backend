-- FIN-17: a receipt can be renamed and its photo replaced.
alter table receipts
    add column name              varchar(100),
    add column updated_at        timestamptz,
    add column image_replaced_at timestamptz;
