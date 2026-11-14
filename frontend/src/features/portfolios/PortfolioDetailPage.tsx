import { Link, useParams } from 'react-router'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { AddHoldingDialog } from './AddHoldingDialog'
import { AddTransactionDialog } from './AddTransactionDialog'
import { usePortfolio } from './api'
import { CashSummary } from './CashSummary'
import { HoldingsTable } from './HoldingsTable'
import { TransactionsTable } from './TransactionsTable'

export function PortfolioDetailPage() {
  const id = Number(useParams().id)
  const { data: portfolio, isPending, isError, error } = usePortfolio(id)

  if (isPending) return <p className="text-muted-foreground">Loading…</p>
  if (isError) return <p className="text-destructive">Could not load portfolio: {error.message}</p>

  // Each section below runs its own query. They load in parallel and show their own
  // loading/error states, so a slow transactions list doesn't hold up the holdings.
  return (
    <div className="flex flex-col gap-6">
      <div className="flex items-start justify-between gap-4">
        <div>
          <Link to="/portfolios" className="text-sm text-muted-foreground hover:text-foreground">
            ← Portfolios
          </Link>
          <h1 className="text-2xl font-semibold tracking-tight">{portfolio.name}</h1>
          <div className="mt-1 flex items-center gap-2 text-sm text-muted-foreground">
            {portfolio.broker && <span>{portfolio.broker}</span>}
            <span>Base {portfolio.baseCurrency}</span>
            {portfolio.marginEnabled && <Badge variant="outline">Margin</Badge>}
          </div>
        </div>
        <Button variant="outline" asChild>
          <Link to={`/portfolios/${id}/edit`}>Edit</Link>
        </Button>
      </div>

      <Section title="Cash">
        <CashSummary portfolioId={id} />
      </Section>
      <Section title="Holdings" action={<AddHoldingDialog portfolioId={id} defaultCurrency={portfolio.baseCurrency} />}>
        <HoldingsTable portfolioId={id} />
      </Section>
      <Section title="Transactions" action={<AddTransactionDialog portfolioId={id} baseCurrency={portfolio.baseCurrency} />}>
        <TransactionsTable portfolioId={id} />
      </Section>
    </div>
  )
}
