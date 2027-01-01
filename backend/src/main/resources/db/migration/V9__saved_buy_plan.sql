-- The buy plan the user kept for a month: one per user and month (saving again replaces it). The plan is a
-- snapshot as JSON (stocks, shares, prices and every figure as computed when it was saved) with the
-- back-and-forth with the AI that led to it; it is not recomputed later.
CREATE TABLE saved_buy_plan (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    -- The first day of the month the plan is for.
    month         date        NOT NULL CONSTRAINT ck_saved_buy_plan_month CHECK (extract(day FROM month) = 1),
    -- The portfolio it buys for; the snapshot keeps its name if the portfolio is deleted.
    portfolio_id  bigint      REFERENCES portfolio (id) ON DELETE SET NULL,
    plan          jsonb       NOT NULL,
    discussion    jsonb       NOT NULL DEFAULT '[]',
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_saved_buy_plan_month UNIQUE (user_id, month)
);
