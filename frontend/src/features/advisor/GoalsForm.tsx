import { useState, type FormEvent } from 'react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { Textarea } from '@/components/ui/textarea'
import { decimal, text } from '@/lib/form'
import { useSaveGoal, type Goal, type RiskTolerance } from './advisorApi'

const RISK: { value: RiskTolerance; label: string }[] = [
  { value: 'LOW', label: 'Low: protect capital, steady income' },
  { value: 'MEDIUM', label: 'Medium: some ups and downs for growth' },
  { value: 'HIGH', label: 'High: large swings are fine' },
]

/** Add a goal (goal = null) or edit one. The assistant reads all goals before every answer. */
export function GoalsForm({ portfolioId, baseCurrency, goal, onSaved }: {
  portfolioId: number
  baseCurrency: string
  goal: Goal | null
  onSaved?: () => void
}) {
  // Lazy initial state: the function runs once, when the form mounts (like ngOnInit filling a form).
  const [form, setForm] = useState(() => ({
    objective: goal?.objective ?? '',
    targetMonthlyIncome: goal?.targetMonthlyIncome ? String(Number(goal.targetMonthlyIncome)) : '',
    targetDate: goal?.targetDate ?? '',
    monthlyContribution: goal?.monthlyContribution ? String(Number(goal.monthlyContribution)) : '',
    riskTolerance: goal?.riskTolerance ?? ('MEDIUM' as RiskTolerance),
    maxLoanToValuePercent: goal?.maxLoanToValuePercent ? String(Number(goal.maxLoanToValuePercent)) : '',
    preferences: goal?.preferences ?? '',
  }))
  const save = useSaveGoal(portfolioId)
  const errors = fieldErrorsOf(save.error)
  const generalError = generalErrorOf(save.error)

  function update<K extends keyof typeof form>(field: K, value: (typeof form)[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(
      { id: goal?.id, input: {
        objective: form.objective.trim(),
        targetMonthlyIncome: decimal(form.targetMonthlyIncome),
        targetDate: text(form.targetDate),
        monthlyContribution: decimal(form.monthlyContribution),
        riskTolerance: form.riskTolerance,
        maxLoanToValuePercent: decimal(form.maxLoanToValuePercent),
        preferences: text(form.preferences),
      } },
      { onSuccess: () => onSaved?.() },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <Field id="objective" label="What do you want to achieve?" error={errors.objective}>
        <Textarea id="objective" value={form.objective} maxLength={1000} rows={2} autoFocus
          placeholder="e.g. Build a dividend income of 1,000 € per month by 2035 to retire early"
          aria-invalid={!!errors.objective} onChange={(e) => update('objective', e.target.value)} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="targetMonthlyIncome" label={`Target monthly dividends (${baseCurrency}, optional)`}
          error={errors.targetMonthlyIncome}>
          <Input id="targetMonthlyIncome" inputMode="decimal" value={form.targetMonthlyIncome} placeholder="1000"
            aria-invalid={!!errors.targetMonthlyIncome} onChange={(e) => update('targetMonthlyIncome', e.target.value)} />
        </Field>
        <Field id="targetDate" label="By when (optional)" error={errors.targetDate}>
          <Input id="targetDate" type="date" value={form.targetDate}
            aria-invalid={!!errors.targetDate} onChange={(e) => update('targetDate', e.target.value)} />
        </Field>
        <Field id="monthlyContribution" label={`New money each month (${baseCurrency}, optional)`}
          error={errors.monthlyContribution}>
          <Input id="monthlyContribution" inputMode="decimal" value={form.monthlyContribution} placeholder="500"
            aria-invalid={!!errors.monthlyContribution} onChange={(e) => update('monthlyContribution', e.target.value)} />
        </Field>
        <Field id="maxLtv" label="Maximum loan-to-value % (optional)" error={errors.maxLoanToValuePercent}
          hint="The most you want to borrow against the portfolio, e.g. 20.">
          <Input id="maxLtv" inputMode="decimal" value={form.maxLoanToValuePercent} placeholder="20"
            aria-invalid={!!errors.maxLoanToValuePercent} onChange={(e) => update('maxLoanToValuePercent', e.target.value)} />
        </Field>
      </div>
      <Field id="risk" label="Risk tolerance" error={errors.riskTolerance}>
        <NativeSelect id="risk" value={form.riskTolerance} className="w-full"
          onChange={(e) => update('riskTolerance', e.target.value as RiskTolerance)}>
          {RISK.map((r) => <NativeSelectOption key={r.value} value={r.value}>{r.label}</NativeSelectOption>)}
        </NativeSelect>
      </Field>
      <Field id="preferences" label="Preferences (optional)" error={errors.preferences}>
        <Textarea id="preferences" value={form.preferences} maxLength={2000} rows={2}
          placeholder="e.g. Prefer European and US companies, no tobacco, I hold the account in Belgium"
          onChange={(e) => update('preferences', e.target.value)} />
      </Field>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <div className="flex justify-end">
        <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : goal ? 'Save goal' : 'Add goal'}</Button>
      </div>
    </form>
  )
}
