import { useState } from 'react'
import { Check, MessageSquareWarning, Plus, Save, Send, Trash2, X } from 'lucide-react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { StockSearch } from '@/features/marketdata/StockSearch'
import {
  currentMonth,
  linesOf,
  monthLabel,
  useChallengePlan,
  useEvaluatePlan,
  useSavedPlan,
  useSavePlan,
  type BuyPlan,
  type BuyPlanInput,
  type DiscussionEntry,
  type PlanLine,
} from './advisorApi'
import { Elapsed } from './Elapsed'
import { Markdown } from './Markdown'
import { PlanResult, VerdictBadge } from './PlanResult'

/**
 * A plan you can challenge, edit and keep. The plan on screen is what "Save" keeps: the AI's plan, its answer
 * to your challenge, or your own version after "Recalculate". You have the last word.
 */
export function PlanWorkbench({ request, initial }: { request: BuyPlanInput; initial: BuyPlan }) {
  const [shown, setShown] = useState(initial)
  const [discussion, setDiscussion] = useState<DiscussionEntry[]>([])
  const [editing, setEditing] = useState(false)
  const [savedShown, setSavedShown] = useState<BuyPlan | null>(null)
  const save = useSavePlan()
  const month = currentMonth()
  const existing = useSavedPlan(month)

  function handleSave() {
    save.mutate(
      { plan: { request, buys: linesOf(shown), explanation: shown.explanation }, model: shown.model, verdict: shown.verdict, discussion },
      { onSuccess: () => setSavedShown(shown) },
    )
  }

  return (
    <div className="flex flex-col gap-4 border-t pt-4">
      {discussion.length > 0 && <Discussion entries={discussion} />}
      <PlanResult plan={shown} />

      {editing ? (
        <ChallengePanel
          request={request}
          shown={shown}
          discussion={discussion}
          onRecalculated={setShown}
          onAnswered={(answer, entries) => {
            setShown(answer)
            setDiscussion((d) => [...d, ...entries])
            setEditing(false)
          }}
          onClose={() => setEditing(false)}
        />
      ) : (
        <div className="flex flex-wrap items-center gap-3 border-t pt-4">
          <Button onClick={handleSave} disabled={save.isPending || savedShown === shown}>
            {savedShown === shown ? <Check className="size-4" /> : <Save className="size-4" />}
            {savedShown === shown ? `Saved as your ${monthLabel(month)} plan`
              : save.isPending ? 'Saving…' : `Save as my ${monthLabel(month)} plan`}
          </Button>
          <Button variant="outline" onClick={() => setEditing(true)}>
            <MessageSquareWarning className="size-4" />
            Challenge or edit
          </Button>
          {existing.data && savedShown !== shown && (
            <span className="text-xs text-muted-foreground">Replaces the plan you saved earlier this month.</span>
          )}
          {save.isError && <span className="text-sm text-destructive">{generalErrorOf(save.error)}</span>}
        </div>
      )}
    </div>
  )
}

type Row = { symbol: string; shares: string; reason: string | null }

/**
 * Change the shares, add or remove stocks, and write a note. "Recalculate" prices your version in Java (free);
 * "Send to AI" asks the AI to agree or to say what is wrong and propose its plan (paid).
 */
function ChallengePanel({ request, shown, discussion, onRecalculated, onAnswered, onClose }: {
  request: BuyPlanInput
  shown: BuyPlan
  discussion: DiscussionEntry[]
  onRecalculated: (plan: BuyPlan) => void
  onAnswered: (plan: BuyPlan, entries: DiscussionEntry[]) => void
  onClose: () => void
}) {
  const [rows, setRows] = useState<Row[]>(() => shown.buys.map((b) => ({ symbol: b.symbol, shares: String(Number(b.shares)), reason: b.reason })))
  const [adding, setAdding] = useState<string | null>(null)
  const [addShares, setAddShares] = useState('')
  const [note, setNote] = useState('')
  const evaluate = useEvaluatePlan()
  const challenge = useChallengePlan()
  const busy = evaluate.isPending || challenge.isPending

  const lines: PlanLine[] | null = rows.length > 0 && rows.every((r) => /^[1-9]\d*$/.test(r.shares.trim()))
    ? rows.map((r) => ({ symbol: r.symbol, shares: Number(r.shares), reason: r.reason }))
    : null
  const error = generalErrorOf(evaluate.error ?? challenge.error) ?? fieldErrorsOf(evaluate.error ?? challenge.error).buys

  function setShares(i: number, shares: string) {
    setRows((rs) => rs.map((r, j) => (j === i ? { ...r, shares } : r)))
  }

  function addRow() {
    if (!adding || !/^[1-9]\d*$/.test(addShares.trim())) return
    setRows((rs) => rs.some((r) => r.symbol === adding) ? rs : [...rs, { symbol: adding, shares: addShares.trim(), reason: null }])
    setAdding(null)
    setAddShares('')
  }

  function recalculate() {
    if (!lines) return
    evaluate.mutate({ request, buys: lines }, { onSuccess: onRecalculated })
  }

  function send() {
    if (!lines) return
    const changes = describeChanges(linesOf(shown), lines)
    const message = [changes, note.trim()].filter(Boolean).join('\n\n') || 'Please review the plan again.'
    challenge.mutate(
      { current: { request, buys: linesOf(shown), explanation: shown.explanation }, mine: { request, buys: lines }, note: message, discussion },
      {
        onSuccess: (answer) => onAnswered(answer, [
          { role: 'USER', content: message },
          { role: 'ASSISTANT', content: answer.explanation, model: answer.model, verdict: answer.verdict },
        ]),
      },
    )
  }

  return (
    <div className="flex flex-col gap-4 rounded-md border p-4">
      <p className="text-sm font-medium">Your version</p>
      <div className="flex flex-col gap-2">
        {rows.map((r, i) => (
          <div key={r.symbol} className="flex items-center gap-2">
            <span className="w-28 font-medium">{r.symbol}</span>
            <Input className="w-28" inputMode="numeric" aria-label={`Shares of ${r.symbol}`} value={r.shares}
              aria-invalid={!/^[1-9]\d*$/.test(r.shares.trim())} onChange={(e) => setShares(i, e.target.value)} />
            <span className="text-sm text-muted-foreground">shares</span>
            <Button variant="ghost" size="sm" aria-label={`Remove ${r.symbol}`}
              onClick={() => setRows((rs) => rs.filter((_, j) => j !== i))}>
              <Trash2 className="size-4" />
            </Button>
          </div>
        ))}
        {rows.length === 0 && <p className="text-sm text-muted-foreground">No stocks: add at least one.</p>}
      </div>

      <div className="flex flex-wrap items-end gap-2">
        <div className="flex min-w-64 flex-col gap-1">
          <Label htmlFor="challenge-add">Add a stock</Label>
          <StockSearch id="challenge-add" onSelect={(m) => setAdding(m.symbol)} />
        </div>
        <Input className="w-28" inputMode="numeric" placeholder="shares" aria-label="Shares to add" value={addShares}
          onChange={(e) => setAddShares(e.target.value)} />
        <Button variant="outline" onClick={addRow} disabled={!adding || !/^[1-9]\d*$/.test(addShares.trim())}>
          <Plus className="size-4" /> Add
        </Button>
      </div>

      <div className="flex flex-col gap-1">
        <Label htmlFor="challenge-note">Note to the AI</Label>
        <Textarea id="challenge-note" rows={3} value={note} maxLength={3000} onChange={(e) => setNote(e.target.value)}
          placeholder="e.g. I prefer less USD this month, and why not more Allianz?" />
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <Button onClick={send} disabled={!lines || busy}>
          <Send className="size-4" /> {challenge.isPending ? 'The AI is reviewing…' : 'Send to AI'}
        </Button>
        <Button variant="outline" onClick={recalculate} disabled={!lines || busy}>
          {evaluate.isPending ? 'Recalculating…' : 'Recalculate (no AI)'}
        </Button>
        <Button variant="ghost" onClick={onClose} disabled={busy}>
          <X className="size-4" /> Close
        </Button>
        {challenge.isPending && <span className="text-sm text-muted-foreground">Usually 1 to 3 minutes. <Elapsed /></span>}
      </div>
      <p className="text-xs text-muted-foreground">
        Recalculate shows your version's figures and limit warnings, free. Save keeps the plan shown above.
      </p>
      {error && <p className="text-sm text-destructive">{error}</p>}
    </div>
  )
}

/** "KO 31 → 10 shares; added ALV.DE (2); removed VOD.L" */
function describeChanges(before: PlanLine[], after: PlanLine[]) {
  const parts: string[] = []
  for (const a of after) {
    const b = before.find((x) => x.symbol === a.symbol)
    if (!b) parts.push(`added ${a.symbol} (${a.shares} shares)`)
    else if (b.shares !== a.shares) parts.push(`${a.symbol} ${b.shares} → ${a.shares} shares`)
  }
  for (const b of before) {
    if (!after.some((a) => a.symbol === b.symbol)) parts.push(`removed ${b.symbol}`)
  }
  return parts.length ? `My changes: ${parts.join('; ')}.` : ''
}

/** The challenge so far: your notes and the AI's answers. */
export function Discussion({ entries }: { entries: DiscussionEntry[] }) {
  return (
    <div className="flex flex-col gap-2">
      <p className="text-sm font-medium">Discussion with the AI</p>
      {entries.map((e, i) => e.role === 'USER' ? (
        <div key={i} className="ml-auto max-w-[85%] rounded-2xl rounded-br-sm bg-primary px-3 py-2 text-sm whitespace-pre-wrap text-primary-foreground">
          {e.content}
        </div>
      ) : (
        <div key={i} className="max-w-full rounded-2xl rounded-bl-sm bg-muted px-3 py-2 text-sm">
          <div className="mb-1 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
            {e.verdict && <VerdictBadge verdict={e.verdict} />}
            {e.model}
          </div>
          <Markdown>{e.content}</Markdown>
        </div>
      ))}
    </div>
  )
}
