-- The assistant on the portfolios page talks about all of a user's portfolios at once. Its messages
-- belong to the user and have no portfolio (portfolio_id IS NULL).

ALTER TABLE advisor_message ADD COLUMN user_id bigint REFERENCES app_user (id) ON DELETE CASCADE;
UPDATE advisor_message m SET user_id = p.user_id FROM portfolio p WHERE p.id = m.portfolio_id;
ALTER TABLE advisor_message ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE advisor_message ALTER COLUMN portfolio_id DROP NOT NULL;

CREATE INDEX ix_advisor_message_user_overall ON advisor_message (user_id, id) WHERE portfolio_id IS NULL;
