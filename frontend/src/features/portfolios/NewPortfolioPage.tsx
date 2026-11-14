import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { ApiError } from '@/api/client'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { useCreatePortfolio, type PortfolioInput } from './api'

const EMPTY: PortfolioInput = { name: '', broker: '', baseCurrency: 'EUR', marginEnabled: false }

export function NewPortfolioPage() {
  // useState = a piece of component state (Angular: a signal). Calling setForm re-renders the component.
  // "Controlled inputs": each input shows `form.x` and writes back through setForm, so state is the single
  // source of truth (no FormGroup needed for a form this size).
  const [form, setForm] = useState<PortfolioInput>(EMPTY)
  const createPortfolio = useCreatePortfolio()
  const navigate = useNavigate()

  // Never mutate state in place: always pass a new object, so React sees the change.
  function update<K extends keyof PortfolioInput>(field: K, value: PortfolioInput[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault() // stop the browser's full-page form POST
    createPortfolio.mutate(form, {
      onSuccess: () => navigate('/portfolios'),
    })
  }

  // Derived values are just variables computed on every render, no computed() needed.
  const error = createPortfolio.error
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {}
  const generalError = error && Object.keys(fieldErrors).length === 0 ? error.message : null

  return (
    <Card className="mx-auto max-w-md">
      <CardHeader>
        <CardTitle>New portfolio</CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="flex flex-col gap-5" noValidate>
          <Field id="name" label="Name" error={fieldErrors.name}>
            <Input
              id="name"
              value={form.name}
              onChange={(e) => update('name', e.target.value)}
              maxLength={100}
              placeholder="Dividend portfolio"
              aria-invalid={!!fieldErrors.name}
              autoFocus
            />
          </Field>

          <Field id="broker" label="Broker (optional)" error={fieldErrors.broker}>
            <Input
              id="broker"
              value={form.broker}
              onChange={(e) => update('broker', e.target.value)}
              maxLength={50}
              placeholder="IBKR"
              aria-invalid={!!fieldErrors.broker}
            />
          </Field>

          <Field id="baseCurrency" label="Base currency" error={fieldErrors.baseCurrency}>
            <Input
              id="baseCurrency"
              value={form.baseCurrency}
              onChange={(e) => update('baseCurrency', e.target.value.toUpperCase())}
              maxLength={3}
              className="w-24 uppercase"
              aria-invalid={!!fieldErrors.baseCurrency}
            />
          </Field>

          <div className="flex items-center gap-2">
            <Checkbox
              id="marginEnabled"
              checked={form.marginEnabled}
              onCheckedChange={(checked) => update('marginEnabled', checked === true)}
            />
            <Label htmlFor="marginEnabled">Margin account</Label>
          </div>

          {generalError && <p className="text-sm text-destructive">{generalError}</p>}

          <div className="flex justify-end gap-2">
            <Button variant="ghost" asChild>
              <Link to="/portfolios">Cancel</Link>
            </Button>
            <Button type="submit" disabled={createPortfolio.isPending}>
              {createPortfolio.isPending ? 'Saving…' : 'Create'}
            </Button>
          </div>
        </form>
      </CardContent>
    </Card>
  )
}

// `children` is whatever is nested between <Field> and </Field>, like Angular's <ng-content>.
function Field({ id, label, error, children }: {
  id: string
  label: string
  error?: string
  children: ReactNode
}) {
  return (
    <div className="flex flex-col gap-2">
      <Label htmlFor={id}>{label}</Label>
      {children}
      {error && <p className="text-sm text-destructive">{error}</p>}
    </div>
  )
}
