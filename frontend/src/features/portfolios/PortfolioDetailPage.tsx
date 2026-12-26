import { Link, useParams } from 'react-router'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import { PortfolioAssistant } from '@/features/advisor/Assistants'
import { GoalsSection } from '@/features/advisor/GoalsSection'
import { AddHoldingDialog } from './AddHoldingDialog'
import { usePortfolio } from './api'
import { HoldingsList } from './HoldingsList'
import { ImportDialog } from './ImportDialog'
import { MarginDialog } from './MarginDialog'
import { MarginSummary } from './MarginSummary'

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

      {/* On wide screens the margin loan sits next to the holdings instead of below them. */}
      <div className={cn('grid items-start gap-6', portfolio.marginEnabled && 'xl:grid-cols-[minmax(0,1fr)_420px]')}>
        <Section
          title="Holdings"
          action={
            <div className="flex gap-2">
              <ImportDialog portfolioId={id} />
              <AddHoldingDialog portfolioId={id} defaultCurrency={portfolio.baseCurrency} />
            </div>
          }
        >
          <HoldingsList portfolioId={id} />
        </Section>

        {/* Rendered only for margin portfolios: `cond && <X />` renders nothing when cond is false. */}
        {portfolio.marginEnabled && (
          <Section title="Margin loan" action={<MarginDialog portfolioId={id} baseCurrency={portfolio.baseCurrency} />}>
            <MarginSummary portfolioId={id} />
          </Section>
        )}
      </div>

      <GoalsSection portfolioId={id} baseCurrency={portfolio.baseCurrency} />
      {/* Floats in the bottom-right corner; `key` gives each portfolio its own chat window state. */}
      <PortfolioAssistant key={id} portfolioId={id} />
    </div>
  )
}
