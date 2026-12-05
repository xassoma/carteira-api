create table app_user (
    id            uuid primary key,
    name          varchar(120) not null,
    email         varchar(200) not null unique,
    password_hash varchar(100) not null,
    created_at    timestamp with time zone not null
);

create table account (
    id            uuid primary key,
    owner_id      uuid not null unique references app_user (id),
    balance_cents bigint not null check (balance_cents >= 0),
    version       bigint not null,
    created_at    timestamp with time zone not null
);

create table transfer (
    id              uuid primary key,
    from_account_id uuid not null references account (id),
    to_account_id   uuid not null references account (id),
    amount_cents    bigint not null check (amount_cents > 0),
    description     varchar(140),
    idempotency_key varchar(80) not null,
    created_at      timestamp with time zone not null,
    constraint uk_transfer_idempotency unique (from_account_id, idempotency_key)
);

-- Double-entry ledger: every movement is an immutable line; the balance is their sum.
create table ledger_entry (
    id                  uuid primary key,
    account_id          uuid not null references account (id),
    transfer_id         uuid references transfer (id),
    kind                varchar(20) not null,
    amount_cents        bigint not null,
    balance_after_cents bigint not null,
    description         varchar(140),
    created_at          timestamp with time zone not null
);

create index idx_ledger_account_created on ledger_entry (account_id, created_at desc);
