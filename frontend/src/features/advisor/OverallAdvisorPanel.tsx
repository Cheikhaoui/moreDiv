import { Link } from 'react-router'
import { Section } from '@/components/common/Section'
import { overallChat, useOverallAdvisor } from './advisorApi'
import { Chat, ClearChatButton } from './Chat'

const SUGGESTIONS = [
  'Compare my portfolios against their goals',
  'How are all my portfolios doing together?',
  'Where should I invest my next contribution, and in which portfolio?',
  'Do my portfolios overlap or depend too much on one stock or currency?',
]

/** The assistant on the portfolios page: one chat about all portfolios, using each portfolio's goals. */
export function OverallAdvisorPanel() {
  const { data, isPending, isError, error } = useOverallAdvisor()

  if (isPending) return null // the portfolios list above already shows a loading state
  if (isError) return <p className="text-sm text-destructive">Could not load the assistant: {error.message}</p>
  if (data.portfolios.length === 0) return null

  const withoutGoals = data.portfolios.filter((p) => !p.goals)
  return (
    <Section
      title="Investment assistant: all portfolios"
      action={data.messages.length > 0 && (
        <ClearChatButton scope={overallChat}
          description="All questions and answers of this chat are deleted. Each portfolio's own chat and goals are kept." />
      )}
    >
      <div className="flex flex-col gap-4">
        <p className="text-sm text-muted-foreground">
          Ask about all your portfolios together: combined value, loan and dividends, overlap between them, and
          where to put new money. It uses the goals of each portfolio.
        </p>
        {withoutGoals.length > 0 && (
          <p className="text-sm text-amber-700 dark:text-amber-400">
            No goals yet for{' '}
            {withoutGoals.map((p, i) => (
              <span key={p.portfolioId}>
                {i > 0 && ', '}
                <Link to={`/portfolios/${p.portfolioId}`} className="underline underline-offset-4">{p.name}</Link>
              </span>
            ))}
            . Set them on the portfolio's page for better advice.
          </p>
        )}
        {!data.available && (
          <p className="text-sm text-amber-700 dark:text-amber-400">
            The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.
          </p>
        )}
        <Chat scope={overallChat} messages={data.messages} disabled={!data.available} suggestions={SUGGESTIONS}
          waitingText="Looking at all your portfolios and market data… this can take up to a minute." />
      </div>
    </Section>
  )
}
