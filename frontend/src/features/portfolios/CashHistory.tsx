import { useState } from 'react'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { isTrade, useTransactions } from './ledgerApi'
import { TransactionList } from './TransactionList'

/** Collapsed by default: the deposits, withdrawals, fees and interest behind the cash balances. */
export function CashHistory({ portfolioId }: { portfolioId: number }) {
  const [open, setOpen] = useState(false)
  const { data: transactions = [] } = useTransactions(portfolioId)
  const cashMovements = transactions.filter((t) => !isTrade(t.type))

  return (
    <div className="flex flex-col gap-2">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        className="flex items-center gap-1 self-start text-sm text-muted-foreground hover:text-foreground"
      >
        {open ? <ChevronDown className="size-4" /> : <ChevronRight className="size-4" />}
        Cash history ({cashMovements.length})
      </button>
      {open && (
        <TransactionList portfolioId={portfolioId} transactions={cashMovements} emptyText="No cash movements yet." />
      )}
    </div>
  )
}
