import { useState, type FormEvent } from 'react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { Textarea } from '@/components/ui/textarea'
import { decimal, text } from '@/lib/form'
import { currencyFor, useSaveGoal, type Goal, type PortfolioRef } from './advisorApi'

const ALL = 'all' // the select's value for "All portfolios" (a <select> value is always a string)

/**
 * Add a goal (goal = null) or edit one. A goal is for all portfolios together (the default for a new
 * goal) or for one portfolio.
 */
export function GoalsForm({ goal, portfolios, onSaved }: {
  goal: Goal | null
  portfolios: PortfolioRef[]
  onSaved?: () => void
}) {
  const portfolioId = goal?.portfolioId ?? null
  // Lazy initial state: the function runs once, when the form mounts (like ngOnInit filling a form).
  const [form, setForm] = useState(() => ({
    appliesTo: portfolioId === null ? ALL : String(portfolioId),
    objective: goal?.objective ?? '',
    targetMonthlyIncome: goal?.targetMonthlyIncome ? String(Number(goal.targetMonthlyIncome)) : '',
    currency: goal?.currency ?? currencyFor(portfolioId, portfolios),
    targetDate: goal?.targetDate ?? '',
  }))
  const save = useSaveGoal()
  const errors = fieldErrorsOf(save.error)
  const generalError = generalErrorOf(save.error)

  function update<K extends keyof typeof form>(field: K, value: (typeof form)[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  /** A goal for one portfolio is usually in that portfolio's currency: switch to it. */
  function changeAppliesTo(value: string) {
    setForm((prev) => ({
      ...prev,
      appliesTo: value,
      currency: value === ALL ? prev.currency : currencyFor(Number(value), portfolios),
    }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(
      {
        id: goal?.id,
        input: {
          portfolioId: form.appliesTo === ALL ? null : Number(form.appliesTo),
          objective: form.objective.trim(),
          targetMonthlyIncome: decimal(form.targetMonthlyIncome),
          currency: form.currency.trim(),
          targetDate: text(form.targetDate),
        },
      },
      { onSuccess: () => onSaved?.() },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <Field id="objective" label="What do you want to achieve?" error={errors.objective}>
        <Textarea id="objective" value={form.objective} maxLength={1000} rows={2} autoFocus
          placeholder="e.g. Reach 1,000 € of monthly dividends by 2035 to retire early"
          aria-invalid={!!errors.objective} onChange={(e) => update('objective', e.target.value)} />
      </Field>
      <Field id="appliesTo" label="Applies to" error={errors.portfolioId}
        hint="All portfolios: the portfolios reach it together. One portfolio: only that one counts.">
        <NativeSelect id="appliesTo" value={form.appliesTo} className="w-full"
          onChange={(e) => changeAppliesTo(e.target.value)}>
          <NativeSelectOption value={ALL}>All portfolios</NativeSelectOption>
          {portfolios.map((p) => <NativeSelectOption key={p.id} value={String(p.id)}>{p.name}</NativeSelectOption>)}
        </NativeSelect>
      </Field>
      <div className="grid gap-4 sm:grid-cols-[1fr_7rem_1fr]">
        <Field id="targetMonthlyIncome" label="Target monthly dividends (optional)" error={errors.targetMonthlyIncome}>
          <Input id="targetMonthlyIncome" inputMode="decimal" value={form.targetMonthlyIncome} placeholder="1000"
            aria-invalid={!!errors.targetMonthlyIncome} onChange={(e) => update('targetMonthlyIncome', e.target.value)} />
        </Field>
        <Field id="goalCurrency" label="Currency" error={errors.currency}>
          <Input id="goalCurrency" value={form.currency} maxLength={3} placeholder="EUR"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
        <Field id="targetDate" label="By when (optional)" error={errors.targetDate}>
          <Input id="targetDate" type="date" value={form.targetDate}
            aria-invalid={!!errors.targetDate} onChange={(e) => update('targetDate', e.target.value)} />
        </Field>
      </div>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <div className="flex justify-end">
        <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : goal ? 'Save goal' : 'Add goal'}</Button>
      </div>
    </form>
  )
}
