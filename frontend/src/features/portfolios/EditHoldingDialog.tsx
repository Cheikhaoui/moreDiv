import { useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Pencil } from 'lucide-react'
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
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { text } from '@/lib/form'
import { quoteQuery, type InstrumentMatch } from '@/features/marketdata/api'
import { StockSearch } from '@/features/marketdata/StockSearch'
import { useUpdateHolding, type AssetType, type Holding } from './ledgerApi'

const ASSET_TYPES: AssetType[] = ['STOCK', 'ETF', 'REIT', 'FUND']
const ASSET_TYPE_BY_PROVIDER_TYPE: Record<InstrumentMatch['type'], AssetType> = {
  EQUITY: 'STOCK',
  ETF: 'ETF',
  MUTUALFUND: 'FUND',
}

export function EditHoldingDialog({ portfolioId, holding }: { portfolioId: number; holding: Holding }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm" variant="outline">
          <Pencil /> Edit
        </Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Edit {holding.symbol}</DialogTitle>
          <DialogDescription>
            Correct the symbol, currency or details. The buys and sells of this holding are kept.
          </DialogDescription>
        </DialogHeader>
        <EditHoldingForm portfolioId={portfolioId} holding={holding} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function EditHoldingForm({ portfolioId, holding, onDone }: {
  portfolioId: number
  holding: Holding
  onDone: () => void
}) {
  // Initial state comes from the holding once; after that the form owns it (like a reactive form
  // created with the entity's values in Angular).
  const [form, setForm] = useState({
    symbol: holding.symbol,
    exchange: holding.exchange ?? '',
    name: holding.name ?? '',
    isin: holding.isin ?? '',
    currency: holding.currency,
    assetType: holding.assetType,
  })
  const queryClient = useQueryClient()
  const updateHolding = useUpdateHolding(portfolioId, holding.id)
  const errors = fieldErrorsOf(updateHolding.error)
  const generalError = generalErrorOf(updateHolding.error)
  const currencyChanged = form.currency !== holding.currency

  function update<K extends keyof typeof form>(field: K, value: (typeof form)[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  async function applyMatch(match: InstrumentMatch) {
    setForm((prev) => ({
      ...prev,
      symbol: match.symbol.slice(0, 20),
      exchange: (match.exchangeName ?? match.exchange ?? '').slice(0, 20),
      name: match.name.slice(0, 200),
      assetType: ASSET_TYPE_BY_PROVIDER_TYPE[match.type],
    }))
    try {
      const quote = await queryClient.fetchQuery(quoteQuery(match.symbol))
      const currency = quote.currency === 'GBp' ? 'GBP' : quote.currency.toUpperCase()
      setForm((prev) => (prev.symbol === match.symbol ? { ...prev, currency } : prev))
    } catch {
      // No quote: keep the current currency, the user can change it.
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    updateHolding.mutate(
      {
        symbol: form.symbol,
        exchange: text(form.exchange),
        name: text(form.name),
        isin: text(form.isin),
        currency: form.currency,
        assetType: form.assetType,
      },
      { onSuccess: onDone },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="flex flex-col gap-2">
        <Label htmlFor="editStockSearch">Find stock (optional)</Label>
        <StockSearch id="editStockSearch" onSelect={applyMatch} />
      </div>
      <div className="grid grid-cols-2 gap-4">
        <Field id="editSymbol" label="Symbol" error={errors.symbol}>
          <Input id="editSymbol" value={form.symbol} maxLength={20} className="uppercase" aria-invalid={!!errors.symbol}
            onChange={(e) => update('symbol', e.target.value.toUpperCase())} />
        </Field>
        <Field id="editExchange" label="Exchange (optional)" error={errors.exchange}>
          <Input id="editExchange" value={form.exchange} maxLength={20} className="uppercase"
            aria-invalid={!!errors.exchange} onChange={(e) => update('exchange', e.target.value.toUpperCase())} />
        </Field>
      </div>
      <Field id="editName" label="Name (optional)" error={errors.name}>
        <Input id="editName" value={form.name} maxLength={200} aria-invalid={!!errors.name}
          onChange={(e) => update('name', e.target.value)} />
      </Field>
      <div className="grid grid-cols-3 gap-4">
        <Field id="editCurrency" label="Currency" error={errors.currency}>
          <Input id="editCurrency" value={form.currency} maxLength={3} className="uppercase"
            aria-invalid={!!errors.currency} onChange={(e) => update('currency', e.target.value.toUpperCase())} />
        </Field>
        <Field id="editAssetType" label="Type" error={errors.assetType}>
          <NativeSelect id="editAssetType" value={form.assetType} className="w-full"
            onChange={(e) => update('assetType', e.target.value as AssetType)}>
            {ASSET_TYPES.map((t) => <NativeSelectOption key={t} value={t}>{t}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field id="editIsin" label="ISIN (optional)" error={errors.isin}>
          <Input id="editIsin" value={form.isin} maxLength={12} className="uppercase" aria-invalid={!!errors.isin}
            onChange={(e) => update('isin', e.target.value.toUpperCase())} />
        </Field>
      </div>

      {currencyChanged && (
        <p className="rounded-md bg-amber-50 p-3 text-sm text-amber-800 dark:bg-amber-950 dark:text-amber-300">
          The existing buys and sells keep their numbers and are relabelled from {holding.currency} to{' '}
          {form.currency || '…'}. Use this to fix a wrong currency, not to convert amounts.
        </p>
      )}
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={updateHolding.isPending}>
          {updateHolding.isPending ? 'Saving…' : 'Save'}
        </Button>
      </DialogFooter>
    </form>
  )
}
