import { Fragment, useState } from 'react'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Table, TableBody, TableCaption, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatMoney, formatQuantity, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useDeleteHolding, useHoldingValuations, useHoldings, useTransactions } from './ledgerApi'
import { EditHoldingDialog } from './EditHoldingDialog'
import { TradeDialog } from './TradeDialog'
import { TransactionList } from './TransactionList'
import { DividendList } from './DividendList'
import { DividendsCell, PriceCell, TotalCell, ValueCell } from './ValueCell'

const COLUMNS = 8 // symbol, shares, cost, price, value, dividends, value + dividends, delete

export function HoldingsList({ portfolioId }: { portfolioId: number }) {
  const { data: holdings, isPending, isError, error } = useHoldings(portfolioId)
  const { data: transactions = [] } = useTransactions(portfolioId)
  const valuations = useHoldingValuations(portfolioId)
  // Look-up by holding id, rebuilt each render from the query data (no extra state to sync).
  const valuationById = new Map((valuations.data ?? []).map((v) => [v.holdingId, v]))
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
          <TableHead className="text-right">Cost</TableHead>
          <TableHead className="text-right">Price</TableHead>
          <TableHead className="text-right">Value</TableHead>
          <TableHead className="text-right">Dividends</TableHead>
          <TableHead className="text-right">Value + div.</TableHead>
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
                <TableCell className="text-right">
                  {closed ? '—' : (
                    <div>
                      <div className="tabular-nums">{formatMoney(h.costBasis, h.currency)}</div>
                      <div className="text-xs text-muted-foreground tabular-nums">
                        avg {formatMoney(h.averageCost, h.currency, 4)}
                      </div>
                    </div>
                  )}
                </TableCell>
                <TableCell className="text-right">
                  {closed ? '—' : (
                    <PriceCell valuation={valuationById.get(h.id)} currency={h.currency} loading={valuations.isPending} />
                  )}
                </TableCell>
                <TableCell className="text-right">
                  {closed ? '—' : (
                    <ValueCell valuation={valuationById.get(h.id)} currency={h.currency} loading={valuations.isPending} />
                  )}
                </TableCell>
                <TableCell className="text-right">
                  {closed ? '—' : (
                    <DividendsCell valuation={valuationById.get(h.id)} currency={h.currency} loading={valuations.isPending} />
                  )}
                </TableCell>
                <TableCell className="text-right">
                  {closed ? '—' : (
                    <TotalCell valuation={valuationById.get(h.id)} currency={h.currency} loading={valuations.isPending} />
                  )}
                </TableCell>
                <TableCell className="text-right">
                  <ConfirmDeleteButton
                    title={`Delete ${h.symbol}?`}
                    description="This also deletes all of its buy and sell transactions. It cannot be undone."
                    onConfirm={() => deleteHolding.mutateAsync(h.id)}
                  />
                </TableCell>
              </TableRow>
              {isOpen && (
                <TableRow className="hover:bg-transparent">
                  <TableCell colSpan={COLUMNS} className="bg-muted/40 whitespace-normal">
                    <div className="flex flex-col gap-3 py-2 pl-5">
                      <div className="flex flex-wrap items-center gap-2">
                        <TradeDialog portfolioId={portfolioId} holding={h} side="BUY" />
                        <TradeDialog portfolioId={portfolioId} holding={h} side="SELL" />
                        <EditHoldingDialog portfolioId={portfolioId} holding={h} />
                        <span
                          className={cn(
                            'ml-auto text-sm',
                            signOf(h.realizedGain) < 0 ? 'text-destructive' : 'text-muted-foreground',
                          )}
                        >
                          Realized from sales: {formatMoney(h.realizedGain, h.currency)}
                        </span>
                      </div>
                      {valuationById.get(h.id)?.message && (
                        <p className="text-sm text-amber-600 dark:text-amber-400">{valuationById.get(h.id)?.message}</p>
                      )}
                      <TransactionList
                        portfolioId={portfolioId}
                        transactions={transactions.filter((t) => t.holdingId === h.id)}
                        emptyText="No buys or sells yet."
                      />
                      {(valuationById.get(h.id)?.dividends.length ?? 0) > 0 && (
                        <DividendList payments={valuationById.get(h.id)!.dividends} currency={h.currency} />
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              )}
            </Fragment>
          )
        })}
      </TableBody>
      <TableCaption className="text-left">
        <strong>Cost</strong>: what you paid for the shares you still hold, fees included (avg = per share).{' '}
        <strong>Value</strong>: shares × current price, with the gain or loss if you sold today.{' '}
        <strong>Dividends</strong>: gross dividends (before tax) for the shares you held on each ex-dividend date;
        payment usually follows a few weeks later.{' '}
        <strong>Value + div.</strong>: value plus dividends, with the total return (gain + dividends) underneath.{' '}
        Gains from shares already sold are under each holding. Prices from Yahoo Finance, may be delayed.
      </TableCaption>
    </Table>
  )
}
