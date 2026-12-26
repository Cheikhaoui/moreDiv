import { Link } from 'react-router'
import { useAdvisor, overallChat, portfolioChat, useOverallAdvisor } from './advisorApi'
import { ChatWidget } from './ChatWidget'

const PORTFOLIO_SUGGESTIONS = [
  'How is my portfolio doing against my goals?',
  'What should I buy with my monthly contribution?',
  'Is my margin loan safe?',
  'Is my portfolio well diversified?',
]

const OVERALL_SUGGESTIONS = [
  'Compare my portfolios against their goals',
  'How are all my portfolios doing together?',
  'Where should I invest my next contribution, and in which portfolio?',
  'Do my portfolios overlap or depend too much on one stock or currency?',
]

const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'}`

/** The chat window on a portfolio's page. Every question gets all of the portfolio's goals. */
export function PortfolioAssistant({ portfolioId }: { portfolioId: number }) {
  const { data } = useAdvisor(portfolioId)
  if (!data) return null // the Goals section on the page shows loading and errors

  const goals = data.goals.length
  return (
    <ChatWidget
      scope={portfolioChat(portfolioId)}
      name="Portfolio assistant"
      sessions={data.sessions}
      available={data.available}
      suggestions={PORTFOLIO_SUGGESTIONS}
      waitingText="Looking at your portfolio and market data… up to a minute."
      context={goals === 0
        ? 'No goals yet: add one in the Goals section of this page.'
        : `Uses your ${plural(goals, 'goal')}, live holdings, dividends and margin loan.`}
      blocked={goals === 0 ? 'Add a goal on this page first, so the assistant knows what you want.' : null}
    />
  )
}

/** The chat window on the portfolios page: about all portfolios together, with each one's goals. */
export function OverallAssistant() {
  const { data } = useOverallAdvisor()
  if (!data || data.portfolios.length === 0) return null

  const goals = data.portfolios.reduce((n, p) => n + p.goals.length, 0)
  const withoutGoals = data.portfolios.filter((p) => p.goals.length === 0)
  return (
    <ChatWidget
      scope={overallChat}
      name="Assistant: all portfolios"
      sessions={data.sessions}
      available={data.available}
      suggestions={OVERALL_SUGGESTIONS}
      waitingText="Looking at all your portfolios and market data… up to a minute."
      context={
        <>
          {plural(data.portfolios.length, 'portfolio')} with {plural(goals, 'goal')}.
          {withoutGoals.length > 0 && (
            <>
              {' '}No goals yet for{' '}
              {withoutGoals.map((p, i) => (
                <span key={p.portfolioId}>
                  {i > 0 && ', '}
                  <Link to={`/portfolios/${p.portfolioId}`} className="underline underline-offset-2">{p.name}</Link>
                </span>
              ))}
              .
            </>
          )}
        </>
      }
    />
  )
}
