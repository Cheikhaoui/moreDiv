-- How the user carries out a saved plan, stock by stock. A stock is BOUGHT (a BUY transaction in the
-- portfolio, with the shares, price and date the user really got) or SKIPPED; a stock with no row is still
-- to do. Deleting the BUY on the portfolio page deletes its row, so the stock is to do again.
CREATE TABLE saved_buy_plan_step (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    saved_buy_plan_id  bigint         NOT NULL REFERENCES saved_buy_plan (id) ON DELETE CASCADE,
    symbol             varchar(20)    NOT NULL,
    status             varchar(10)    NOT NULL
        CONSTRAINT ck_plan_step_status CHECK (status IN ('BOUGHT', 'SKIPPED')),
    trade_date         date,
    shares             numeric(20, 8),
    -- One share as recorded, in `currency` (the holding's currency).
    price              numeric(20, 8),
    currency           char(3),
    transaction_id     bigint         REFERENCES transaction (id) ON DELETE CASCADE,
    -- The buy added the stock to the portfolio: undoing it removes the holding again.
    holding_created    boolean        NOT NULL DEFAULT false,
    created_at         timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT uq_plan_step_symbol UNIQUE (saved_buy_plan_id, symbol),
    CONSTRAINT ck_plan_step_bought CHECK (
        status <> 'BOUGHT'
        OR (transaction_id IS NOT NULL AND trade_date IS NOT NULL AND shares IS NOT NULL AND shares > 0
            AND price IS NOT NULL AND price >= 0 AND currency IS NOT NULL)
    )
);
CREATE INDEX ix_plan_step_transaction ON saved_buy_plan_step (transaction_id);
