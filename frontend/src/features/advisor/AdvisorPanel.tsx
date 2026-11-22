import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { Bot, Send, User } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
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
import { Textarea } from '@/components/ui/textarea'
import { formatDate, formatMoney, formatNumber } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useAdvisor, useAsk, useClearChat, type ChatMessage, type Goals } from './advisorApi'
import { GoalsForm } from './GoalsForm'
import { Markdown } from './Markdown'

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
        <Chat portfolioId={portfolioId} messages={data.messages} disabled={!data.available} />
      </div>
    )
  }

  return (
    <Section
      title="Investment assistant"
      action={data?.goals && (
        <div className="flex items-center gap-1">
          <EditGoalsDialog portfolioId={portfolioId} baseCurrency={baseCurrency} goals={data.goals} />
          {data.messages.length > 0 && <ClearChatButton portfolioId={portfolioId} />}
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

function ClearChatButton({ portfolioId }: { portfolioId: number }) {
  const clear = useClearChat(portfolioId)
  return (
    <ConfirmDeleteButton
      title="Clear the chat?"
      description="All questions and answers of this portfolio are deleted. Your goals are kept."
      onConfirm={() => clear.mutateAsync()}
    />
  )
}

function Chat({ portfolioId, messages, disabled }: { portfolioId: number; messages: ChatMessage[]; disabled: boolean }) {
  const [draft, setDraft] = useState('')
  const ask = useAsk(portfolioId)
  const error = ask.error?.message // every failure here is one message (no form fields to attach it to)

  // useRef holds a DOM element across renders without causing re-renders (like Angular's @ViewChild).
  // useEffect runs after React has updated the page: here, scroll to the newest message.
  const bottom = useRef<HTMLDivElement>(null)
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [messages.length, ask.isPending])

  function send(text: string) {
    const question = text.trim()
    if (!question || ask.isPending) return
    // The draft is cleared only on success, so a failed question can be sent again without retyping.
    ask.mutate(question, { onSuccess: () => setDraft('') })
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    send(draft)
  }

  // Enter sends, Shift+Enter adds a new line (as in most chat apps).
  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      send(draft)
    }
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="flex max-h-[min(70vh,720px)] flex-col gap-3 overflow-y-auto pr-1">
        {messages.length === 0 && !ask.isPending && (
          <div className="flex flex-wrap gap-2">
            {SUGGESTIONS.map((s) => (
              <Button key={s} variant="outline" size="sm" disabled={disabled} onClick={() => send(s)}>{s}</Button>
            ))}
          </div>
        )}
        {messages.map((m) => <Bubble key={m.id} role={m.role} content={m.content} />)}
        {/* While waiting, show the question already (ask.variables is what was passed to mutate). */}
        {ask.isPending && (
          <>
            <Bubble role="USER" content={ask.variables} />
            <p className="flex items-center gap-2 pl-9 text-sm text-muted-foreground">
              <span className="size-2 animate-pulse rounded-full bg-primary" />
              Looking at your portfolio and market data… this can take up to a minute.
            </p>
          </>
        )}
        <div ref={bottom} />
      </div>

      {error && <p className="text-sm text-destructive">{error}</p>}
      <form onSubmit={handleSubmit} className="flex items-end gap-2">
        <Textarea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder="Ask about your portfolio, a stock, what to buy next…"
          rows={2}
          maxLength={4000}
          disabled={disabled}
          className="min-h-0 resize-none"
          aria-label="Your question"
        />
        <Button type="submit" size="icon" disabled={disabled || ask.isPending || !draft.trim()} aria-label="Send">
          <Send />
        </Button>
      </form>
      <p className="text-xs text-muted-foreground">
        AI answers based on your goals and live Yahoo Finance data; numbers are calculated by the app, not the AI.
        Not personal financial advice. Each question uses your Anthropic API credits.
      </p>
    </div>
  )
}

function Bubble({ role, content }: { role: ChatMessage['role']; content: string }) {
  const user = role === 'USER'
  return (
    <div className={cn('flex gap-2', user && 'flex-row-reverse')}>
      <div className={cn('mt-1 flex size-7 shrink-0 items-center justify-center rounded-full',
        user ? 'bg-primary text-primary-foreground' : 'bg-muted')}>
        {user ? <User className="size-4" /> : <Bot className="size-4" />}
      </div>
      <div className={cn('max-w-[min(100%,52rem)] rounded-lg px-3 py-2 text-sm',
        user ? 'bg-primary text-primary-foreground whitespace-pre-wrap' : 'bg-muted/60')}>
        {user ? content : <Markdown>{content}</Markdown>}
      </div>
    </div>
  )
}
