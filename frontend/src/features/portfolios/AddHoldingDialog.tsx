import { useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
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
import { decimal, readAs, text } from '@/lib/form'
import { todayIso } from '@/lib/format'
import { quoteQuery, type InstrumentMatch } from '@/features/marketdata/api'
import { QuoteLine } from '@/features/marketdata/QuoteLine'
import { StockSearch } from '@/features/marketdata/StockSearch'
import { useCreateHolding, type AssetType } from './ledgerApi'
import { PriceInput } from './PriceInput'
import { priceCurrencyFor, priceHint, type PriceUnit } from './priceUnit'

const ASSET_TYPES: AssetType[] = ['STOCK', 'ETF', 'REIT', 'FUND']

const ASSET_TYPE_BY_PROVIDER_TYPE: Record<InstrumentMatch['type'], AssetType> = {
  EQUITY: 'STOCK',
  ETF: 'ETF',
  MUTUALFUND: 'FUND',
}

export function AddHoldingDialog({ portfolioId, defaultCurrency }: { portfolioId: number; defaultCurrency: string }) {
  const [open, setOpen] = useState(false)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm">Add holding</Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Add holding</DialogTitle>
          <DialogDescription>
            Search for the stock, then enter your first purchase. Later buys and sells go on the holding itself.
          </DialogDescription>
        </DialogHeader>
        {/* The dialog's content is unmounted when it closes, so the form starts fresh on every open. */}
        <HoldingForm portfolioId={portfolioId} defaultCurrency={defaultCurrency} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

type FormState = {
  symbol: string
  exchange: string
  name: string
  isin: string
  currency: string
  assetType: AssetType
  tradeDate: string
  quantity: string
  price: string
  fee: string
}

function HoldingForm({ portfolioId, defaultCurrency, onDone }: {
  portfolioId: number
  defaultCurrency: string
  onDone: () => void
}) {
  const [form, setForm] = useState<FormState>({
    symbol: '', exchange: '', name: '', isin: '', currency: defaultCurrency, assetType: 'STOCK',
    tradeDate: todayIso(), quantity: '', price: '', fee: '',
  })
  // The symbol picked from search; its price is shown while the symbol field still matches it.
  const [pickedSymbol, setPickedSymbol] = useState<string | null>(null)
  // For GBP holdings: is the typed price in pence (as London quotes and most brokers show) or pounds?
  const [priceUnit, setPriceUnit] = useState<PriceUnit>('GBX')
  const queryClient = useQueryClient()
  const createHolding = useCreateHolding(portfolioId)
  const errors = fieldErrorsOf(createHolding.error)
  const generalError = generalErrorOf(createHolding.error)

  function update<K extends keyof FormState>(field: K, value: FormState[K]) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  // Runs in response to a user action (picking a search result), so it lives in an event handler,
  // not in a useEffect. It fills the form, then fetches the quote to learn the trading currency.
  async function applyMatch(match: InstrumentMatch) {
    setPickedSymbol(match.symbol)
    setForm((prev) => ({
      ...prev,
      symbol: match.symbol.slice(0, 20),
      exchange: (match.exchangeName ?? match.exchange ?? '').slice(0, 20),
      name: match.name.slice(0, 200),
      assetType: ASSET_TYPE_BY_PROVIDER_TYPE[match.type],
    }))
    try {
      // Same cache entry QuoteLine reads, so this doesn't cause a second request.
      const quote = await queryClient.fetchQuery(quoteQuery(match.symbol))
      // Yahoo's "GBp" = pence: the holding is kept in pounds, the price is entered in pence.
      const currency = quote.currency === 'GBp' ? 'GBP' : quote.currency.toUpperCase()
      if (quote.currency === 'GBp') setPriceUnit('GBX')
      // Only apply if the user hasn't picked something else in the meantime.
      setForm((prev) => (prev.symbol === match.symbol ? { ...prev, currency } : prev))
    } catch {
      // No quote: the user can still type the currency.
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createHolding.mutate(
      {
        symbol: form.symbol,
        exchange: text(form.exchange),
        name: text(form.name),
        isin: text(form.isin),
        currency: form.currency,
        assetType: form.assetType,
        initialBuy: {
          tradeDate: form.tradeDate,
          quantity: decimal(form.quantity),
          price: decimal(form.price),
          priceCurrency: priceCurrencyFor(form.currency, priceUnit),
          fee: decimal(form.fee),
        },
      },
      { onSuccess: onDone },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="flex flex-col gap-2">
        <Label htmlFor="stockSearch">Find stock</Label>
        <StockSearch id="stockSearch" onSelect={applyMatch} />
        {pickedSymbol && pickedSymbol === form.symbol && (
          <QuoteLine
            symbol={pickedSymbol}
            onUsePrice={(price, unit) => {
              update('price', price)
              if (unit) setPriceUnit(unit)
            }}
          />
        )}
      </div>
      <div className="grid grid-cols-2 gap-4">
        <Field id="symbol" label="Symbol" error={errors.symbol}>
          <Input id="symbol" value={form.symbol} maxLength={20} placeholder="KO"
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

      <fieldset className="flex flex-col gap-4 rounded-lg border p-4">
        <legend className="px-1 text-sm font-medium">First purchase</legend>
        <div className="grid grid-cols-2 gap-4">
          <Field id="tradeDate" label="Date" error={errors['initialBuy.tradeDate']}>
            <Input id="tradeDate" type="date" value={form.tradeDate} max={todayIso()}
              aria-invalid={!!errors['initialBuy.tradeDate']} onChange={(e) => update('tradeDate', e.target.value)} />
          </Field>
          <Field id="quantity" label="Shares" error={errors['initialBuy.quantity']}>
            <Input id="quantity" inputMode="decimal" value={form.quantity} placeholder="10"
              aria-invalid={!!errors['initialBuy.quantity']} onChange={(e) => update('quantity', e.target.value)} />
          </Field>
          <Field id="price" label="Price per share" error={errors['initialBuy.price'] ?? errors['initialBuy.priceCurrency']}
            hint={priceHint(readAs(form.price), form.currency, priceUnit)}>
            <PriceInput id="price" value={form.price} onChange={(v) => update('price', v)} currency={form.currency}
              unit={priceUnit} onUnitChange={setPriceUnit} invalid={!!errors['initialBuy.price']} />
          </Field>
          <Field id="fee" label={`Fee (optional, ${form.currency || '—'})`} error={errors['initialBuy.fee']}>
            <Input id="fee" inputMode="decimal" value={form.fee} placeholder="0"
              aria-invalid={!!errors['initialBuy.fee']} onChange={(e) => update('fee', e.target.value)} />
          </Field>
        </div>
      </fieldset>

      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={createHolding.isPending}>
          {createHolding.isPending ? 'Saving…' : 'Add holding'}
        </Button>
      </DialogFooter>
    </form>
  )
}
