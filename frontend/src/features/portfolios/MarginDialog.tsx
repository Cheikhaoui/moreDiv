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
import { decimal, text } from '@/lib/form'
import { todayIso } from '@/lib/format'
import { useMargin, useRecordMargin } from './marginApi'

export function MarginDialog({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm">Update margin loan</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Update margin loan</DialogTitle>
          <DialogDescription>
            Copy the loan and interest rate from your broker. Saving again on the same date replaces that day's entry.
          </DialogDescription>
        </DialogHeader>
        <MarginForm portfolioId={portfolioId} baseCurrency={baseCurrency} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function MarginForm({ portfolioId, baseCurrency, onDone }: {
  portfolioId: number
  baseCurrency: string
  onDone: () => void
}) {
  // Start from the current entry (already in the cache from the section), so usually only the amount changes.
  const { data } = useMargin(portfolioId)
  const current = data?.current
  const [form, setForm] = useState(() => ({
    asOf: todayIso(),
    amount: current?.amount ?? '',
    currency: current?.currency ?? baseCurrency,
    annualRate: current?.annualRate ?? '',
    note: '',
  }))
  const recordMargin = useRecordMargin(portfolioId)
  const errors = fieldErrorsOf(recordMargin.error)
  const generalError = generalErrorOf(recordMargin.error)

  function update<K extends keyof typeof form>(field: K, value: string) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    recordMargin.mutate(
      {
        asOf: form.asOf,
        amount: decimal(form.amount),
        currency: form.currency,
        annualRate: decimal(form.annualRate),
        note: text(form.note),
      },
      { onSuccess: onDone },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="amount" label="Loan amount" error={errors.amount}>
          <Input id="amount" inputMode="decimal" value={form.amount} autoFocus placeholder="10000"
            aria-invalid={!!errors.amount} onChange={(e) => update('amount', e.target.value)} />
        </Field>
        <Field id="marginCurrency" label="Currency" error={errors.currency}>
          <Input id="marginCurrency" value={form.currency} maxLength={3} className="uppercase"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
        <Field id="annualRate" label="Interest rate (% per year)" error={errors.annualRate}>
          <Input id="annualRate" inputMode="decimal" value={form.annualRate} placeholder="5.83"
            aria-invalid={!!errors.annualRate} onChange={(e) => update('annualRate', e.target.value)} />
        </Field>
        <Field id="asOf" label="As of" error={errors.asOf}>
          <Input id="asOf" type="date" value={form.asOf} max={todayIso()}
            aria-invalid={!!errors.asOf} onChange={(e) => update('asOf', e.target.value)} />
        </Field>
      </div>
      <Field id="note" label="Note (optional)" error={errors.note}>
        <Input id="note" value={form.note} maxLength={500} onChange={(e) => update('note', e.target.value)} />
      </Field>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={recordMargin.isPending}>
          {recordMargin.isPending ? 'Saving…' : 'Save'}
        </Button>
      </DialogFooter>
    </form>
  )
}
