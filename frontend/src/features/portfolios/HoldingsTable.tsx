import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatMoney, formatQuantity, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useDeleteHolding, useHoldings } from './ledgerApi'

export function HoldingsTable({ portfolioId }: { portfolioId: number }) {
  const { data: holdings, isPending, isError, error } = useHoldings(portfolioId)
  const deleteHolding = useDeleteHolding(portfolioId)

  if (isPending) return <p className="text-muted-foreground">Loading holdings…</p>
  if (isError) return <p className="text-destructive">Could not load holdings: {error.message}</p>
  if (holdings.length === 0) return <p className="text-muted-foreground">No holdings yet.</p>

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Symbol</TableHead>
          <TableHead className="text-right">Quantity</TableHead>
          <TableHead className="text-right">Avg cost</TableHead>
          <TableHead className="text-right">Cost basis</TableHead>
          <TableHead className="text-right">Realized</TableHead>
          <TableHead />
        </TableRow>
      </TableHeader>
      <TableBody>
        {holdings.map((h) => {
          const closed = signOf(h.quantity) === 0
          return (
            <TableRow key={h.id} className={cn(closed && 'text-muted-foreground')}>
              <TableCell>
                <div className="font-medium">
                  {h.symbol}
                  {h.exchange && <span className="ml-1 text-xs text-muted-foreground">{h.exchange}</span>}
                </div>
                <div className="text-xs text-muted-foreground">
                  {[h.name, h.assetType, closed && 'closed'].filter(Boolean).join(' · ')}
                </div>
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
          )
        })}
      </TableBody>
    </Table>
  )
}
