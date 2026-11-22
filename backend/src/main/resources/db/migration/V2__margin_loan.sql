-- Margin loan as reported by the broker, entered by the user. One row per "as of" date, so the
-- history is kept (the quarterly AI review looks at the trend); the newest row is the current loan.
-- Not derived from transactions: the app does not track cash.

CREATE TABLE margin_loan (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id   bigint         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    as_of          date           NOT NULL,
    amount         numeric(19, 4) NOT NULL CONSTRAINT ck_margin_loan_amount CHECK (amount >= 0),
    currency       char(3)        NOT NULL,
    -- Annual interest rate in percent, e.g. 5.8300 = 5.83 %.
    annual_rate    numeric(7, 4)  NOT NULL CONSTRAINT ck_margin_loan_rate CHECK (annual_rate >= 0 AND annual_rate <= 100),
    note           varchar(500),
    created_at     timestamptz    NOT NULL DEFAULT now(),
    updated_at     timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT uq_margin_loan_portfolio_date UNIQUE (portfolio_id, as_of)
);
