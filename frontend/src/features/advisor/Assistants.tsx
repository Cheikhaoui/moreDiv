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

/** The chat window on a portfolio's page. Every question gets the profile and the goals that apply. */
export function PortfolioAssistant({ portfolioId }: { portfolioId: number }) {
  const { data } = useAdvisor(portfolioId)
  if (!data) return null // the Goals section on the page shows loading and errors

  const goals = data.goals.length
  const shared = data.goals.filter((g) => g.portfolioId === null).length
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
        : `Uses your profile${data.profile ? '' : ' (not set)'} and ${plural(goals, 'goal')}`
          + `${shared > 0 ? ` (${shared} for all portfolios)` : ''}, plus live holdings, dividends and loan.`}
      blocked={goals === 0 ? 'Add a goal on this page first, so the assistant knows what you want.' : null}
    />
  )
}

/** The chat window on the portfolios page: about all portfolios together, with the profile and every goal. */
export function OverallAssistant() {
  const { data } = useOverallAdvisor()
  if (!data || data.portfolios.length === 0) return null

  const shared = data.goals.filter((g) => g.portfolioId === null).length
  return (
    <ChatWidget
      scope={overallChat}
      name="Assistant: all portfolios"
      sessions={data.sessions}
      available={data.available}
      suggestions={OVERALL_SUGGESTIONS}
      waitingText="Looking at all your portfolios and market data… up to a minute."
      context={`${plural(data.portfolios.length, 'portfolio')} · ${plural(data.goals.length, 'goal')}`
        + ` (${shared} for all portfolios) · profile ${data.profile ? 'set' : 'not set'}`}
    />
  )
}
