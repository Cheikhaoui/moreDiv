import { Link } from 'react-router'
import { cn } from '@/lib/utils'
import { OverallAssistant } from '@/features/advisor/Assistants'
import { AllGoalsSection } from '@/features/advisor/GoalsSection'
import { BuyPlanSection } from '@/features/advisor/BuyPlanSection'
import { SavedPlanSection } from '@/features/advisor/SavedPlanSection'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { formatMoney, signOf } from '@/lib/format'
import { useDeletePortfolio, usePortfolioValue, usePortfolios } from './api'

export function PortfoliosPage() {
  // No subscribe/unsubscribe, no async pipe: the hook re-renders this component when the data arrives.
  const { data: portfolios, isPending, isError, error } = usePortfolios()
  const deletePortfolio = useDeletePortfolio()

  return (
    <div className="flex flex-col gap-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold tracking-tight">Portfolios</h1>
        {/* asChild: the Button styles its child <Link> instead of rendering its own <button>. */}
        <Button asChild>
          <Link to="/portfolios/new">New portfolio</Link>
        </Button>
      </div>

      {/* Early states first. In JSX, `cond && <X />` is Angular's @if. */}
      {isPending && <p className="text-muted-foreground">Loading…</p>}
      {isError && <p className="text-destructive">Could not load portfolios: {error.message}</p>}
      {portfolios?.length === 0 && <p className="text-muted-foreground">No portfolios yet.</p>}

      {portfolios && portfolios.length > 0 && (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Name</TableHead>
              <TableHead>Broker</TableHead>
              <TableHead>Currency</TableHead>
              <TableHead>Margin</TableHead>
              <TableHead className="text-right">Net value</TableHead>
              <TableHead className="text-right">Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {/* .map() is Angular's @for; `key` is its `track`, so React can tell rows apart between renders. */}
            {portfolios.map((p) => (
              <TableRow key={p.id}>
                <TableCell className="font-medium">
                  <Link to={`/portfolios/${p.id}`} className="text-primary underline underline-offset-4 hover:no-underline">
                    {p.name}
                  </Link>
                </TableCell>
                <TableCell>{p.broker ?? '—'}</TableCell>
                <TableCell>{p.baseCurrency}</TableCell>
                <TableCell>
                  {p.marginEnabled ? <Badge>Enabled</Badge> : <Badge variant="outline">Off</Badge>}
                </TableCell>
                <TableCell className="text-right">
                  <NetValueCell portfolioId={p.id} />
                </TableCell>
                <TableCell className="text-right">
                  <Button variant="outline" size="sm" asChild>
                    <Link to={`/portfolios/${p.id}`}>Open</Link>
                  </Button>
                  <Button variant="ghost" size="sm" asChild>
                    <Link to={`/portfolios/${p.id}/edit`}>Edit</Link>
                  </Button>
                  <ConfirmDeleteButton
                    title={`Delete “${p.name}”?`}
                    description="This also deletes all of its holdings, transactions and dividend records. It cannot be undone."
                    onConfirm={() => deletePortfolio.mutateAsync(p.id)}
                  />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <SavedPlanSection />
      <BuyPlanSection />
      <AllGoalsSection />
      <OverallAssistant />
    </div>
  )
}

/**
 * Each row fetches its own value. A hook can't be called inside .map(), so the row's cell is its own
 * component: like a child Angular component with its own service call, rendered once per portfolio.
 */
function NetValueCell({ portfolioId }: { portfolioId: number }) {
  const { data: v, isPending, isError } = usePortfolioValue(portfolioId)

  if (isPending) return <span className="text-muted-foreground">…</span>
  if (isError || v.netValue === null) return <span className="text-muted-foreground">unavailable</span>

  const hasLoan = v.loan !== null && signOf(v.loan) !== 0
  return (
    <div>
      <div className={cn('font-medium tabular-nums', signOf(v.netValue) < 0 && 'text-destructive')}>
        {formatMoney(v.netValue, v.baseCurrency)}
      </div>
      {hasLoan && (
        <div className="text-xs text-muted-foreground tabular-nums">
          {formatMoney(v.holdingsValue, v.baseCurrency)} − loan {formatMoney(v.loan!, v.baseCurrency)}
        </div>
      )}
      {v.holdingsNotValued > 0 && (
        <div className="text-xs text-amber-700 dark:text-amber-400">
          {v.holdingsNotValued} holding{v.holdingsNotValued > 1 ? 's' : ''} without price left out
        </div>
      )}
    </div>
  )
}
