import { formatMoney, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useCash } from './ledgerApi'

export function CashSummary({ portfolioId }: { portfolioId: number }) {
  const { data: balances, isPending, isError, error } = useCash(portfolioId)

  if (isPending) return <p className="text-muted-foreground">Loading cash…</p>
  if (isError) return <p className="text-destructive">Could not load cash: {error.message}</p>
  if (balances.length === 0) return <p className="text-muted-foreground">No cash movements yet.</p>

  return (
    <div className="flex flex-wrap gap-6">
      {balances.map((b) => (
        <div key={b.currency}>
          <div className={cn('text-2xl font-semibold tabular-nums', signOf(b.balance) < 0 && 'text-destructive')}>
            {formatMoney(b.balance, b.currency)}
          </div>
          <div className="text-sm text-muted-foreground">
            {b.currency} {signOf(b.balance) < 0 ? 'margin loan' : 'cash'}
          </div>
        </div>
      ))}
    </div>
  )
}
