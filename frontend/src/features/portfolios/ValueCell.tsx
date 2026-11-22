import { formatMoney, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { HoldingValuation } from './ledgerApi'

const PROBLEM_LABELS: Record<Exclude<HoldingValuation['status'], 'OK'>, string> = {
  UNAVAILABLE: 'price unavailable',
  UNKNOWN_SYMBOL: 'unknown symbol',
  CURRENCY_MISMATCH: 'check symbol',
}

/** Price column: current price and when it was set. */
export function PriceCell({ valuation, currency, loading }: { valuation?: HoldingValuation; currency: string; loading: boolean }) {
  if (!valuation) return <span className="text-muted-foreground">{loading ? '…' : '—'}</span>
  if (valuation.status !== 'OK' || !valuation.price) return <span className="text-muted-foreground">—</span>
  return (
    <div>
      <div className="tabular-nums">{formatMoney(valuation.price, currency, 4)}</div>
      {valuation.priceTime && (
        <div className="text-xs text-muted-foreground">
          {new Date(valuation.priceTime).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}
        </div>
      )}
    </div>
  )
}

/** Value column: market value, with the unrealized gain/loss (amount and %) underneath. */
export function ValueCell({ valuation, currency, loading }: { valuation?: HoldingValuation; currency: string; loading: boolean }) {
  if (!valuation) return <span className="text-muted-foreground">{loading ? '…' : '—'}</span>

  if (valuation.status !== 'OK' || !valuation.marketValue || !valuation.unrealizedGain) {
    // `title` shows the full explanation on hover, e.g. which symbol to use instead.
    return (
      <span className="text-xs text-amber-600 dark:text-amber-400" title={valuation.message ?? undefined}>
        {PROBLEM_LABELS[valuation.status as Exclude<HoldingValuation['status'], 'OK'>]}
      </span>
    )
  }

  const sign = signOf(valuation.unrealizedGain)
  const plus = sign > 0 ? '+' : ''
  return (
    <div>
      <div className="font-medium tabular-nums">{formatMoney(valuation.marketValue, currency)}</div>
      <div
        className={cn(
          'text-xs tabular-nums',
          sign > 0 && 'text-emerald-600 dark:text-emerald-400',
          sign < 0 && 'text-destructive',
          sign === 0 && 'text-muted-foreground',
        )}
      >
        {plus}{formatMoney(valuation.unrealizedGain, currency)}
        {valuation.unrealizedGainPercent && ` (${plus}${valuation.unrealizedGainPercent}%)`}
      </div>
    </div>
  )
}
