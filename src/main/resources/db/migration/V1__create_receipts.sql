create table receipts (
    id           uuid        primary key,
    object_key   text        not null unique,
    file_name    text        not null,
    content_type text        not null,
    size_bytes   bigint      not null check (size_bytes > 0),
    uploaded_at  timestamptz not null
);
create index receipts_uploaded_at_id_idx on receipts (uploaded_at desc, id desc);
