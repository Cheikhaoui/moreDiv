-- Diversification limits of the investor profile, enforced in Java on every buy plan. Each is a percentage
-- of all portfolios together; NULL means no limit.
ALTER TABLE investor_profile
    -- One company's stock.
    ADD COLUMN max_stock_weight            numeric(5, 2) CONSTRAINT ck_profile_max_stock CHECK (max_stock_weight BETWEEN 0 AND 100),
    -- One ETF or other fund.
    ADD COLUMN max_fund_weight             numeric(5, 2) CONSTRAINT ck_profile_max_fund CHECK (max_fund_weight BETWEEN 0 AND 100),
    -- One high-yield stock (REIT, BDC, mREIT, or a yield at or above high_yield_from).
    ADD COLUMN max_high_yield_stock_weight numeric(5, 2) CONSTRAINT ck_profile_max_hy_stock CHECK (max_high_yield_stock_weight BETWEEN 0 AND 100),
    -- All high-yield holdings together, funds included.
    ADD COLUMN max_high_yield_weight       numeric(5, 2) CONSTRAINT ck_profile_max_hy CHECK (max_high_yield_weight BETWEEN 0 AND 100),
    -- Never buy a single stock yielding more than this.
    ADD COLUMN max_stock_yield             numeric(5, 2) CONSTRAINT ck_profile_max_stock_yield CHECK (max_stock_yield BETWEEN 0 AND 100),
    -- The yield from which a holding counts as high-yield.
    ADD COLUMN high_yield_from             numeric(5, 2) CONSTRAINT ck_profile_high_yield_from CHECK (high_yield_from BETWEEN 0 AND 100),
    -- Any one currency other than the main one (the base currency most portfolios use).
    ADD COLUMN max_currency_weight         numeric(5, 2) CONSTRAINT ck_profile_max_currency CHECK (max_currency_weight BETWEEN 0 AND 100);
