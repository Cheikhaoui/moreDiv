import { formatDate, formatMoney, formatNumber, formatQuantity } from '@/lib/format'
import type { DividendPayment } from './ledgerApi'

/** Dividends of one holding, newest first: shares held at the ex-date × amount per share. */
export function DividendList({ payments, currency }: { payments: DividendPayment[]; currency: string }) {
  return (
    <div>
      <h4 className="mb-1 text-sm font-medium">Dividends (gross)</h4>
      <ul className="divide-y text-sm">
        {payments.map((p) => (
          <li key={p.exDate} className="flex items-center gap-3 py-1.5">
            <span className="w-28 shrink-0 text-muted-foreground">{formatDate(p.exDate)}</span>
            <span className="flex-1 text-muted-foreground tabular-nums">
              {formatQuantity(p.shares)} × {formatNumber(p.perShare, 6)} {currency}
            </span>
            <span className="tabular-nums">{formatMoney(p.amount, currency)}</span>
          </li>
        ))}
      </ul>
      <p className="mt-1 text-xs text-muted-foreground">Dates are ex-dividend dates. Withholding tax is not deducted yet.</p>
    </div>
  )
}
