import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Badge } from '@/components/ui/badge'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatDate, formatMoney, formatQuantity, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { TRANSACTION_LABELS, useDeleteTransaction, useTransactions } from './ledgerApi'

export function TransactionsTable({ portfolioId }: { portfolioId: number }) {
  const { data: transactions, isPending, isError, error } = useTransactions(portfolioId)
  const deleteTransaction = useDeleteTransaction(portfolioId)

  if (isPending) return <p className="text-muted-foreground">Loading transactions…</p>
  if (isError) return <p className="text-destructive">Could not load transactions: {error.message}</p>
  if (transactions.length === 0) return <p className="text-muted-foreground">No transactions yet.</p>

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Date</TableHead>
          <TableHead>Type</TableHead>
          <TableHead>Details</TableHead>
          <TableHead className="text-right">Amount</TableHead>
          <TableHead />
        </TableRow>
      </TableHeader>
      <TableBody>
        {transactions.map((t) => (
          <TableRow key={t.id}>
            <TableCell className="whitespace-nowrap">{formatDate(t.tradeDate)}</TableCell>
            <TableCell>
              <Badge variant="outline">{TRANSACTION_LABELS[t.type]}</Badge>
            </TableCell>
            <TableCell>
              {t.quantity && t.price ? (
                <span>
                  <span className="font-medium">{t.symbol}</span> {formatQuantity(t.quantity)} ×{' '}
                  {formatMoney(t.price, t.currency, 4)}
                  {signOf(t.fee) > 0 && (
                    <span className="text-muted-foreground"> + fee {formatMoney(t.fee, t.currency)}</span>
                  )}
                </span>
              ) : null}
              {t.note && <div className="text-xs text-muted-foreground">{t.note}</div>}
            </TableCell>
            <TableCell className={cn('text-right tabular-nums', signOf(t.amount) < 0 && 'text-destructive')}>
              {formatMoney(t.amount, t.currency)}
            </TableCell>
            <TableCell className="text-right">
              <ConfirmDeleteButton
                title={`Delete this ${TRANSACTION_LABELS[t.type].toLowerCase()}?`}
                description="Transactions can't be edited: delete it and add it again with the right values."
                onConfirm={() => deleteTransaction.mutateAsync(t.id)}
              />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  )
}
