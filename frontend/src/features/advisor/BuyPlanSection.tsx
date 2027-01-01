import { useMemo, useState, type FormEvent } from 'react'
import { ShoppingCart } from 'lucide-react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Section } from '@/components/common/Section'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { usePortfolios, type Portfolio } from '@/features/portfolios/api'
import { useDebouncedValue } from '@/hooks/useDebouncedValue'
import { formatMoney, formatNumber, signOf } from '@/lib/format'
import { decimal } from '@/lib/form'
import {
  useBuyPlan,
  useBuyPlanBudget,
  useOverallAdvisor,
  type BuyPlanBudget,
  type BuyPlanInput,
  type Profile,
} from './advisorApi'
import { Elapsed } from './Elapsed'
import { PlanWorkbench } from './PlanWorkbench'

/**
 * On the portfolios page: how much to put in which portfolio this month, and what to buy with it.
 * The budget (cash + what can be borrowed at the target loan-to-value) is computed live as you type, without
 * the AI. "Suggest buys" asks the AI to pick the stocks; every number in the result comes from the backend.
 * The plan can then be challenged, edited and saved as the month's plan (see PlanWorkbench).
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
        {/* key: a new plan starts a fresh workbench (its edits and discussion reset), like a new component instance. */}
        {plan.data && plan.variables && !plan.isPending && (
          <PlanWorkbench key={plan.submittedAt} request={plan.variables} initial={plan.data} />
        )}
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
