import { useState } from 'react'
import { Pencil, Plus, Target, Trash2 } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { formatDate, formatMoney, formatNumber } from '@/lib/format'
import { useAdvisor, useDeleteGoal, type Goal } from './advisorApi'
import { GoalsForm } from './GoalsForm'

/** The portfolio's goals. Every chat with the assistant gets all of them, in every question. */
export function GoalsSection({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const { data, isPending, isError, error } = useAdvisor(portfolioId)

  let body
  if (isPending) body = <p className="text-sm text-muted-foreground">Loading…</p>
  else if (isError) body = <p className="text-sm text-destructive">Could not load the goals: {error.message}</p>
  else if (data.goals.length === 0) {
    body = (
      <p className="text-sm text-muted-foreground">
        No goals yet. Tell the assistant what you want from this portfolio, e.g. a monthly dividend income by a
        date, or a cash reserve. It keeps all your goals in mind in every chat.
      </p>
    )
  } else {
    body = (
      <ul className="grid gap-3 md:grid-cols-2">
        {data.goals.map((g) => (
          <GoalCard key={g.id} portfolioId={portfolioId} baseCurrency={baseCurrency} goal={g} />
        ))}
      </ul>
    )
  }

  return (
    <Section
      title="Goals"
      action={<GoalDialog portfolioId={portfolioId} baseCurrency={baseCurrency} goal={null} />}
    >
      {body}
    </Section>
  )
}

function GoalCard({ portfolioId, baseCurrency, goal }: { portfolioId: number; baseCurrency: string; goal: Goal }) {
  const deleteGoal = useDeleteGoal(portfolioId)
  const details = [
    goal.targetMonthlyIncome && `${formatMoney(goal.targetMonthlyIncome, baseCurrency)} / month`,
    goal.targetDate && `by ${formatDate(goal.targetDate)}`,
    goal.monthlyContribution && `adding ${formatMoney(goal.monthlyContribution, baseCurrency)} / month`,
    goal.maxLoanToValuePercent && `loan-to-value max ${formatNumber(goal.maxLoanToValuePercent)} %`,
  ].filter(Boolean)

  return (
    <li className="flex gap-3 rounded-lg border p-3">
      <Target className="mt-0.5 size-4 shrink-0 text-primary" />
      <div className="min-w-0 flex-1">
        <p className="text-sm font-medium">{goal.objective}</p>
        <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
          <Badge variant="outline" className="font-normal">{goal.riskTolerance.toLowerCase()} risk</Badge>
          {details.map((d) => <span key={d as string}>{d}</span>)}
        </div>
        {goal.preferences && <p className="mt-1 text-xs text-muted-foreground">{goal.preferences}</p>}
      </div>
      <div className="flex shrink-0 items-start">
        <GoalDialog portfolioId={portfolioId} baseCurrency={baseCurrency} goal={goal} />
        <ConfirmDeleteButton
          title="Delete this goal?"
          description={`“${goal.objective}” is removed. The assistant stops using it from the next question on.`}
          onConfirm={() => deleteGoal.mutateAsync(goal.id)}
          trigger={
            <Button variant="ghost" size="icon" className="size-8 text-muted-foreground" aria-label="Delete goal">
              <Trash2 />
            </Button>
          }
        />
      </div>
    </li>
  )
}

/** "Add goal" (goal = null) or the edit pencil of one goal. */
function GoalDialog({ portfolioId, baseCurrency, goal }: { portfolioId: number; baseCurrency: string; goal: Goal | null }) {
  const [open, setOpen] = useState(false)
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        {goal ? (
          <Button variant="ghost" size="icon" className="size-8 text-muted-foreground" aria-label="Edit goal">
            <Pencil />
          </Button>
        ) : (
          <Button variant="outline" size="sm"><Plus /> Add goal</Button>
        )}
      </DialogTrigger>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{goal ? 'Edit goal' : 'New goal'}</DialogTitle>
          <DialogDescription>The assistant reads all your goals before every answer.</DialogDescription>
        </DialogHeader>
        {/* Rendered only while open, so the form starts from the saved goal each time. */}
        {open && <GoalsForm portfolioId={portfolioId} baseCurrency={baseCurrency} goal={goal} onSaved={() => setOpen(false)} />}
      </DialogContent>
    </Dialog>
  )
}
