-- FIN-16: transactions entered by hand, optionally linked to a receipt.
-- V5, not V3: V3/V4 belong to FIN-18 (users, sessions), which merges first.

-- Categories are data, not code: new ones, renames, colors and icons need no deploy.
-- icon is a key into the frontend's own icon set, never markup or a URL.
-- A category in use is archived, not deleted (transactions keep pointing at it).
create table categories (
    id          uuid         primary key default gen_random_uuid(),
    slug        varchar(40)  not null unique check (slug ~ '^[a-z0-9_]+$'),
    name        varchar(50)  not null,
    color       char(7)      not null check (color ~ '^#[0-9A-F]{6}$'),
    icon        varchar(40)  not null,
    position    smallint     not null,
    is_system   boolean      not null default false,
    archived_at timestamptz,
    created_at  timestamptz  not null default now(),
    updated_at  timestamptz  not null default now()
);
create unique index categories_name_active_idx on categories (lower(name)) where archived_at is null;

insert into categories (slug, name, color, icon, position, is_system) values
    ('food_drink',    'Food & drink',  '#F97316', 'coffee',        1, true),
    ('groceries',     'Groceries',     '#16A34A', 'shopping-cart', 2, true),
    ('transport',     'Transport',     '#2563EB', 'car',           3, true),
    ('shopping',      'Shopping',      '#DB2777', 'shopping-bag',  4, true),
    ('bills',         'Bills',         '#7C3AED', 'receipt',       5, true),
    ('health',        'Health',        '#DC2626', 'heart-pulse',   6, true),
    ('entertainment', 'Entertainment', '#CA8A04', 'film',          7, true),
    ('other',         'Other',         '#6B7280', 'tag',           8, true);

create table transactions (
    id           uuid          primary key,
    occurred_on  date          not null,
    merchant     varchar(100)  not null,
    total_amount numeric(12,2) not null check (total_amount > 0),
    currency     char(3)       not null check (currency ~ '^[A-Z]{3}$'),
    category_id  uuid          not null references categories (id) on delete restrict,
    note         varchar(500),
    -- unique: one transaction per receipt. Deleting the receipt keeps the transaction.
    receipt_id   uuid          unique references receipts (id) on delete set null,
    source       varchar(16)   not null default 'manual' check (source in ('manual', 'receipt_ai')),
    created_at   timestamptz   not null,
    updated_at   timestamptz   not null
);
create index transactions_category_idx on transactions (category_id);
-- Newest first by transaction date; created_at and id break ties so paging is stable.
create index transactions_list_idx on transactions (occurred_on desc, created_at desc, id desc);

create table transaction_items (
    id             uuid          primary key,
    transaction_id uuid          not null references transactions (id) on delete cascade,
    position       smallint      not null,
    name           varchar(100)  not null,
    quantity       numeric(10,3) not null check (quantity > 0),
    unit_price     numeric(12,2) not null check (unit_price > 0),
    unique (transaction_id, position)
);
