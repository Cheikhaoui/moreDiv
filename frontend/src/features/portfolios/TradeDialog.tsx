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
import { decimal, readAs, text } from '@/lib/form'
import { formatQuantity, signOf, todayIso } from '@/lib/format'
import { useCreateTransaction, type Holding } from './ledgerApi'
import { PriceInput } from './PriceInput'
import { priceCurrencyFor, priceHint, type PriceUnit } from './priceUnit'

type Side = 'BUY' | 'SELL'

/** "Buy more" or "Sell" for one holding: the holding is fixed, so the form only asks for the trade. */
export function TradeDialog({ portfolioId, holding, side }: { portfolioId: number; holding: Holding; side: Side }) {
  const [open, setOpen] = useState(false)
  const nothingToSell = side === 'SELL' && signOf(holding.quantity) === 0

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button size="sm" variant={side === 'BUY' ? 'default' : 'outline'} disabled={nothingToSell}>
          {side === 'BUY' ? 'Buy more' : 'Sell'}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{side === 'BUY' ? 'Buy' : 'Sell'} {holding.symbol}</DialogTitle>
          <DialogDescription>
            You hold {formatQuantity(holding.quantity)} shares. Prices in {holding.currency}.
          </DialogDescription>
        </DialogHeader>
        <TradeForm portfolioId={portfolioId} holding={holding} side={side} onDone={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  )
}

function TradeForm({ portfolioId, holding, side, onDone }: {
  portfolioId: number
  holding: Holding
  side: Side
  onDone: () => void
}) {
  const [form, setForm] = useState({ tradeDate: todayIso(), quantity: '', price: '', fee: '', note: '' })
  const [priceUnit, setPriceUnit] = useState<PriceUnit>('GBX') // only used for GBP holdings
  const createTransaction = useCreateTransaction(portfolioId)
  const errors = fieldErrorsOf(createTransaction.error)
  const generalError = generalErrorOf(createTransaction.error)

  // `typeof form` reuses the state's inferred type instead of declaring it twice.
  function update<K extends keyof typeof form>(field: K, value: string) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createTransaction.mutate(
      {
        type: side,
        holdingId: holding.id,
        tradeDate: form.tradeDate,
        quantity: decimal(form.quantity),
        price: decimal(form.price),
        priceCurrency: priceCurrencyFor(holding.currency, priceUnit),
        fee: decimal(form.fee),
        note: text(form.note),
      },
      { onSuccess: onDone },
    )
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <div className="grid grid-cols-2 gap-4">
        <Field id="tradeDate" label="Date" error={errors.tradeDate}>
          <Input id="tradeDate" type="date" value={form.tradeDate} max={todayIso()}
            aria-invalid={!!errors.tradeDate} onChange={(e) => update('tradeDate', e.target.value)} />
        </Field>
        <Field id="quantity" label="Shares" error={errors.quantity}>
          <Input id="quantity" inputMode="decimal" value={form.quantity} autoFocus placeholder="10"
            aria-invalid={!!errors.quantity} onChange={(e) => update('quantity', e.target.value)} />
        </Field>
        <Field id="price" label="Price per share" error={errors.price ?? errors.priceCurrency}
          hint={priceHint(readAs(form.price), holding.currency, priceUnit)}>
          <PriceInput id="price" value={form.price} onChange={(v) => update('price', v)} currency={holding.currency}
            unit={priceUnit} onUnitChange={setPriceUnit} invalid={!!errors.price} />
        </Field>
        <Field id="fee" label={`Fee (optional, ${holding.currency})`} error={errors.fee}>
          <Input id="fee" inputMode="decimal" value={form.fee} placeholder="0"
            aria-invalid={!!errors.fee} onChange={(e) => update('fee', e.target.value)} />
        </Field>
      </div>
      <Field id="note" label="Note (optional)" error={errors.note}>
        <Input id="note" value={form.note} maxLength={500} onChange={(e) => update('note', e.target.value)} />
      </Field>
      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter>
        <Button type="submit" disabled={createTransaction.isPending}>
          {createTransaction.isPending ? 'Saving…' : side === 'BUY' ? 'Buy' : 'Sell'}
        </Button>
      </DialogFooter>
    </form>
  )
}
