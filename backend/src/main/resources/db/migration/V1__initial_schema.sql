-- Initial schema.
-- Positions, cost basis and cash (incl. margin loan = negative cash) are DERIVED in Java from
-- `transaction` rows; nothing here stores running totals.
-- Money: numeric(19,4). Quantities / prices: numeric(20,8) (fractional shares). Never floating point.

CREATE TABLE app_user (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email          varchar(320) NOT NULL,
    password_hash  varchar(100) NOT NULL,
    display_name   varchar(100),
    base_currency  char(3)      NOT NULL DEFAULT 'EUR',
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_app_user_email ON app_user (lower(email));

CREATE TABLE portfolio (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         bigint       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    name            varchar(100) NOT NULL,
    broker          varchar(50),
    base_currency   char(3)      NOT NULL,
    margin_enabled  boolean      NOT NULL DEFAULT false,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_portfolio_user_name UNIQUE (user_id, name)
);

-- One instrument within one portfolio. Quantity is derived from transactions.
CREATE TABLE holding (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id  bigint       NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    symbol        varchar(20)  NOT NULL,
    exchange      varchar(20),
    isin          char(12),
    name          varchar(200),
    currency      char(3)      NOT NULL,
    asset_type    varchar(20)  NOT NULL DEFAULT 'STOCK'
        CONSTRAINT ck_holding_asset_type CHECK (asset_type IN ('STOCK', 'ETF', 'REIT', 'FUND')),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    -- NULLS NOT DISTINCT: two rows with the same symbol and no exchange count as duplicates.
    CONSTRAINT uq_holding_symbol UNIQUE NULLS NOT DISTINCT (portfolio_id, symbol, exchange)
);

-- Ledger of everything that moves shares or cash. `amount` is the signed cash impact
-- in `currency` (deposit/sell > 0, buy/withdrawal/fee/interest < 0).
CREATE TABLE transaction (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id  bigint         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    holding_id    bigint         REFERENCES holding (id) ON DELETE CASCADE,
    type          varchar(20)    NOT NULL
        CONSTRAINT ck_transaction_type
            CHECK (type IN ('BUY', 'SELL', 'DEPOSIT', 'WITHDRAWAL', 'FEE', 'MARGIN_INTEREST')),
    trade_date    date           NOT NULL,
    quantity      numeric(20, 8),
    price         numeric(20, 8),
    amount        numeric(19, 4) NOT NULL,
    fee           numeric(19, 4) NOT NULL DEFAULT 0 CONSTRAINT ck_transaction_fee CHECK (fee >= 0),
    currency      char(3)        NOT NULL,
    fx_rate       numeric(20, 10) NOT NULL DEFAULT 1 CONSTRAINT ck_transaction_fx CHECK (fx_rate > 0),
    note          varchar(500),
    created_at    timestamptz    NOT NULL DEFAULT now(),
    -- Explicit IS NOT NULL: a CHECK passes when it evaluates to NULL, and NULL > 0 is NULL.
    CONSTRAINT ck_transaction_trade_fields CHECK (
        type NOT IN ('BUY', 'SELL')
        OR (holding_id IS NOT NULL
            AND quantity IS NOT NULL AND quantity > 0
            AND price IS NOT NULL AND price >= 0)
    )
);
CREATE INDEX ix_transaction_portfolio_date ON transaction (portfolio_id, trade_date);
CREATE INDEX ix_transaction_holding ON transaction (holding_id);

-- Dividends actually received. Projections are computed in Java, not stored.
CREATE TABLE dividend_payment (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    holding_id        bigint          NOT NULL REFERENCES holding (id) ON DELETE CASCADE,
    ex_date           date,
    pay_date          date            NOT NULL,
    quantity          numeric(20, 8)  NOT NULL CONSTRAINT ck_dividend_quantity CHECK (quantity > 0),
    amount_per_share  numeric(20, 8)  NOT NULL CONSTRAINT ck_dividend_per_share CHECK (amount_per_share >= 0),
    gross_amount      numeric(19, 4)  NOT NULL CONSTRAINT ck_dividend_gross CHECK (gross_amount >= 0),
    withholding_tax   numeric(19, 4)  NOT NULL DEFAULT 0 CONSTRAINT ck_dividend_tax CHECK (withholding_tax >= 0),
    net_amount        numeric(19, 4)  GENERATED ALWAYS AS (gross_amount - withholding_tax) STORED,
    currency          char(3)         NOT NULL,
    fx_rate           numeric(20, 10) NOT NULL DEFAULT 1 CONSTRAINT ck_dividend_fx CHECK (fx_rate > 0),
    created_at        timestamptz     NOT NULL DEFAULT now(),
    CONSTRAINT uq_dividend_holding_pay_date UNIQUE (holding_id, pay_date)
);
CREATE INDEX ix_dividend_payment_pay_date ON dividend_payment (pay_date);
