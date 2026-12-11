-- FIN-18: accounts. Emails are stored trimmed and lower-cased; the index also guards against mixed case.
create table users (
    id            uuid         primary key,
    email         varchar(254) not null,
    display_name  varchar(80)  not null,
    -- Null for accounts that only sign in with Google (FIN-21).
    password_hash text,
    created_at    timestamptz  not null,
    updated_at    timestamptz  not null
);
create unique index users_email_idx on users (lower(email));
