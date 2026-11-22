import { useState } from 'react'
import { Section } from '@/components/common/Section'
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
import { portfolioChat, useAdvisor, type Goals } from './advisorApi'
import { Chat, ClearChatButton } from './Chat'
import { GoalsForm } from './GoalsForm'

const SUGGESTIONS = [
  'How is my portfolio doing against my goals?',
  'What should I buy with my monthly contribution?',
  'Is my margin loan safe?',
  'Is my portfolio well diversified?',
]

/** Goals first, then the chat. The assistant reads live portfolio data on every question. */
export function AdvisorPanel({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const { data, isPending, isError, error } = useAdvisor(portfolioId)

  let body
  if (isPending) body = <p className="text-sm text-muted-foreground">Loading…</p>
  else if (isError) body = <p className="text-sm text-destructive">Could not load the assistant: {error.message}</p>
  else if (!data.goals) {
    body = (
      <div className="flex max-w-3xl flex-col gap-4">
        <p className="text-sm text-muted-foreground">
          Start by telling the assistant what you want. It uses your goals in every answer, together with your
          live holdings, dividends and margin loan.
        </p>
        <GoalsForm portfolioId={portfolioId} baseCurrency={baseCurrency} goals={null} />
      </div>
    )
  } else {
    body = (
      <div className="flex flex-col gap-4">
        <GoalsSummary goals={data.goals} baseCurrency={baseCurrency} />
        {!data.available && (
          <p className="text-sm text-amber-700 dark:text-amber-400">
            The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.
          </p>
        )}
        <Chat scope={portfolioChat(portfolioId)} messages={data.messages} disabled={!data.available}
          suggestions={SUGGESTIONS}
          waitingText="Looking at your portfolio and market data… this can take up to a minute." />
      </div>
    )
  }

  return (
    <Section
      title="Investment assistant"
      action={data?.goals && (
        <div className="flex items-center gap-1">
          <EditGoalsDialog portfolioId={portfolioId} baseCurrency={baseCurrency} goals={data.goals} />
          {data.messages.length > 0 && (
            <ClearChatButton scope={portfolioChat(portfolioId)}
              description="All questions and answers of this portfolio are deleted. Your goals are kept." />
          )}
        </div>
      )}
    >
      {body}
    </Section>
  )
}

function GoalsSummary({ goals, baseCurrency }: { goals: Goals; baseCurrency: string }) {
  const parts = [
    goals.targetMonthlyIncome && `${formatMoney(goals.targetMonthlyIncome, baseCurrency)} / month`,
    goals.targetDate && `by ${formatDate(goals.targetDate)}`,
    goals.monthlyContribution && `adding ${formatMoney(goals.monthlyContribution, baseCurrency)} / month`,
    `${goals.riskTolerance.toLowerCase()} risk`,
    goals.maxLoanToValuePercent && `loan-to-value max ${formatNumber(goals.maxLoanToValuePercent)} %`,
  ].filter(Boolean)
  return (
    <div className="rounded-md bg-muted/50 px-3 py-2 text-sm">
      <span className="font-medium">Goal:</span> {goals.objective}
      <div className="text-xs text-muted-foreground">{parts.join(' · ')}</div>
    </div>
  )
}

function EditGoalsDialog({ portfolioId, baseCurrency, goals }: { portfolioId: number; baseCurrency: string; goals: Goals }) {
  const [open, setOpen] = useState(false)
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button variant="outline" size="sm">Edit goals</Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Your goals</DialogTitle>
          <DialogDescription>The assistant reads these before every answer.</DialogDescription>
        </DialogHeader>
        {/* Rendered only while open, so the form starts from the saved goals each time. */}
        {open && <GoalsForm portfolioId={portfolioId} baseCurrency={baseCurrency} goals={goals} onSaved={() => setOpen(false)} />}
      </DialogContent>
    </Dialog>
  )
}
