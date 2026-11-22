import type { ReactNode } from 'react'
import { Label } from '@/components/ui/label'

// Label + input + error message. `children` is whatever is nested between <Field> and </Field>,
// like Angular's <ng-content>.
export function Field({ id, label, error, hint, children }: {
  id: string
  label: string
  error?: string
  /** Small helper text shown when there's no error, e.g. how a number was read. */
  hint?: ReactNode
  children: ReactNode
}) {
  return (
    <div className="flex flex-col gap-2">
      <Label htmlFor={id}>{label}</Label>
      {children}
      {error ? <p className="text-sm text-destructive">{error}</p> : hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  )
}
