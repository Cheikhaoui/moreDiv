-- Investment assistant: the user's goals for a portfolio and the chat with the AI assistant.

-- One set of goals per portfolio. Amounts are in the portfolio's base currency.
CREATE TABLE investment_goal (
    id                      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id            bigint         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    objective               varchar(1000)  NOT NULL,
    target_monthly_income   numeric(19, 4) CONSTRAINT ck_goal_income CHECK (target_monthly_income >= 0),
    target_date             date,
    monthly_contribution    numeric(19, 4) CONSTRAINT ck_goal_contribution CHECK (monthly_contribution >= 0),
    risk_tolerance          varchar(10)    NOT NULL
        CONSTRAINT ck_goal_risk CHECK (risk_tolerance IN ('LOW', 'MEDIUM', 'HIGH')),
    -- Highest loan-to-value the user accepts, in percent (e.g. 25.00).
    max_loan_to_value       numeric(5, 2)  CONSTRAINT ck_goal_ltv CHECK (max_loan_to_value >= 0 AND max_loan_to_value <= 100),
    -- Free text: sectors or countries to prefer or avoid, ethical exclusions, account type, ...
    preferences             varchar(2000),
    created_at              timestamptz    NOT NULL DEFAULT now(),
    updated_at              timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT uq_investment_goal_portfolio UNIQUE (portfolio_id)
);

-- The visible chat: the user's questions and the assistant's final answers (tool calls are not stored;
-- the assistant fetches fresh data on every question).
CREATE TABLE advisor_message (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id  bigint       NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    role          varchar(10)  NOT NULL CONSTRAINT ck_advisor_message_role CHECK (role IN ('USER', 'ASSISTANT')),
    content       text         NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_advisor_message_portfolio ON advisor_message (portfolio_id, id);
