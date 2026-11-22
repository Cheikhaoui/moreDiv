import { useState, type FormEvent } from 'react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { formatQuantity, todayIso } from '@/lib/format'
import {
  isTrade,
  TRANSACTION_LABELS,
  useCreateTransaction,
  useHoldings,
  type TransactionInput,
  type TransactionType,
} from './ledgerApi'

const TYPES = Object.keys(TRANSACTION_LABELS) as TransactionType[]

export function AddTransactionDialog({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm">Add transaction</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Add transaction</DialogTitle>
          <DialogDescription>The cash amount is calculated by the server.</DialogDescription>
        </DialogHeader>
        <TransactionForm portfolioId={portfolioId} baseCurrency={baseCurrency} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

// Everything the user types, as strings: an <input> always gives you a string.
type FormState = {
  type: TransactionType
  tradeDate: string
  holdingId: string
  quantity: string
  price: string
  fee: string
  amount: string
  currency: string
  note: string
}

/** Trim, accept a decimal comma ("60,5"), and turn "" into undefined so the field is omitted. */
function decimal(value: string) {
  const v = value.trim().replace(',', '.')
  return v === '' ? undefined : v
}

function text(value: string) {
  const v = value.trim()
  return v === '' ? undefined : v
}

/** Build the request body with only the fields that apply to the chosen type. */
function toInput(f: FormState): TransactionInput {
  const common = { type: f.type, tradeDate: f.tradeDate, note: text(f.note) }
  return isTrade(f.type)
    ? {
        ...common,
        holdingId: f.holdingId ? Number(f.holdingId) : undefined,
        quantity: decimal(f.quantity),
        price: decimal(f.price),
        fee: decimal(f.fee),
      }
    : { ...common, amount: decimal(f.amount), currency: text(f.currency) }
}

function TransactionForm({ portfolioId, baseCurrency, onDone }: {
  portfolioId: number
  baseCurrency: string
  onDone: () => void
}) {
  // Already cached by the holdings table on the same page, so this doesn't trigger a new request.
  const { data: holdings = [] } = useHoldings(portfolioId)
  const [form, setForm] = useState<FormState>(() => ({
    type: 'BUY',
    tradeDate: todayIso(),
    holdingId: '', // '' = "the first holding", resolved below once holdings are loaded
    quantity: '',
    price: '',
    fee: '',
    amount: '',
    currency: baseCurrency,
    note: '',
  }))
  const createTransaction = useCreateTransaction(portfolioId)
  const errors = fieldErrorsOf(createTransaction.error)
  const generalError = generalErrorOf(createTransaction.error)

  function update<K extends keyof FormState>(field: K, value: FormState[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  // Derived on every render from state + query data; no extra state to keep in sync.
  const trade = isTrade(form.type)
  const holdingId = form.holdingId || (holdings[0] ? String(holdings[0].id) : '')
  const selected = holdings.find((h) => String(h.id) === holdingId)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createTransaction.mutate(toInput({ ...form, holdingId }), { onSuccess: onDone })
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="type" label="Type" error={errors.type}>
          <NativeSelect id="type" value={form.type} className="w-full"
            onChange={(e) => update('type', e.target.value as TransactionType)}>
            {TYPES.map((t) => <NativeSelectOption key={t} value={t}>{TRANSACTION_LABELS[t]}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field id="tradeDate" label="Date" error={errors.tradeDate}>
          <Input id="tradeDate" type="date" value={form.tradeDate} max={todayIso()}
            aria-invalid={!!errors.tradeDate} onChange={(e) => update('tradeDate', e.target.value)} />
        </Field>
      </div>

      {/* Conditional rendering: only the fields for the chosen type exist in the DOM.
          Values typed into hidden fields stay in state but toInput() leaves them out. */}
      {trade ? (
        <>
          {/* <>...</> is a Fragment: groups elements without adding a wrapper <div> (Angular: <ng-container>). */}
          {holdings.length === 0 ? (
            <p className="text-sm text-muted-foreground">Add a holding first, then record its buys and sells.</p>
          ) : (
            <Field id="holdingId" label="Holding" error={errors.holdingId}>
              <NativeSelect id="holdingId" value={holdingId} className="w-full"
                onChange={(e) => update('holdingId', e.target.value)}>
                {holdings.map((h) => (
                  <NativeSelectOption key={h.id} value={String(h.id)}>
                    {h.symbol}{h.exchange ? ` (${h.exchange})` : ''} · {h.currency}
                  </NativeSelectOption>
                ))}
              </NativeSelect>
              {selected && form.type === 'SELL' && (
                <p className="text-xs text-muted-foreground">You hold {formatQuantity(selected.quantity)} today.</p>
              )}
            </Field>
          )}
          <div className="grid grid-cols-3 gap-4">
            <Field id="quantity" label="Quantity" error={errors.quantity}>
              <Input id="quantity" inputMode="decimal" value={form.quantity} placeholder="10"
                aria-invalid={!!errors.quantity} onChange={(e) => update('quantity', e.target.value)} />
            </Field>
            <Field id="price" label={`Price${selected ? ` (${selected.currency})` : ''}`} error={errors.price}>
              <Input id="price" inputMode="decimal" value={form.price} placeholder="60.50"
                aria-invalid={!!errors.price} onChange={(e) => update('price', e.target.value)} />
            </Field>
            <Field id="fee" label="Fee" error={errors.fee}>
              <Input id="fee" inputMode="decimal" value={form.fee} placeholder="0"
                aria-invalid={!!errors.fee} onChange={(e) => update('fee', e.target.value)} />
            </Field>
          </div>
        </>
      ) : (
        <div className="grid grid-cols-3 gap-4">
          <div className="col-span-2">
            <Field id="amount" label="Amount" error={errors.amount}>
              <Input id="amount" inputMode="decimal" value={form.amount} placeholder="1000"
                aria-invalid={!!errors.amount} onChange={(e) => update('amount', e.target.value)} />
            </Field>
          </div>
          <Field id="txCurrency" label="Currency" error={errors.currency}>
            <Input id="txCurrency" value={form.currency} maxLength={3} className="uppercase"
              aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
          </Field>
        </div>
      )}

      <Field id="note" label="Note (optional)" error={errors.note}>
        <Input id="note" value={form.note} maxLength={500} onChange={(e) => update('note', e.target.value)} />
      </Field>

      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={createTransaction.isPending || (trade && holdings.length === 0)}>
          {createTransaction.isPending ? 'Saving…' : 'Add transaction'}
        </Button>
      </DialogFooter>
    </form>
  )
}
