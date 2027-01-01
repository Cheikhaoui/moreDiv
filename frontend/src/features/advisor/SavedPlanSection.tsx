import { useState } from 'react'
import { Trash2 } from 'lucide-react'
import { generalErrorOf } from '@/api/client'
import { Section } from '@/components/common/Section'
import { Button } from '@/components/ui/button'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { formatMoney, formatQuantity } from '@/lib/format'
import { currentMonth, monthLabel, useDeleteSavedPlan, useSavedPlan, useSavedPlans } from './advisorApi'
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
          </p>
          <ul className="flex flex-wrap gap-x-6 gap-y-1 text-sm tabular-nums">
            {p.buys.map((b) => (
              <li key={b.symbol}>
                <span className="font-medium">{b.symbol}</span> {formatQuantity(b.shares)} shares
                <span className="text-muted-foreground"> · {formatMoney(b.cost, c)}</span>
              </li>
            ))}
          </ul>
          {p.warnings.length > 0 && (
            <p className="text-sm text-destructive">Breaks {p.warnings.length} limit(s): see the full plan.</p>
          )}

          <div className="flex flex-wrap items-center gap-2">
            <Button variant="outline" size="sm" onClick={() => setDetails((d) => !d)}>
              {details ? 'Hide the full plan' : 'Show the full plan'}
            </Button>
            {confirming ? (
              <>
                <Button variant="destructive" size="sm" disabled={remove.isPending}
                  onClick={() => remove.mutate(month, { onSuccess: () => setConfirming(false) })}>
                  Delete the {monthLabel(month)} plan
                </Button>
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
