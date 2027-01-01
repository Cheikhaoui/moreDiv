import { useState } from 'react'
import { Check, Trash2, Undo2 } from 'lucide-react'
import { generalErrorOf } from '@/api/client'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { formatDate, formatMoney, formatQuantity } from '@/lib/format'
import {
  currentMonth, monthLabel, useDeleteSavedPlan, useSavedPlan, useSavedPlans, useUndoStep,
  type BuyPlan, type PlanStep, type SavedBuyPlan,
} from './advisorApi'
import { ExecutePlanDialog } from './ExecutePlanDialog'
import { Discussion } from './PlanWorkbench'
import { PlanResult, VerdictBadge } from './PlanResult'

/** The plan you kept for this month (or an earlier one), as saved: prices and figures from the day you saved it. */
export function SavedPlanSection() {
  const list = useSavedPlans()
  const [chosen, setChosen] = useState<string | null>(null)
  const [details, setDetails] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const months = list.data ?? []
  // The chosen month if it still exists, else the newest (this month's when there is one).
  const month = months.some((m) => m.month === chosen) ? chosen : months[0]?.month ?? null
  const saved = useSavedPlan(month)
  const remove = useDeleteSavedPlan()

  if (!month) return null
  const title = month === currentMonth() ? `This month's plan · ${monthLabel(month)}` : `Plan of ${monthLabel(month)}`
  const p = saved.data?.plan
  const c = p?.budget.baseCurrency ?? ''

  return (
    <Section
      title={title}
      action={months.length > 1 && (
        <NativeSelect size="sm" value={month} aria-label="Month" onChange={(e) => { setChosen(e.target.value); setConfirming(false) }}>
          {months.map((m) => <NativeSelectOption key={m.month} value={m.month}>{monthLabel(m.month)}</NativeSelectOption>)}
        </NativeSelect>
      )}
    >
      {saved.isPending && <p className="text-sm text-muted-foreground">Loading…</p>}
      {saved.isError && <p className="text-sm text-destructive">{generalErrorOf(saved.error)}</p>}
      {p && saved.data && (
        <div className="flex flex-col gap-3">
          <p className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
            <span>
              {formatMoney(p.totalCost, c)} in <span className="font-medium text-foreground">{p.budget.portfolioName}</span>
              {' · saved '}{new Date(saved.data.savedAt).toLocaleString()}
              {' · '}{p.model ? `by ${p.model}` : 'your own version'}
            </span>
            {p.verdict && <VerdictBadge verdict={p.verdict} />}
            <ExecutionBadge saved={saved.data} />
          </p>
          <Steps saved={saved.data} />
          {p.warnings.length > 0 && (
            <p className="text-sm text-destructive">Breaks {p.warnings.length} limit(s): see the full plan.</p>
          )}

          <div className="flex flex-wrap items-center gap-2">
            {saved.data.execution !== 'DONE' && saved.data.portfolioId !== null && <ExecutePlanDialog saved={saved.data} />}
            <Button variant="outline" size="sm" onClick={() => setDetails((d) => !d)}>
              {details ? 'Hide the full plan' : 'Show the full plan'}
            </Button>
            {confirming ? (
              <>
                <Button variant="destructive" size="sm" disabled={remove.isPending}
                  onClick={() => remove.mutate(month, { onSuccess: () => setConfirming(false) })}>
                  Delete the {monthLabel(month)} plan
                </Button>
                {saved.data.execution !== 'NOT_STARTED' && (
                  <span className="text-xs text-muted-foreground">What you bought stays in the portfolio.</span>
                )}
                <Button variant="ghost" size="sm" onClick={() => setConfirming(false)}>Cancel</Button>
              </>
            ) : (
              <Button variant="ghost" size="sm" onClick={() => setConfirming(true)}>
                <Trash2 className="size-4" /> Delete
              </Button>
            )}
          </div>

          {details && (
            <>
              {saved.data.discussion.length > 0 && <Discussion entries={saved.data.discussion} />}
              <PlanResult plan={p} />
            </>
          )}
        </div>
      )}
    </Section>
  )
}

function ExecutionBadge({ saved }: { saved: SavedBuyPlan }) {
  if (saved.execution === 'NOT_STARTED') return null
  if (saved.execution === 'DONE') return <Badge className="bg-emerald-600 text-white">Executed</Badge>
  const done = saved.steps.filter((s) => s.status !== 'TO_DO').length
  return <Badge variant="secondary">{done} of {saved.steps.length} done</Badge>
}

/** Each stock: still to buy (as planned), bought (what you really got, against the plan) or skipped, with Undo. */
function Steps({ saved }: { saved: SavedBuyPlan }) {
  const undo = useUndoStep(saved.month)
  // The stock whose undo waits for a second click: undoing a buy deletes it from the portfolio.
  const [confirming, setConfirming] = useState<string | null>(null)
  const buys = new Map(saved.plan.buys.map((b) => [b.symbol, b]))
  const c = saved.plan.budget.baseCurrency

  return (
    <div className="flex flex-col gap-2">
      <ul className="flex flex-col gap-1 text-sm tabular-nums">
        {saved.steps.map((s) => (
          <li key={s.symbol} className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <StepLine step={s} buy={buys.get(s.symbol)!} currency={c} />
            {s.status !== 'TO_DO' && (confirming === s.symbol ? (
              <>
                <Button variant="destructive" size="xs" disabled={undo.isPending}
                  onClick={() => undo.mutate(s.symbol, { onSettled: () => setConfirming(null) })}>
                  {s.status === 'BOUGHT' ? 'Delete this buy from the portfolio' : 'Back to do'}
                </Button>
                <Button variant="ghost" size="xs" onClick={() => setConfirming(null)}>Cancel</Button>
              </>
            ) : (
              <Button variant="ghost" size="xs" onClick={() => { undo.reset(); setConfirming(s.symbol) }}>
                <Undo2 className="size-3" /> Undo
              </Button>
            ))}
          </li>
        ))}
      </ul>
      {undo.isError && <p className="text-sm text-destructive">{undo.error.message}</p>}
    </div>
  )
}

function StepLine({ step, buy, currency }: { step: PlanStep; buy: BuyPlan['buys'][number]; currency: string }) {
  if (step.status === 'SKIPPED') {
    return <span className="text-muted-foreground"><span className="font-medium line-through">{step.symbol}</span> skipped</span>
  }
  if (step.status === 'BOUGHT') {
    return (
      <span>
        <Check className="mr-1 inline size-4 text-emerald-600" />
        <span className="font-medium">{step.symbol}</span> {formatQuantity(step.shares!)}
        {formatQuantity(step.shares!) !== formatQuantity(buy.shares) && <span className="text-muted-foreground"> (planned {formatQuantity(buy.shares)})</span>}
        {' '}shares at {formatMoney(step.price!, step.currency!, 4)}
        <span className="text-muted-foreground"> · {formatMoney(step.cost!, step.currency!)} · {formatDate(step.tradeDate!)}</span>
      </span>
    )
  }
  return (
    <span>
      <span className="font-medium">{step.symbol}</span> {formatQuantity(buy.shares)} shares
      <span className="text-muted-foreground"> · {formatMoney(buy.cost, currency)} · to buy</span>
    </span>
  )
}
