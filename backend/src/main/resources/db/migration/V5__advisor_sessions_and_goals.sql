-- Several goals per portfolio, and assistant chats split into sessions ("New chat").

-- 1. A portfolio can have any number of goals; all of them are sent to the assistant.
ALTER TABLE investment_goal DROP CONSTRAINT uq_investment_goal_portfolio;
CREATE INDEX ix_investment_goal_portfolio ON investment_goal (portfolio_id, id);

-- 2. A chat session: of one portfolio, or of the overall assistant (portfolio_id IS NULL).
CREATE TABLE advisor_session (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       bigint       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    portfolio_id  bigint       REFERENCES portfolio (id) ON DELETE CASCADE,
    -- The first question, shortened. Shown in the list of chats.
    title         varchar(200) NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    -- Time of the last question, to list the most recent chats first.
    updated_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_advisor_session_portfolio ON advisor_session (portfolio_id, updated_at DESC);
CREATE INDEX ix_advisor_session_user_overall ON advisor_session (user_id, updated_at DESC) WHERE portfolio_id IS NULL;

-- 3. Keep the existing chats: each one becomes a session titled after its first question.
INSERT INTO advisor_session (user_id, portfolio_id, title, created_at, updated_at)
SELECT m.user_id, m.portfolio_id,
       coalesce((SELECT left(regexp_replace(f.content, '\s+', ' ', 'g'), 80)
                 FROM advisor_message f
                 WHERE f.user_id = m.user_id AND f.portfolio_id IS NOT DISTINCT FROM m.portfolio_id AND f.role = 'USER'
                 ORDER BY f.id LIMIT 1), 'Earlier chat'),
       min(m.created_at), max(m.created_at)
FROM advisor_message m
GROUP BY m.user_id, m.portfolio_id;

ALTER TABLE advisor_message ADD COLUMN session_id bigint REFERENCES advisor_session (id) ON DELETE CASCADE;
UPDATE advisor_message m SET session_id = s.id
FROM advisor_session s
WHERE s.user_id = m.user_id AND s.portfolio_id IS NOT DISTINCT FROM m.portfolio_id;
ALTER TABLE advisor_message ALTER COLUMN session_id SET NOT NULL;

-- The session now says whose chat it is and about which portfolio.
DROP INDEX ix_advisor_message_portfolio;
DROP INDEX ix_advisor_message_user_overall;
ALTER TABLE advisor_message DROP COLUMN portfolio_id, DROP COLUMN user_id;
CREATE INDEX ix_advisor_message_session ON advisor_message (session_id, id);
