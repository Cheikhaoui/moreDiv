-- Goals can apply to all of a user's portfolios (portfolio_id IS NULL) or to one portfolio. What describes the
-- investor rather than a goal (risk tolerance, maximum loan-to-value, monthly contribution, preferences) moves
-- into one investor profile per user.

-- 1. The investor profile, filled from each user's most recently updated goal.
CREATE TABLE investor_profile (
    id                    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id               bigint         NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    risk_tolerance        varchar(10)    NOT NULL
        CONSTRAINT ck_profile_risk CHECK (risk_tolerance IN ('LOW', 'MEDIUM', 'HIGH')),
    -- Highest loan-to-value the user accepts on any portfolio, in percent (e.g. 25.00).
    max_loan_to_value     numeric(5, 2)  CONSTRAINT ck_profile_ltv CHECK (max_loan_to_value >= 0 AND max_loan_to_value <= 100),
    -- New money invested each month, in `currency`, across all portfolios.
    monthly_contribution  numeric(19, 4) CONSTRAINT ck_profile_contribution CHECK (monthly_contribution >= 0),
    currency              varchar(3)     NOT NULL,
    -- Free text: sectors or countries to prefer or avoid, ethical exclusions, account type, ...
    preferences           varchar(2000),
    created_at            timestamptz    NOT NULL DEFAULT now(),
    updated_at            timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT uq_investor_profile_user UNIQUE (user_id)
);

INSERT INTO investor_profile (user_id, risk_tolerance, max_loan_to_value, monthly_contribution, currency, preferences)
SELECT DISTINCT ON (p.user_id) p.user_id, g.risk_tolerance, g.max_loan_to_value, g.monthly_contribution,
       p.base_currency, g.preferences
FROM investment_goal g JOIN portfolio p ON p.id = g.portfolio_id
ORDER BY p.user_id, g.updated_at DESC;

-- 2. Goals belong to the user; a portfolio only when the goal is for that portfolio alone.
ALTER TABLE investment_goal ADD COLUMN user_id bigint REFERENCES app_user (id) ON DELETE CASCADE;
-- The currency of target_monthly_income (a shared goal has no portfolio to take it from).
ALTER TABLE investment_goal ADD COLUMN currency varchar(3);
UPDATE investment_goal g SET user_id = p.user_id, currency = p.base_currency FROM portfolio p WHERE p.id = g.portfolio_id;
ALTER TABLE investment_goal ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE investment_goal ALTER COLUMN currency SET NOT NULL;
ALTER TABLE investment_goal ALTER COLUMN portfolio_id DROP NOT NULL;

ALTER TABLE investment_goal
    DROP COLUMN monthly_contribution,
    DROP COLUMN risk_tolerance,
    DROP COLUMN max_loan_to_value,
    DROP COLUMN preferences;

CREATE INDEX ix_investment_goal_user ON investment_goal (user_id, id);
