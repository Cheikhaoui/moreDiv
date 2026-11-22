import { Link, useParams } from 'react-router'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { AddHoldingDialog } from './AddHoldingDialog'
import { usePortfolio } from './api'
import { CashDialog } from './CashDialog'
import { CashHistory } from './CashHistory'
import { CashSummary } from './CashSummary'
import { HoldingsList } from './HoldingsList'

export function PortfolioDetailPage() {
  const id = Number(useParams().id)
  const { data: portfolio, isPending, isError, error } = usePortfolio(id)

  if (isPending) return <p className="text-muted-foreground">Loading…</p>
  if (isError) return <p className="text-destructive">Could not load portfolio: {error.message}</p>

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

      <Section title="Holdings" action={<AddHoldingDialog portfolioId={id} defaultCurrency={portfolio.baseCurrency} />}>
        <HoldingsList portfolioId={id} />
      </Section>

      <Section title="Cash" action={<CashDialog portfolioId={id} baseCurrency={portfolio.baseCurrency} />}>
        <div className="flex flex-col gap-4">
          <CashSummary portfolioId={id} />
          <CashHistory portfolioId={id} />
        </div>
      </Section>
    </div>
  )
}
