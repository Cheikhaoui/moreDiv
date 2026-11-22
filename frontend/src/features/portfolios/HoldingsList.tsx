import { Fragment, useState } from 'react'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatMoney, formatQuantity, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useDeleteHolding, useHoldings, useTransactions } from './ledgerApi'
import { TradeDialog } from './TradeDialog'
import { TransactionList } from './TransactionList'

const COLUMNS = 6

export function HoldingsList({ portfolioId }: { portfolioId: number }) {
  const { data: holdings, isPending, isError, error } = useHoldings(portfolioId)
  const { data: transactions = [] } = useTransactions(portfolioId)
  const deleteHolding = useDeleteHolding(portfolioId)

  // Which holdings are expanded. State must be replaced, not mutated: copy the Set, change the copy,
  // and hand the copy to React. Mutating the old Set in place would not trigger a re-render.
  const [expanded, setExpanded] = useState<ReadonlySet<number>>(new Set())
  function toggle(id: number) {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  if (isPending) return <p className="text-muted-foreground">Loading holdings…</p>
  if (isError) return <p className="text-destructive">Could not load holdings: {error.message}</p>
  if (holdings.length === 0) return <p className="text-muted-foreground">No holdings yet. Add your first stock.</p>

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Symbol</TableHead>
          <TableHead className="text-right">Shares</TableHead>
          <TableHead className="text-right">Avg cost</TableHead>
          <TableHead className="text-right">Cost basis</TableHead>
          <TableHead className="text-right">Realized</TableHead>
          <TableHead />
        </TableRow>
      </TableHeader>
      <TableBody>
        {holdings.map((h) => {
          const closed = signOf(h.quantity) === 0
          const isOpen = expanded.has(h.id)
          // Each holding renders two rows. A Fragment groups them; the `key` goes on the Fragment.
          return (
            <Fragment key={h.id}>
              <TableRow className={cn(closed && 'text-muted-foreground')}>
                <TableCell>
                  <button
                    type="button"
                    onClick={() => toggle(h.id)}
                    aria-expanded={isOpen}
                    className="flex items-start gap-1 text-left"
                  >
                    {isOpen ? <ChevronDown className="mt-0.5 size-4" /> : <ChevronRight className="mt-0.5 size-4" />}
                    <span>
                      <span className="font-medium">
                        {h.symbol}
                        {h.exchange && <span className="ml-1 text-xs text-muted-foreground">{h.exchange}</span>}
                      </span>
                      <span className="block text-xs text-muted-foreground">
                        {[h.name, h.assetType, closed && 'closed'].filter(Boolean).join(' · ')}
                      </span>
                    </span>
                  </button>
                </TableCell>
                <TableCell className="text-right tabular-nums">{formatQuantity(h.quantity)}</TableCell>
                <TableCell className="text-right tabular-nums">{closed ? '—' : formatMoney(h.averageCost, h.currency, 4)}</TableCell>
                <TableCell className="text-right tabular-nums">{closed ? '—' : formatMoney(h.costBasis, h.currency)}</TableCell>
                <TableCell className={cn('text-right tabular-nums', signOf(h.realizedGain) < 0 && 'text-destructive')}>
                  {formatMoney(h.realizedGain, h.currency)}
                </TableCell>
                <TableCell className="text-right">
                  <ConfirmDeleteButton
                    title={`Delete ${h.symbol}?`}
                    description="This also deletes all of its buy and sell transactions, which changes your cash balance."
                    onConfirm={() => deleteHolding.mutateAsync(h.id)}
                  />
                </TableCell>
              </TableRow>
              {isOpen && (
                <TableRow className="hover:bg-transparent">
                  <TableCell colSpan={COLUMNS} className="bg-muted/40 whitespace-normal">
                    <div className="flex flex-col gap-3 py-2 pl-5">
                      <div className="flex gap-2">
                        <TradeDialog portfolioId={portfolioId} holding={h} side="BUY" />
                        <TradeDialog portfolioId={portfolioId} holding={h} side="SELL" />
                      </div>
                      <TransactionList
                        portfolioId={portfolioId}
                        transactions={transactions.filter((t) => t.holdingId === h.id)}
                        emptyText="No buys or sells yet."
                      />
                    </div>
                  </TableCell>
                </TableRow>
              )}
            </Fragment>
          )
        })}
      </TableBody>
    </Table>
  )
}
