import { useState, type FormEvent, type ReactNode } from 'react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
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
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { decimal } from '@/lib/form'
import { formatMoney, todayIso } from '@/lib/format'
import { PriceInput } from '@/features/portfolios/PriceInput'
import { priceCurrencyFor, type PriceUnit } from '@/features/portfolios/priceUnit'
import { monthLabel, useExecutePlan, type ExecuteStep, type SavedBuyPlan } from './advisorApi'

type Action = 'BUY' | 'SKIP' | 'LATER'
type Row = { symbol: string; action: Action; shares: string; price: string; unit: PriceUnit; tradeDate: string }

/** "Execute plan": enter what you really bought for each stock still to do, or skip it, or leave it for later. */
export function ExecutePlanDialog({ saved }: { saved: SavedBuyPlan }) {
  const [open, setOpen] = useState(false)
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm">{saved.execution === 'NOT_STARTED' ? 'Execute plan' : 'Continue buying'}</Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>Execute the {monthLabel(saved.month)} plan</DialogTitle>
          <DialogDescription>
            Enter what you really bought. Each bought stock is added to {saved.plan.budget.portfolioName} as a buy
            (a new holding if you don't have it yet). You can skip a stock, or leave it for later.
          </DialogDescription>
        </DialogHeader>
        {/* Unmounted when the dialog closes, so each open starts from the plan's numbers again. */}
        <ExecuteForm saved={saved} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function ExecuteForm({ saved, onDone }: { saved: SavedBuyPlan; onDone: () => void }) {
  const todo = saved.steps.filter((s) => s.status === 'TO_DO').map((s) => s.symbol)
  const buys = new Map(saved.plan.buys.map((b) => [b.symbol, b]))
  // Lazy initial state (a function): computed once when the form mounts, like ngOnInit filling a form.
  const [rows, setRows] = useState<Row[]>(() => todo.map((symbol) => {
    const b = buys.get(symbol)!
    // The plan's prices are in the stock's currency (pounds for London), so the unit starts as pounds.
    return { symbol, action: 'BUY', shares: b.shares, price: b.price, unit: 'GBP', tradeDate: todayIso() }
  }))
  // The order the rows were sent in: the backend names errors by position, e.g. "steps[1].price".
  const [sent, setSent] = useState<string[]>([])
  const execute = useExecutePlan(saved.month)
  const errors = fieldErrorsOf(execute.error)

  function update(symbol: string, change: Partial<Row>) {
    setRows((prev) => prev.map((r) => (r.symbol === symbol ? { ...r, ...change } : r)))
  }

  function errorOf(symbol: string, field?: keyof Row) {
    const i = sent.indexOf(symbol)
    if (i < 0) return undefined
    return field ? errors[`steps[${i}].${field}`] : errors[`steps[${i}]`] ?? errors[`steps[${i}].symbol`]
  }

  const chosen = rows.filter((r) => r.action !== 'LATER')
  const bought = chosen.filter((r) => r.action === 'BUY').length
  const skipped = chosen.length - bought

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const steps: ExecuteStep[] = chosen.map((r) => r.action === 'SKIP'
      ? { symbol: r.symbol, action: 'SKIP' }
      : {
          symbol: r.symbol,
          action: 'BUY',
          tradeDate: r.tradeDate,
          shares: decimal(r.shares),
          price: decimal(r.price),
          priceCurrency: priceCurrencyFor(buys.get(r.symbol)!.priceCurrency, r.unit),
        })
    setSent(chosen.map((r) => r.symbol))
    execute.mutate(steps, { onSuccess: onDone })
  }

  if (rows.length === 0) {
    return <p className="text-sm text-muted-foreground">Every stock of this plan is already bought or skipped.</p>
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="flex max-h-[60vh] flex-col gap-3 overflow-y-auto pr-1">
        {rows.map((r) => {
          const b = buys.get(r.symbol)!
          const currency = b.priceCurrency
          const id = `exec-${r.symbol}`
          return (
            <div key={r.symbol} role="group" aria-label={r.symbol} className="flex flex-col gap-3 rounded-lg border p-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="text-sm">
                  <span className="font-medium">{r.symbol}</span>
                  <span className="text-muted-foreground"> · {b.name}</span>
                  <span className="block text-xs text-muted-foreground">
                    Planned: {b.shares} shares at {formatMoney(b.price, currency, 4)}
                  </span>
                </div>
                <NativeSelect size="sm" aria-label={`What to do with ${r.symbol}`} value={r.action}
                  onChange={(e) => update(r.symbol, { action: e.target.value as Action })}>
                  <NativeSelectOption value="BUY">Bought</NativeSelectOption>
                  <NativeSelectOption value="SKIP">Skip</NativeSelectOption>
                  <NativeSelectOption value="LATER">Later</NativeSelectOption>
                </NativeSelect>
              </div>
              {r.action === 'BUY' && (
                <div className="grid gap-3 sm:grid-cols-3">
                  <RowField id={`${id}-shares`} label="Shares" error={errorOf(r.symbol, 'shares')}>
                    <Input id={`${id}-shares`} inputMode="decimal" value={r.shares}
                      aria-invalid={!!errorOf(r.symbol, 'shares')} onChange={(e) => update(r.symbol, { shares: e.target.value })} />
                  </RowField>
                  <RowField id={`${id}-price`} label={`Price per share (${currency === 'GBP' ? 'pounds or pence' : currency})`}
                    error={errorOf(r.symbol, 'price')}>
                    <PriceInput id={`${id}-price`} value={r.price} currency={currency} unit={r.unit}
                      onChange={(v) => update(r.symbol, { price: v })} onUnitChange={(unit) => update(r.symbol, { unit })}
                      invalid={!!errorOf(r.symbol, 'price')} />
                  </RowField>
                  <RowField id={`${id}-date`} label="Date bought" error={errorOf(r.symbol, 'tradeDate')}>
                    <Input id={`${id}-date`} type="date" value={r.tradeDate} max={todayIso()}
                      aria-invalid={!!errorOf(r.symbol, 'tradeDate')} onChange={(e) => update(r.symbol, { tradeDate: e.target.value })} />
                  </RowField>
                </div>
              )}
              {errorOf(r.symbol) && <p className="text-sm text-destructive">{errorOf(r.symbol)}</p>}
            </div>
          )
        })}
      </div>

      {generalErrorOf(execute.error) && <p className="text-sm text-destructive">{generalErrorOf(execute.error)}</p>}
      <DialogFooter className="items-center gap-2">
        <span className="text-xs text-muted-foreground">Nothing is recorded for stocks left for later.</span>
        <Button type="submit" disabled={execute.isPending || chosen.length === 0}>
          {execute.isPending ? 'Saving…' : saveLabel(bought, skipped)}
        </Button>
      </DialogFooter>
    </form>
  )
}

function saveLabel(bought: number, skipped: number) {
  const parts = []
  if (bought > 0) parts.push(`${bought} buy${bought > 1 ? 's' : ''}`)
  if (skipped > 0) parts.push(`${skipped} skip${skipped > 1 ? 's' : ''}`)
  return parts.length === 0 ? 'Nothing to save' : `Save ${parts.join(' and ')}`
}

function RowField({ id, label, error, children }: { id: string; label: string; error?: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={id} className="text-xs">{label}</Label>
      {children}
      {error && <p className="text-xs text-destructive">{error}</p>}
    </div>
  )
}
