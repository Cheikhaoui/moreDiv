import type { ReactNode } from 'react'
import { cn } from '@/lib/utils'
import { formatMoney, formatNumber } from '@/lib/format'
import { useMarginMetrics } from './marginApi'

/**
 * Loan-to-value, equity, yearly interest and how far prices can fall. Every number comes from the
 * server (unit-tested Java); this component only formats and colours them.
 */
export function MarginRisk({ portfolioId }: { portfolioId: number }) {
  const { data: m, isPending, isError } = useMarginMetrics(portfolioId)

  if (isPending) return <p className="text-sm text-muted-foreground">Calculating loan-to-value…</p>
  if (isError) return <p className="text-sm text-muted-foreground">Loan-to-value is not available right now.</p>

  if (m.loan === null || m.loanToValuePercent === null || m.equity === null) {
    return (
      <p className="text-sm text-muted-foreground">
        Loan-to-value is not available: {m.holdingsValued === 0
          ? 'no holding could be valued with current prices.'
          : `no exchange rate to ${m.baseCurrency} for the loan's currency.`}
      </p>
    )
  }

  const ltv = m.loanToValuePercent
  const money = (v: string) => formatMoney(v, m.baseCurrency)

  return (
    // @container: the stats below adapt to this box's width, not the window's, because the section
    // is narrow in the sidebar on wide screens and wide on medium ones.
    <div className="@container flex flex-col gap-4">
      <div>
        <div className="flex items-baseline justify-between gap-2">
          <span className="text-sm text-muted-foreground">Loan-to-value</span>
          <span className={cn('text-2xl font-semibold tabular-nums', levelText(ltv))}>{formatNumber(ltv)} %</span>
        </div>
        {/* The bar width is the server's percentage used as-is; CSS min() caps it at the full width. */}
        <div className="mt-1 h-2 overflow-hidden rounded-full bg-muted" aria-hidden>
          <div className={cn('h-full rounded-full', levelBar(ltv))} style={{ width: `min(100%, ${ltv}%)` }} />
        </div>
        <p className="mt-1 text-xs text-muted-foreground">
          Loan ÷ portfolio value. The lower, the safer.
        </p>
      </div>

      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm @xl:grid-cols-4">
        <Stat label="Portfolio value">{money(m.portfolioValue)}</Stat>
        <Stat label="Loan">{money(m.loan)}</Stat>
        <Stat label="Your equity">{money(m.equity)}</Stat>
        <Stat label="Interest per year">{m.annualInterest ? money(m.annualInterest) : '—'}</Stat>
      </dl>

      {m.cushions.length > 0 && Number(m.loan) > 0 && (
        <div className="text-sm">
          <p className="mb-1 text-muted-foreground">If prices fall, the loan stays the same. Loan-to-value reaches</p>
          <ul className="flex flex-col gap-0.5">
            {m.cushions.map((c) => (
              <li key={c.loanToValuePercent} className="tabular-nums">
                <span className="inline-block w-12 font-medium">{formatNumber(c.loanToValuePercent)} %</span>
                {signIsZero(c.maxDropPercent)
                  ? <span className="text-destructive">already reached</span>
                  : <>after a fall of <span className="font-medium">{formatNumber(c.maxDropPercent)} %</span></>}
              </li>
            ))}
          </ul>
        </div>
      )}

      <Footnotes>
        {m.holdingsNotValued > 0 && (
          <li className="text-amber-700 dark:text-amber-400">
            {m.holdingsNotValued} holding{m.holdingsNotValued > 1 ? 's' : ''} could not be valued and{' '}
            {m.holdingsNotValued > 1 ? 'are' : 'is'} left out, so the real loan-to-value is lower than shown.
          </li>
        )}
        {m.exchangeRates.map((r) => (
          <li key={r.from}>1 {r.from} = {formatNumber(r.rate, 6)} {r.to}</li>
        ))}
        <li>Live prices, refreshed every minute. Uses your last entered loan.</li>
      </Footnotes>
    </div>
  )
}

function Stat({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="font-medium tabular-nums">{children}</dd>
    </div>
  )
}

function Footnotes({ children }: { children: ReactNode }) {
  return <ul className="flex flex-col gap-0.5 text-xs text-muted-foreground">{children}</ul>
}

const signIsZero = (v: string) => !/[1-9]/.test(v)

// Colour bands for display only (no money math): up to 30 % calm, 30–50 % caution, above 50 % danger.
function level(ltv: string) {
  const n = Number(ltv)
  return n < 30 ? 'ok' : n < 50 ? 'warn' : 'danger'
}
const levelText = (ltv: string) =>
  ({ ok: 'text-emerald-700 dark:text-emerald-400', warn: 'text-amber-700 dark:text-amber-400', danger: 'text-destructive' })[level(ltv)]
const levelBar = (ltv: string) =>
  ({ ok: 'bg-emerald-600', warn: 'bg-amber-500', danger: 'bg-destructive' })[level(ltv)]
