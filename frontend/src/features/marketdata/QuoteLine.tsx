import { Button } from '@/components/ui/button'
import { formatMoney, formatNumber } from '@/lib/format'
import { useQuote } from './api'

/** "Current price $96.99 · NYSE · 21 Nov, 22:00  [Use as purchase price]" for one symbol. */
export function QuoteLine({ symbol, onUsePrice }: {
  symbol: string
  /** unit is 'GBX' when the price is in pence (London), otherwise undefined (the quote's currency). */
  onUsePrice: (price: string, unit?: 'GBX') => void
}) {
  const { data: quote, isPending, isError } = useQuote(symbol)

  if (isPending) return <p className="text-sm text-muted-foreground">Fetching current price…</p>
  if (isError) return <p className="text-sm text-muted-foreground">Current price unavailable. Enter the price yourself.</p>

  // London listings quote in pence ("GBp"), not pounds: show it as such rather than as £.
  const pence = quote.currency === 'GBp'
  const price = pence ? `${formatNumber(quote.price, 4)} pence` : formatMoney(quote.price, quote.currency, 4)
  const when = quote.marketTime
    ? new Date(quote.marketTime).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
    : null

  return (
    <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-muted/50 px-3 py-2 text-sm">
      <span>
        Current price <span className="font-semibold tabular-nums">{price}</span>
        <span className="text-muted-foreground"> {[quote.exchangeName, when].filter(Boolean).join(' · ')}</span>
      </span>
      <Button type="button" size="sm" variant="outline" onClick={() => onUsePrice(quote.price, pence ? 'GBX' : undefined)}>
        Use as purchase price
      </Button>
    </div>
  )
}
