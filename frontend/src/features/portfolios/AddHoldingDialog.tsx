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
import { useCreateHolding, type AssetType, type HoldingInput } from './ledgerApi'

const ASSET_TYPES: AssetType[] = ['STOCK', 'ETF', 'REIT', 'FUND']

export function AddHoldingDialog({ portfolioId, defaultCurrency }: { portfolioId: number; defaultCurrency: string }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm">Add holding</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Add holding</DialogTitle>
          <DialogDescription>A stock or fund you hold. Buys and sells are added as transactions.</DialogDescription>
        </DialogHeader>
        {/* The dialog's content is unmounted when it closes, so the form starts fresh on every open:
            no manual "reset form" code needed. */}
        <HoldingForm portfolioId={portfolioId} defaultCurrency={defaultCurrency} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function HoldingForm({ portfolioId, defaultCurrency, onDone }: {
  portfolioId: number
  defaultCurrency: string
  onDone: () => void
}) {
  const [form, setForm] = useState<HoldingInput>({
    symbol: '', exchange: '', isin: '', name: '', currency: defaultCurrency, assetType: 'STOCK',
  })
  const createHolding = useCreateHolding(portfolioId)
  const errors = fieldErrorsOf(createHolding.error)
  const generalError = generalErrorOf(createHolding.error)

  function update<K extends keyof HoldingInput>(field: K, value: HoldingInput[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createHolding.mutate(form, { onSuccess: onDone })
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="symbol" label="Symbol" error={errors.symbol}>
          <Input id="symbol" value={form.symbol} autoFocus maxLength={20} placeholder="KO"
            className="uppercase" aria-invalid={!!errors.symbol}
            onChange={(e) => update('symbol', e.target.value.toUpperCase())} />
        </Field>
        <Field id="exchange" label="Exchange (optional)" error={errors.exchange}>
          <Input id="exchange" value={form.exchange} maxLength={20} placeholder="NYSE"
            className="uppercase" aria-invalid={!!errors.exchange}
            onChange={(e) => update('exchange', e.target.value.toUpperCase())} />
        </Field>
      </div>
      <Field id="holdingName" label="Name (optional)" error={errors.name}>
        <Input id="holdingName" value={form.name} maxLength={200} placeholder="The Coca-Cola Company"
          aria-invalid={!!errors.name} onChange={(e) => update('name', e.target.value)} />
      </Field>
      <div className="grid grid-cols-3 gap-4">
        <Field id="currency" label="Currency" error={errors.currency}>
          <Input id="currency" value={form.currency} maxLength={3} className="uppercase"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
        <Field id="assetType" label="Type" error={errors.assetType}>
          {/* A <select> is controlled exactly like an <input>: value + onChange. */}
          <NativeSelect id="assetType" value={form.assetType} className="w-full"
            onChange={(e) => update('assetType', e.target.value as AssetType)}>
            {ASSET_TYPES.map((t) => <NativeSelectOption key={t} value={t}>{t}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field id="isin" label="ISIN (optional)" error={errors.isin}>
          <Input id="isin" value={form.isin} maxLength={12} className="uppercase"
            aria-invalid={!!errors.isin} onChange={(e) => update('isin', e.target.value.toUpperCase())} />
        </Field>
      </div>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={createHolding.isPending}>
          {createHolding.isPending ? 'Saving…' : 'Add holding'}
        </Button>
      </DialogFooter>
    </form>
  )
}
