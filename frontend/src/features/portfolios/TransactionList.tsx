import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Badge } from '@/components/ui/badge'
import { formatDate, formatMoney, formatQuantity, signOf } from '@/lib/format'
import { cn } from '@/lib/utils'
import { TRANSACTION_LABELS, useDeleteTransaction, type Transaction } from './ledgerApi'

// A presentational list: the parent decides *which* transactions (one holding's trades, or cash
// movements) and passes them in as a prop. Only deleting is handled here.
export function TransactionList({ portfolioId, transactions, emptyText }: {
  portfolioId: number
  transactions: Transaction[]
  emptyText: string
}) {
  const deleteTransaction = useDeleteTransaction(portfolioId)

  if (transactions.length === 0) return <p className="text-sm text-muted-foreground">{emptyText}</p>

  return (
    <ul className="divide-y text-sm">
      {transactions.map((t) => (
        <li key={t.id} className="flex items-center gap-3 py-2">
          <span className="w-28 shrink-0 text-muted-foreground">{formatDate(t.tradeDate)}</span>
          <Badge variant="outline" className="shrink-0">{TRANSACTION_LABELS[t.type]}</Badge>
          <span className="min-w-0 flex-1 truncate">
            {t.quantity && t.price && (
              <>
                {formatQuantity(t.quantity)} × {formatMoney(t.price, t.currency, 4)}
                {signOf(t.fee) > 0 && <span className="text-muted-foreground"> + fee {formatMoney(t.fee, t.currency)}</span>}
              </>
            )}
            {t.note && <span className="text-muted-foreground"> {t.note}</span>}
          </span>
          <span className={cn('shrink-0 tabular-nums', signOf(t.amount) < 0 && 'text-destructive')}>
            {formatMoney(t.amount, t.currency)}
          </span>
          <ConfirmDeleteButton
            title={`Delete this ${TRANSACTION_LABELS[t.type].toLowerCase()}?`}
            description="Transactions can't be edited: delete it and add it again with the right values."
            onConfirm={() => deleteTransaction.mutateAsync(t.id)}
          />
        </li>
      ))}
    </ul>
  )
}
