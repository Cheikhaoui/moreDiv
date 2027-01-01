-- Which Claude model wrote an assistant message (e.g. 'Claude Opus 5.6'), shown under the answer.
-- NULL for questions and for answers written before the user could choose a model.
ALTER TABLE advisor_message ADD COLUMN model varchar(40);
