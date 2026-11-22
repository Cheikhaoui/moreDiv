import { useState } from 'react'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { formatDate, formatMoney, formatNumber } from '@/lib/format'
import { useDeleteMarginEntry, useMargin } from './marginApi'
import { MarginRisk } from './MarginRisk'

export function MarginSummary({ portfolioId }: { portfolioId: number }) {
  const { data, isPending, isError, error } = useMargin(portfolioId)
  const deleteEntry = useDeleteMarginEntry(portfolioId)
  const [showHistory, setShowHistory] = useState(false)

  if (isPending) return <p className="text-muted-foreground">Loading margin…</p>
  if (isError) return <p className="text-destructive">Could not load margin: {error.message}</p>

  const { current, history } = data
  if (!current) {
    return <p className="text-muted-foreground">No margin loan recorded yet. Use “Change loan” → Borrow more to add it.</p>
  }

  return (
    <div className="flex flex-col gap-4">
      <div>
        <div className="text-2xl font-semibold tabular-nums">{formatMoney(current.amount, current.currency)}</div>
        <div className="text-sm text-muted-foreground">
          {formatNumber(current.annualRate, 4)} % a year · ≈ {formatMoney(current.estimatedAnnualInterest, current.currency)}{' '}
          interest per year · as of {formatDate(current.asOf)}
        </div>
      </div>

      <div className="rounded-lg border p-4">
        <MarginRisk portfolioId={portfolioId} />
      </div>

      <button
        type="button"
        onClick={() => setShowHistory((s) => !s)}
        aria-expanded={showHistory}
        className="flex items-center gap-1 self-start text-sm text-muted-foreground hover:text-foreground"
      >
        {showHistory ? <ChevronDown className="size-4" /> : <ChevronRight className="size-4" />}
        History ({history.length})
      </button>

      {showHistory && (
        <ul className="divide-y text-sm">
          {history.map((m) => (
            <li key={m.id} className="flex items-center gap-3 py-2">
              <span className="w-28 shrink-0 text-muted-foreground">{formatDate(m.asOf)}</span>
              <span className="flex-1 tabular-nums">
                {formatMoney(m.amount, m.currency)}{' '}
                <span className="text-muted-foreground">at {formatNumber(m.annualRate, 4)} %</span>
                {m.note && <span className="text-muted-foreground"> · {m.note}</span>}
              </span>
              <ConfirmDeleteButton
                title={`Delete the entry of ${formatDate(m.asOf)}?`}
                description="Only this history entry is removed."
                onConfirm={() => deleteEntry.mutateAsync(m.id)}
              />
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
