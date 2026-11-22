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
import { cn } from '@/lib/utils'
import { formatMoney, formatNumber, todayIso } from '@/lib/format'
import { useChangeMargin, useMargin, useRecordMargin, type MarginEntry } from './marginApi'

type Mode = 'BORROW' | 'REPAY' | 'SET'

const MODES: { value: Mode; label: string; description: string }[] = [
  { value: 'BORROW', label: 'Borrow more', description: 'The amount is added to your current loan.' },
  { value: 'REPAY', label: 'Repay', description: 'The amount is subtracted from your current loan.' },
  {
    value: 'SET',
    label: 'Set balance',
    description: "Copy the loan from your broker's statement. Saving again on the same date replaces that day's entry.",
  },
]

export function MarginDialog({ portfolioId, baseCurrency }: { portfolioId: number; baseCurrency: string }) {
  const [open, setOpen] = useState(false)
  const [mode, setMode] = useState<Mode>('BORROW')
  const { data } = useMargin(portfolioId)
  const current = data?.current ?? null

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (next) setMode('BORROW')
      }}
    >
      <DialogTrigger asChild>
        <Button size="sm">Change loan</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Change margin loan</DialogTitle>
          <DialogDescription>{MODES.find((m) => m.value === mode)!.description}</DialogDescription>
        </DialogHeader>

        <div role="radiogroup" aria-label="Kind of change" className="grid grid-cols-3 gap-1 rounded-md bg-muted p-1">
          {MODES.map((m) => (
            <button
              key={m.value}
              type="button"
              role="radio"
              aria-checked={mode === m.value}
              onClick={() => setMode(m.value)}
              className={cn(
                'rounded px-2 py-1.5 text-sm font-medium text-muted-foreground transition-colors',
                mode === m.value && 'bg-background text-foreground shadow-sm',
              )}
            >
              {m.label}
            </button>
          ))}
        </div>

        {current && (
          <p className="text-sm text-muted-foreground">
            Current loan: <span className="font-medium text-foreground">{formatMoney(current.amount, current.currency)}</span>{' '}
            at {formatNumber(current.annualRate, 4)} %
          </p>
        )}

        {/* `key` gives each mode its own fresh form: when the key changes React throws the old component
            (and its state, including a failed mutation's errors) away and mounts a new one. */}
        {mode === 'SET' ? (
          <SetBalanceForm key="SET" portfolioId={portfolioId} baseCurrency={baseCurrency} current={current}
            onDone={() => setOpen(false)} />
        ) : (
          <ChangeForm key={mode} portfolioId={portfolioId} type={mode} current={current} onDone={() => setOpen(false)} />
        )}
      </DialogContent>
    </Dialog>
  )
}

/** Borrow or repay: only the amount is entered; the server computes the new balance. */
function ChangeForm({ portfolioId, type, current, onDone }: {
  portfolioId: number
  type: 'BORROW' | 'REPAY'
  current: MarginEntry | null
  onDone: () => void
}) {
  const [form, setForm] = useState({ asOf: todayIso(), amount: '', annualRate: '', note: '' })
  const change = useChangeMargin(portfolioId)
  const errors = fieldErrorsOf(change.error)
  const generalError = generalErrorOf(change.error)

  function update<K extends keyof typeof form>(field: K, value: string) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    change.mutate(
      {
        asOf: form.asOf,
        type,
        amount: decimal(form.amount),
        annualRate: decimal(form.annualRate),
        note: text(form.note),
      },
      { onSuccess: onDone },
    )
  }

  if (type === 'REPAY' && !current) {
    return <p className="text-sm text-muted-foreground">There is no loan to repay yet.</p>
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="changeAmount" label={type === 'BORROW' ? 'Amount borrowed' : 'Amount repaid'} error={errors.amount}
          hint={current ? `In ${current.currency}` : undefined}>
          <Input id="changeAmount" inputMode="decimal" value={form.amount} autoFocus placeholder="1000"
            aria-invalid={!!errors.amount} onChange={(e) => update('amount', e.target.value)} />
        </Field>
        <Field id="changeAsOf" label="Date" error={errors.asOf}>
          <Input id="changeAsOf" type="date" value={form.asOf} max={todayIso()}
            aria-invalid={!!errors.asOf} onChange={(e) => update('asOf', e.target.value)} />
        </Field>
        <Field id="changeRate" label={current ? 'New rate (optional)' : 'Interest rate (% per year)'}
          error={errors.annualRate} hint={current ? `Empty keeps ${formatNumber(current.annualRate, 4)} %` : undefined}>
          <Input id="changeRate" inputMode="decimal" value={form.annualRate} placeholder={current ? '' : '5.83'}
            aria-invalid={!!errors.annualRate} onChange={(e) => update('annualRate', e.target.value)} />
        </Field>
        <Field id="changeNote" label="Note (optional)" error={errors.note}>
          <Input id="changeNote" value={form.note} maxLength={500} onChange={(e) => update('note', e.target.value)} />
        </Field>
      </div>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={change.isPending}>
          {change.isPending ? 'Saving…' : type === 'BORROW' ? 'Borrow' : 'Repay'}
        </Button>
      </DialogFooter>
    </form>
  )
}

/** Overwrite the balance with the broker's figure (also corrects drift from interest and fees). */
function SetBalanceForm({ portfolioId, baseCurrency, current, onDone }: {
  portfolioId: number
  baseCurrency: string
  current: MarginEntry | null
  onDone: () => void
}) {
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
