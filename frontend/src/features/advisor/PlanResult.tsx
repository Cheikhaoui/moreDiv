import type { ReactNode } from 'react'
import { ArrowRight } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Table, TableBody, TableCell, TableFooter, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatMoney, formatNumber, formatQuantity, signOf } from '@/lib/format'
import type { BuyPlan, Verdict } from './advisorApi'
import { Markdown } from './Markdown'

/**
 * A plan with every figure the backend computed: the buys, money, loan-to-value, all portfolios together,
 * goals and the explanation. Used for a new plan, a challenged one and a kept one.
 */
export function PlanResult({ plan: p }: { plan: BuyPlan }) {
  const c = p.budget.baseCurrency
  return (
    <div className="flex flex-col gap-4 border-t pt-4">
      <p className="text-sm text-muted-foreground">
        Plan for {formatMoney(p.budget.cash, c)} in <span className="font-medium text-foreground">{p.budget.portfolioName}</span>
      </p>

      {p.warnings.length > 0 && (
        <div className="rounded-md border border-destructive/40 bg-destructive/5 px-3 py-2 text-sm text-destructive">
          <p className="font-medium">Your version breaks these limits (you can still keep it):</p>
          {p.warnings.map((w) => <p key={w}>{w}</p>)}
        </div>
      )}

      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>Stock</TableHead>
            <TableHead className="text-right">Shares</TableHead>
            <TableHead className="text-right">Price</TableHead>
            <TableHead className="text-right">Cost</TableHead>
            <TableHead className="text-right">Yield</TableHead>
            <TableHead className="text-right">+ Income / month</TableHead>
            <TableHead className="text-right">Weight now<div className="font-normal text-muted-foreground">all portfolios</div></TableHead>
            <TableHead className="text-right">Weight after<div className="font-normal text-muted-foreground">all portfolios</div></TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {p.buys.map((b) => (
            <TableRow key={b.symbol} className="align-top">
              <TableCell className="whitespace-normal">
                <div className="font-medium">
                  {b.symbol} <span className="font-normal text-muted-foreground">{b.name}</span>
                  <span className="ml-2 text-xs font-normal text-muted-foreground">
                    {b.fund ? 'ETF/fund' : 'stock'}{b.highYield && ' · high-yield'}
                  </span>
                </div>
                <div className="text-xs text-muted-foreground">{b.reason}</div>
              </TableCell>
              <TableCell className="text-right tabular-nums">{formatQuantity(b.shares)}</TableCell>
              <TableCell className="text-right tabular-nums">
                {formatMoney(b.price, b.priceCurrency, 4)}
                {b.priceCurrency !== c && <div className="text-xs text-muted-foreground">{formatMoney(b.priceInBase, c, 4)}</div>}
              </TableCell>
              <TableCell className="text-right tabular-nums">{formatMoney(b.cost, c)}</TableCell>
              <TableCell className="text-right tabular-nums">{b.dividendYieldPercent ? `${formatNumber(b.dividendYieldPercent)} %` : '—'}</TableCell>
              <TableCell className="text-right tabular-nums">{formatMoney(b.expectedMonthlyDividends, c)}</TableCell>
              <TableCell className="text-right tabular-nums">{pct(b.weightNowPercent)}</TableCell>
              <TableCell className="text-right tabular-nums">
                <span className="font-medium">{pct(b.weightAfterPercent)}</span>
                {b.limitPercent && <div className="text-xs text-muted-foreground">limit {formatNumber(b.limitPercent)} %</div>}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
        <TableFooter>
          <TableRow>
            <TableCell colSpan={3}>Total</TableCell>
            <TableCell className="text-right tabular-nums">{formatMoney(p.totalCost, c)}</TableCell>
            <TableCell />
            <TableCell className="text-right tabular-nums">{formatMoney(p.addedMonthlyDividends, c)}</TableCell>
            <TableCell colSpan={2} />
          </TableRow>
        </TableFooter>
      </Table>

      <dl className="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-2 lg:grid-cols-4">
        <Figure label="Paid with cash" value={formatMoney(p.cashUsed, c)} />
        <Figure label="Borrowed" value={formatMoney(p.loanUsed, c)}
          sub={signOf(p.loanUsed) > 0 && p.extraAnnualInterest ? `≈ ${formatMoney(p.extraAnnualInterest, c)} interest / year` : undefined} />
        <Figure label="Cash left" value={formatMoney(p.cashLeft, c)} sub="whole shares only" />
        <Figure label="Loan-to-value"
          value={<>{formatNumber(p.budget.loanToValuePercent ?? '0')} % <ArrowRight className="inline size-3" /> {formatNumber(p.loanToValueAfterPercent ?? '0')} %</>}
          sub={p.budget.maxLoanToValuePercent ? `maximum ${formatNumber(p.budget.maxLoanToValuePercent)} %` : undefined} />
      </dl>

      <AllPortfoliosLine all={p.allPortfolios} />

      {p.goals.length > 0 && (
        <div className="flex flex-col gap-1 text-sm">
          <p className="font-medium">Goals</p>
          {p.goals.map((g) => (
            <p key={g.objective + g.appliesTo} className="tabular-nums">
              <span className="text-muted-foreground">{g.objective} ({g.appliesTo}): </span>
              {g.incomeBefore && g.incomeAfter && g.progressBeforePercent && g.progressAfterPercent ? (
                <>
                  {formatMoney(g.incomeBefore, g.currency)} → {formatMoney(g.incomeAfter, g.currency)} / month
                  {' '}({formatNumber(g.progressBeforePercent)} % → <span className="font-medium">{formatNumber(g.progressAfterPercent)} %</span>
                  {' '}of {formatMoney(g.targetMonthlyIncome, g.currency)})
                </>
              ) : 'progress unknown'}
            </p>
          ))}
        </div>
      )}

      <div className="flex flex-col gap-1">
        <p className="flex flex-wrap items-center gap-2 text-sm font-medium">
          Why these buys
          {p.verdict && <VerdictBadge verdict={p.verdict} />}
          <span className="font-normal text-muted-foreground">· {p.model ? `by ${p.model}` : 'your own version'}</span>
        </p>
        <div className="text-sm"><Markdown>{p.explanation}</Markdown></div>
      </div>

      <div className="text-xs text-muted-foreground">
        {p.notes.map((n) => <p key={n}>{n}</p>)}
        <p>Not personal financial advice from a licensed adviser: the decision is yours.</p>
      </div>
    </div>
  )
}

/** All portfolios together, before → after the whole plan, with the limits that apply. */
function AllPortfoliosLine({ all }: { all: BuyPlan['allPortfolios'] }) {
  const items = [
    { label: 'Dividend yield', now: all.yieldNowPercent, after: all.yieldAfterPercent, limit: null },
    { label: 'High-yield', now: all.highYieldNowPercent, after: all.highYieldAfterPercent, limit: all.highYieldLimitPercent },
    // The main currency has no limit; the others do.
    ...all.currencies
      .filter((x) => x.currency !== all.currency)
      .map((x) => ({ label: x.currency, now: x.nowPercent, after: x.afterPercent, limit: x.limitPercent })),
  ]
  return (
    <div className="flex flex-col gap-1 text-sm">
      <p className="font-medium">All portfolios together</p>
      <p className="flex flex-wrap gap-x-5 gap-y-1 tabular-nums">
        {items.map((i) => (
          <span key={i.label}>
            <span className="text-muted-foreground">{i.label} </span>
            {pct(i.now)} → <span className="font-medium">{pct(i.after)}</span>
            {i.limit && <span className="text-muted-foreground"> (max {formatNumber(i.limit)} %)</span>}
          </span>
        ))}
      </p>
    </div>
  )
}

function pct(value: string | null) {
  return value ? `${formatNumber(value)} %` : '—'
}

function Figure({ label, value, sub }: { label: string; value: ReactNode; sub?: string }) {
  return (
    <div>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="font-medium tabular-nums">{value}</dd>
      {sub && <dd className="text-xs text-muted-foreground">{sub}</dd>}
    </div>
  )
}

/** The AI's answer to a challenge: it took your version, or it recommends another plan. */
export function VerdictBadge({ verdict }: { verdict: Verdict }) {
  return verdict === 'AGREE'
    ? <Badge variant="secondary">AI agrees with your version</Badge>
    : <Badge variant="destructive">AI disagrees: its plan below</Badge>
}
