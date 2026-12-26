import { useState, type FormEvent } from 'react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Field } from '@/components/common/Field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { Textarea } from '@/components/ui/textarea'
import { decimal, text } from '@/lib/form'
import { useSaveProfile, type Profile, type RiskTolerance } from './advisorApi'

const RISK: { value: RiskTolerance; label: string }[] = [
  { value: 'LOW', label: 'Low: protect capital, steady income' },
  { value: 'MEDIUM', label: 'Medium: some ups and downs for growth' },
  { value: 'HIGH', label: 'High: large swings are fine' },
]

/** How the user invests, for all portfolios. The assistant reads it before every answer. */
export function ProfileForm({ profile, defaultCurrency, onSaved }: {
  profile: Profile | null
  defaultCurrency: string
  onSaved?: () => void
}) {
  const [form, setForm] = useState(() => ({
    riskTolerance: profile?.riskTolerance ?? ('MEDIUM' as RiskTolerance),
    maxLoanToValuePercent: profile?.maxLoanToValuePercent ? String(Number(profile.maxLoanToValuePercent)) : '',
    monthlyContribution: profile?.monthlyContribution ? String(Number(profile.monthlyContribution)) : '',
    currency: profile?.currency ?? defaultCurrency,
    preferences: profile?.preferences ?? '',
  }))
  const save = useSaveProfile()
  const errors = fieldErrorsOf(save.error)
  const generalError = generalErrorOf(save.error)

  function update<K extends keyof typeof form>(field: K, value: (typeof form)[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(
      {
        riskTolerance: form.riskTolerance,
        maxLoanToValuePercent: decimal(form.maxLoanToValuePercent),
        monthlyContribution: decimal(form.monthlyContribution),
        currency: form.currency.trim(),
        preferences: text(form.preferences),
      },
      { onSuccess: () => onSaved?.() },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <Field id="risk" label="Risk tolerance" error={errors.riskTolerance}>
        <NativeSelect id="risk" value={form.riskTolerance} className="w-full"
          onChange={(e) => update('riskTolerance', e.target.value as RiskTolerance)}>
          {RISK.map((r) => <NativeSelectOption key={r.value} value={r.value}>{r.label}</NativeSelectOption>)}
        </NativeSelect>
      </Field>
      <div className="grid gap-4 sm:grid-cols-[1fr_7rem]">
        <Field id="monthlyContribution" label="New money each month, all portfolios (optional)"
          error={errors.monthlyContribution}>
          <Input id="monthlyContribution" inputMode="decimal" value={form.monthlyContribution} placeholder="500"
            aria-invalid={!!errors.monthlyContribution} onChange={(e) => update('monthlyContribution', e.target.value)} />
        </Field>
        <Field id="profileCurrency" label="Currency" error={errors.currency}>
          <Input id="profileCurrency" value={form.currency} maxLength={3} placeholder="EUR"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
      </div>
      <Field id="maxLtv" label="Maximum loan-to-value % (optional)" error={errors.maxLoanToValuePercent}
        hint="The most you want to borrow against any portfolio, e.g. 20.">
        <Input id="maxLtv" inputMode="decimal" value={form.maxLoanToValuePercent} placeholder="20"
          aria-invalid={!!errors.maxLoanToValuePercent} onChange={(e) => update('maxLoanToValuePercent', e.target.value)} />
      </Field>
      <Field id="preferences" label="Preferences (optional)" error={errors.preferences}>
        <Textarea id="preferences" value={form.preferences} maxLength={2000} rows={2}
          placeholder="e.g. Prefer European and US companies, no tobacco, I hold the accounts in Belgium"
          onChange={(e) => update('preferences', e.target.value)} />
      </Field>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <div className="flex justify-end">
        <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Save profile'}</Button>
      </div>
    </form>
  )
}
