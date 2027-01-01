import { useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { ArrowRight, ShoppingCart } from 'lucide-react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Section } from '@/components/common/Section'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { Table, TableBody, TableCell, TableFooter, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { usePortfolios, type Portfolio } from '@/features/portfolios/api'
import { useDebouncedValue } from '@/hooks/useDebouncedValue'
import { formatMoney, formatNumber, formatQuantity, signOf } from '@/lib/format'
import { decimal } from '@/lib/form'
import {
  useBuyPlan,
  useBuyPlanBudget,
  useOverallAdvisor,
  type BuyPlan,
  type BuyPlanBudget,
  type BuyPlanInput,
  type Profile,
} from './advisorApi'
import { Markdown } from './Markdown'

/**
 * On the portfolios page: how much to put in which portfolio this month, and what to buy with it.
 * The budget (cash + what can be borrowed at the target loan-to-value) is computed live as you type, without
 * the AI. "Suggest buys" asks the AI to pick the stocks; every number in the result comes from the backend.
 */
export function BuyPlanSection() {
  const overview = useOverallAdvisor()
  const list = usePortfolios()
  if (overview.isPending || list.isPending || overview.isError || !list.data?.length) return null
  return <BuyPlanForm portfolios={list.data} available={overview.data.available} profile={overview.data.profile} />
}

function BuyPlanForm({ portfolios, available, profile }: {
  portfolios: Portfolio[]
  available: boolean
  profile: Profile | null
}) {
  // Lazy initial state (a function): computed once on mount, like a field initializer in an Angular component.
  const [portfolioId, setPortfolioId] = useState(() => (portfolios.find((p) => p.marginEnabled) ?? portfolios[0]).id)
  const [cash, setCash] = useState(() => (profile?.monthlyContribution ? String(Number(profile.monthlyContribution)) : ''))
  const [useMargin, setUseMargin] = useState(true)
  const [target, setTarget] = useState('')
  const portfolio = portfolios.find((p) => p.id === portfolioId) ?? portfolios[0]
  const margin = useMargin && portfolio.marginEnabled

  // useMemo keeps the same object while the inputs don't change, so the debounce below isn't restarted by
  // every render (a new object each time would look like a new value). null: no valid amount yet.
  const input = useMemo<BuyPlanInput | null>(() => {
    const amount = decimal(cash)
    if (!amount || !/^\d+(\.\d{1,2})?$/.test(amount) || signOf(amount) === 0) return null
    return { portfolioId: portfolio.id, cash: amount, useMargin: margin, targetLoanToValuePercent: margin ? decimal(target) : undefined }
  }, [cash, portfolio.id, margin, target])
  const budget = useBuyPlanBudget(useDebouncedValue(input, 400))
  const plan = useBuyPlan()
  const targetError = fieldErrorsOf(budget.error).targetLoanToValuePercent

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (input) plan.mutate(input)
  }

  return (
    <Section title="Monthly buy plan">
      <div className="flex flex-col gap-4">
        <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4 lg:items-start">
            <Field id="plan-portfolio" label="Portfolio">
              <NativeSelect id="plan-portfolio" className="w-full" value={String(portfolio.id)}
                onChange={(e) => setPortfolioId(Number(e.target.value))}>
                {portfolios.map((p) => (
                  <NativeSelectOption key={p.id} value={String(p.id)}>
                    {p.name}{p.marginEnabled ? ' (margin)' : ''}
                  </NativeSelectOption>
                ))}
              </NativeSelect>
            </Field>
            <Field id="plan-cash" label={`Cash to invest (${portfolio.baseCurrency})`}>
              <Input id="plan-cash" inputMode="decimal" placeholder="3000" value={cash} onChange={(e) => setCash(e.target.value)} />
            </Field>
            <div className="flex flex-col gap-2">
              <Label>Margin</Label>
              <div className="flex h-9 items-center gap-2">
                <Checkbox id="plan-margin" checked={margin} disabled={!portfolio.marginEnabled}
                  onCheckedChange={(checked) => setUseMargin(checked === true)} />
                <Label htmlFor="plan-margin" className="font-normal">
                  {portfolio.marginEnabled ? 'Borrow on top of the cash' : 'Not a margin portfolio'}
                </Label>
              </div>
            </div>
            {margin && (
              <Field id="plan-target" label="Target loan-to-value (%)" error={targetError}
                hint={budget.data?.maxLoanToValuePercent
                  ? `Your maximum is ${formatNumber(budget.data.maxLoanToValuePercent)} %. Empty: maximum − 5.`
                  : 'Set a maximum in your investor profile, or enter a target.'}>
                <Input id="plan-target" inputMode="decimal" value={target} onChange={(e) => setTarget(e.target.value)}
                  placeholder={budget.data?.targetLoanToValuePercent ? formatNumber(budget.data.targetLoanToValuePercent) : ''}
                  aria-invalid={!!targetError} />
              </Field>
            )}
          </div>

          {input && budget.data && !targetError && <BudgetLine budget={budget.data} />}

          <div className="flex flex-wrap items-center gap-3">
            <Button type="submit" disabled={!input || !available || plan.isPending || !!targetError}>
              <ShoppingCart className="size-4" />
              {plan.isPending ? 'Researching…' : 'Suggest buys'}
            </Button>
            {!available && <span className="text-sm text-muted-foreground">The assistant is not set up (ANTHROPIC_API_KEY).</span>}
            {plan.isPending && <span className="text-sm text-muted-foreground">
              Checking your goals, prices, dividends and news: usually 1 to 3 minutes. <Elapsed />
            </span>}
          </div>
        </form>

        {plan.isError && <p className="text-sm text-destructive">{generalErrorOf(plan.error)}</p>}
        {plan.data && !plan.isPending && <PlanResult plan={plan.data} />}
      </div>
    </Section>
  )
}

/** Cash + loan room = budget, and where the loan-to-value would end up. */
function BudgetLine({ budget: b }: { budget: BuyPlanBudget }) {
  const c = b.baseCurrency
  const borrowing = signOf(b.loanRoom) > 0
  return (
    <div className="rounded-md bg-muted/50 px-3 py-2 text-sm">
      <p className="tabular-nums">
        <span className="font-medium">Budget {formatMoney(b.budget, c)}</span>
        {' = '}{formatMoney(b.cash, c)} cash
        {borrowing && <> + up to {formatMoney(b.loanRoom, c)} loan</>}
      </p>
      {borrowing && b.loanToValueAtFullBudgetPercent && (
        <p className="text-muted-foreground tabular-nums">
          Loan-to-value {formatNumber(b.loanToValuePercent ?? '0')} % → at most {formatNumber(b.loanToValueAtFullBudgetPercent)} %
          {b.targetLoanToValuePercent && <> (target {formatNumber(b.targetLoanToValuePercent)} %)</>}
          {b.loanAnnualRatePercent && <> · loan rate {formatNumber(b.loanAnnualRatePercent)} %</>}
        </p>
      )}
      {b.notes.map((n) => <p key={n} className="text-xs text-amber-700 dark:text-amber-400">{n}</p>)}
    </div>
  )
}

function PlanResult({ plan: p }: { plan: BuyPlan }) {
  const c = p.budget.baseCurrency
  return (
    <div className="flex flex-col gap-4 border-t pt-4">
      <p className="text-sm text-muted-foreground">
        Plan for {formatMoney(p.budget.cash, c)} in <span className="font-medium text-foreground">{p.budget.portfolioName}</span>
      </p>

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
        <p className="text-sm font-medium">
          Why these buys <span className="font-normal text-muted-foreground">· chosen by {p.model}</span>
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

/** Seconds since it appeared. useEffect with a cleanup is Angular's ngOnInit + ngOnDestroy for the interval. */
function Elapsed() {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const timer = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(timer)
  }, [])
  return <span className="tabular-nums">({seconds} s)</span>
}
