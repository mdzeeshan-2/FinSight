-- The schema Hibernate previously generated through ddl-auto=update.
-- Databases that already have these tables are baselined at version 1, so this file is skipped there.
CREATE TABLE users (
    id         uuid PRIMARY KEY,
    name       varchar(255) NOT NULL,
    email      varchar(255) NOT NULL UNIQUE,
    password   varchar(255) NOT NULL,
    created_at timestamp(6) NOT NULL
);

CREATE TABLE accounts (
    id             uuid PRIMARY KEY,
    user_id        uuid           NOT NULL,
    account_number varchar(20)    NOT NULL UNIQUE,
    type           varchar(20)    NOT NULL CHECK (type IN ('SAVINGS', 'CURRENT')),
    balance        numeric(19, 2) NOT NULL,
    created_at     timestamp(6)   NOT NULL
);

CREATE TABLE transactions (
    id            uuid PRIMARY KEY,
    account_id    uuid           NOT NULL,
    type          varchar(20)    NOT NULL
        CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN', 'TRANSFER_OUT')),
    amount        numeric(19, 2) NOT NULL,
    description   varchar(500),
    balance_after numeric(19, 2) NOT NULL,
    created_at    timestamp(6)   NOT NULL
);

CREATE TABLE chat_messages (
    id              uuid PRIMARY KEY,
    user_id         uuid         NOT NULL,
    conversation_id uuid         NOT NULL,
    role            varchar(20)  NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content         text         NOT NULL,
    created_at      timestamp(6) NOT NULL
);
