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
import { decimal, text } from '@/lib/form'
import { todayIso } from '@/lib/format'
import { CASH_TYPES, TRANSACTION_LABELS, useCreateTransaction, type TransactionType } from './ledgerApi'

/** Deposits, withdrawals, fees and margin interest: cash movements not tied to a holding. */
export function CashDialog({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm" variant="outline">Add cash movement</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Add cash movement</DialogTitle>
          <DialogDescription>Enter a positive amount; the type decides whether cash goes up or down.</DialogDescription>
        </DialogHeader>
        <CashForm portfolioId={portfolioId} baseCurrency={baseCurrency} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function CashForm({ portfolioId, baseCurrency, onDone }: {
  portfolioId: number
  baseCurrency: string
  onDone: () => void
}) {
  const [form, setForm] = useState({
    type: 'DEPOSIT' as TransactionType,
    tradeDate: todayIso(),
    amount: '',
    currency: baseCurrency,
    note: '',
  })
  const createTransaction = useCreateTransaction(portfolioId)
  const errors = fieldErrorsOf(createTransaction.error)
  const generalError = generalErrorOf(createTransaction.error)

  function update<K extends keyof typeof form>(field: K, value: (typeof form)[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createTransaction.mutate(
      {
        type: form.type,
        tradeDate: form.tradeDate,
        amount: decimal(form.amount),
        currency: text(form.currency),
        note: text(form.note),
      },
      { onSuccess: onDone },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="type" label="Type" error={errors.type}>
          <NativeSelect id="type" value={form.type} className="w-full"
            onChange={(e) => update('type', e.target.value as TransactionType)}>
            {CASH_TYPES.map((t) => <NativeSelectOption key={t} value={t}>{TRANSACTION_LABELS[t]}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field id="tradeDate" label="Date" error={errors.tradeDate}>
          <Input id="tradeDate" type="date" value={form.tradeDate} max={todayIso()}
            aria-invalid={!!errors.tradeDate} onChange={(e) => update('tradeDate', e.target.value)} />
        </Field>
        <Field id="amount" label="Amount" error={errors.amount}>
          <Input id="amount" inputMode="decimal" value={form.amount} autoFocus placeholder="1000"
            aria-invalid={!!errors.amount} onChange={(e) => update('amount', e.target.value)} />
        </Field>
        <Field id="cashCurrency" label="Currency" error={errors.currency}>
          <Input id="cashCurrency" value={form.currency} maxLength={3} className="uppercase"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
      </div>
      <Field id="note" label="Note (optional)" error={errors.note}>
        <Input id="note" value={form.note} maxLength={500} onChange={(e) => update('note', e.target.value)} />
      </Field>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={createTransaction.isPending}>
          {createTransaction.isPending ? 'Saving…' : 'Add'}
        </Button>
      </DialogFooter>
    </form>
  )
}
