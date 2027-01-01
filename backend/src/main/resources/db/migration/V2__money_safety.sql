-- NOT VALID applies each rule to new writes without failing the deployment on old rows.
-- Run VALIDATE CONSTRAINT once existing data has been checked.
ALTER TABLE accounts
    ADD CONSTRAINT accounts_user_fk FOREIGN KEY (user_id) REFERENCES users (id) NOT VALID,
    ADD CONSTRAINT accounts_balance_not_negative CHECK (balance >= 0) NOT VALID;

ALTER TABLE transactions
    ADD COLUMN transfer_id uuid,
    ADD CONSTRAINT transactions_account_fk FOREIGN KEY (account_id) REFERENCES accounts (id) NOT VALID,
    ADD CONSTRAINT transactions_amount_positive CHECK (amount > 0) NOT VALID;

COMMENT ON COLUMN transactions.transfer_id IS 'Shared by the two rows of one transfer';

ALTER TABLE chat_messages
    ADD CONSTRAINT chat_messages_user_fk FOREIGN KEY (user_id) REFERENCES users (id) NOT VALID;

CREATE TABLE idempotency_records (
    user_id         uuid         NOT NULL REFERENCES users (id),
    idempotency_key varchar(100) NOT NULL,
    request_hash    char(64)     NOT NULL,
    transaction_id  uuid REFERENCES transactions (id),
    created_at      timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, idempotency_key)
);

CREATE INDEX accounts_user_idx ON accounts (user_id);
CREATE INDEX transactions_account_created_idx ON transactions (account_id, created_at DESC);
CREATE INDEX transactions_transfer_idx ON transactions (transfer_id) WHERE transfer_id IS NOT NULL;
CREATE INDEX chat_messages_conversation_idx ON chat_messages (user_id, conversation_id, created_at DESC);
