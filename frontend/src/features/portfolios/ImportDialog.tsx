import { useState, type FormEvent } from 'react'
import { FileUp, Sparkles } from 'lucide-react'
import { fieldErrorsOf, generalErrorOf } from '@/api/client'
import { Badge } from '@/components/ui/badge'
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
import { decimal, text } from '@/lib/form'
import { todayIso } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useCommitImport, usePreviewImport, type ImportPreview, type ImportPreviewRow, type ImportRowInput } from './importApi'

const ACCEPT = '.pdf,.xlsx,.xlsm,.xls,.csv,.tsv,.txt,image/png,image/jpeg,image/webp,image/gif'

export function ImportDialog({ portfolioId }: { portfolioId: number }) {
  const [open, setOpen] = useState(false)
  // The preview lives here, not in the steps: the dialog decides which step to show.
  const [preview, setPreview] = useState<ImportPreview | null>(null)

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (!next) setPreview(null)
      }}
    >
      <DialogTrigger asChild>
        <Button size="sm" variant="outline">
          <FileUp /> Import
        </Button>
      </DialogTrigger>
      <DialogContent className={cn(preview && 'sm:max-w-6xl')}>
        <DialogHeader>
          <DialogTitle>Import transactions</DialogTitle>
          <DialogDescription>
            {preview
              ? `Found ${preview.rows.length} trade${preview.rows.length === 1 ? '' : 's'} in ${preview.filename}. Check them, fix anything wrong, then import.`
              : 'Upload a broker statement or export. The AI reads the trades; you review them before anything is saved.'}
          </DialogDescription>
        </DialogHeader>
        {preview ? (
          <ReviewStep portfolioId={portfolioId} preview={preview} onBack={() => setPreview(null)} onDone={() => setOpen(false)} />
        ) : (
          <UploadStep portfolioId={portfolioId} onRead={setPreview} />
        )}
      </DialogContent>
    </Dialog>
  )
}

function UploadStep({ portfolioId, onRead }: { portfolioId: number; onRead: (p: ImportPreview) => void }) {
  const [file, setFile] = useState<File | null>(null)
  const read = usePreviewImport(portfolioId)
  const error = fieldErrorsOf(read.error).file ?? generalErrorOf(read.error)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (file) read.mutate(file, { onSuccess: onRead })
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4">
      {/* A file input can't be controlled like a text input (its value is read-only for security),
          so we only listen to onChange and keep the chosen File in state. */}
      <Input type="file" accept={ACCEPT} aria-label="Document" disabled={read.isPending}
        onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
      <p className="text-xs text-muted-foreground">
        PDF, Excel, CSV, text or a screenshot, up to 10 MB. The file is sent to Claude (Anthropic) to be read;
        each read costs a few cents on your API key.
      </p>
      {read.isPending && (
        <p className="flex items-center gap-2 text-sm text-muted-foreground" role="status">
          <Sparkles className="size-4 animate-pulse" /> Reading the document… this can take up to a minute.
        </p>
      )}
      {error && <p className="text-sm text-destructive">{error}</p>}
      <DialogFooter>
        <Button type="submit" disabled={!file || read.isPending}>
          {read.isPending ? 'Reading…' : 'Read document'}
        </Button>
      </DialogFooter>
    </form>
  )
}

/** One editable row. Strings, like the form inputs; converted to the request only on import. */
type Draft = {
  include: boolean
  row: ImportPreviewRow
  tradeDate: string
  type: 'BUY' | 'SELL' | ''
  symbol: string
  currency: string
  quantity: string
  price: string
  pence: boolean
  fee: string
}

function toDraft(row: ImportPreviewRow): Draft {
  const complete = !!(row.tradeDate && row.type && row.symbol && row.currency && row.quantity && row.price)
  return {
    include: complete && !row.duplicate, // duplicates and incomplete rows start unticked
    row,
    tradeDate: row.tradeDate ?? '',
    type: row.type ?? '',
    symbol: row.symbol ?? '',
    currency: row.currency ?? '',
    quantity: row.quantity ?? '',
    price: row.price ?? '',
    pence: row.priceCurrency === 'GBX',
    fee: row.fee ?? '',
  }
}

function ReviewStep({ portfolioId, preview, onBack, onDone }: {
  portfolioId: number
  preview: ImportPreview
  onBack: () => void
  onDone: () => void
}) {
  const [drafts, setDrafts] = useState(() => preview.rows.map(toDraft))
  const commit = useCommitImport(portfolioId)
  const included = drafts.filter((d) => d.include)

  // Server errors are keyed by position in the submitted list ("rows[2]", "rows[2].price"),
  // so map each submitted position back to its draft.
  const submittedIndex = new Map(included.map((d, i) => [d, i]))
  const errors = fieldErrorsOf(commit.error)
  const errorsFor = (d: Draft) => {
    const i = submittedIndex.get(d)
    if (i === undefined) return []
    return Object.entries(errors)
      .filter(([key]) => key === `rows[${i}]` || key.startsWith(`rows[${i}].`))
      .map(([key, message]) => (key.includes('.') ? `${key.split('.')[1]}: ${message}` : message))
  }
  const generalError = generalErrorOf(commit.error)

  function update(index: number, patch: Partial<Draft>) {
    setDrafts((prev) => prev.map((d, i) => (i === index ? { ...d, ...patch } : d)))
  }

  function handleImport() {
    const rows: ImportRowInput[] = included.map((d) => ({
      tradeDate: d.tradeDate,
      type: d.type as 'BUY' | 'SELL',
      holdingId: d.row.holdingId ?? undefined,
      symbol: d.symbol.trim(),
      name: text(d.row.name ?? ''),
      isin: d.row.isin ?? undefined,
      currency: d.currency.trim().toUpperCase(),
      quantity: decimal(d.quantity),
      price: decimal(d.price),
      priceCurrency: d.currency.toUpperCase() === 'GBP' && d.pence ? 'GBX' : undefined,
      fee: decimal(d.fee),
    }))
    commit.mutate(rows, { onSuccess: onDone })
  }

  return (
    <div className="flex min-w-0 flex-col gap-4">
      {preview.notes.length > 0 && (
        <ul className="list-disc rounded-md bg-muted px-6 py-2 text-xs text-muted-foreground">
          {preview.notes.map((n) => <li key={n}>{n}</li>)}
        </ul>
      )}

      {drafts.length === 0 ? (
        <p className="text-sm text-muted-foreground">No trades were found in this document.</p>
      ) : (
        <div className="max-h-[60vh] overflow-auto rounded-md border">
          <table className="w-full text-sm">
            <thead className="sticky top-0 bg-background text-left text-xs text-muted-foreground">
              <tr className="border-b">
                <th className="p-2"><span className="sr-only">Import</span></th>
                <th className="p-2">Date</th>
                <th className="p-2">Type</th>
                <th className="p-2">Symbol</th>
                <th className="p-2">Currency</th>
                <th className="p-2 text-right">Quantity</th>
                <th className="p-2 text-right">Price</th>
                <th className="p-2 text-right">Fee</th>
              </tr>
            </thead>
            <tbody>
              {drafts.map((d, i) => (
                <ReviewRow key={d.row.index} draft={d} errors={errorsFor(d)} onChange={(patch) => update(i, patch)} />
              ))}
            </tbody>
          </table>
        </div>
      )}

      {generalError && <p className="text-sm text-destructive">{generalError}</p>}
      <DialogFooter className="items-center gap-2 sm:justify-between">
        <Button type="button" variant="ghost" onClick={onBack} disabled={commit.isPending}>
          Choose another file
        </Button>
        <Button type="button" onClick={handleImport} disabled={included.length === 0 || commit.isPending}>
          {commit.isPending ? 'Importing…' : `Import ${included.length} trade${included.length === 1 ? '' : 's'}`}
        </Button>
      </DialogFooter>
    </div>
  )
}

function ReviewRow({ draft: d, errors, onChange }: {
  draft: Draft
  errors: string[]
  onChange: (patch: Partial<Draft>) => void
}) {
  const existing = d.row.holdingId !== null
  const cell = 'h-8 px-2'
  const messages = [...errors.map((m) => ({ m, error: true })), ...d.row.warnings.map((m) => ({ m, error: false }))]

  return (
    <>
      <tr className={cn('border-t align-top', !d.include && 'text-muted-foreground')}>
        <td className="p-2">
          <input type="checkbox" className="mt-2 size-4" checked={d.include} aria-label="Import this trade"
            onChange={(e) => onChange({ include: e.target.checked })} />
        </td>
        <td className="p-2">
          <Input type="date" className={cn(cell, 'w-36')} value={d.tradeDate} max={todayIso()} aria-label="Date"
            onChange={(e) => onChange({ tradeDate: e.target.value })} />
        </td>
        <td className="p-2">
          <select className={cn(cell, 'rounded-md border bg-transparent text-sm')} value={d.type} aria-label="Type"
            onChange={(e) => onChange({ type: e.target.value as Draft['type'] })}>
            <option value="" disabled>?</option>
            <option value="BUY">Buy</option>
            <option value="SELL">Sell</option>
          </select>
        </td>
        <td className="p-2">
          {/* An existing holding is matched by id, so its symbol is fixed here. */}
          {existing ? (
            <div className="flex h-8 items-center gap-2 font-medium">{d.symbol}</div>
          ) : (
            <Input className={cn(cell, 'w-28 uppercase')} value={d.symbol} aria-label="Symbol"
              onChange={(e) => onChange({ symbol: e.target.value.toUpperCase() })} />
          )}
          <div className="mt-1 flex flex-wrap gap-1">
            {!existing && <Badge variant="outline">New</Badge>}
            {d.row.duplicate && <Badge variant="secondary">Already imported?</Badge>}
          </div>
        </td>
        <td className="p-2">
          {existing ? (
            <div className="flex h-8 items-center">{d.currency}</div>
          ) : (
            <Input className={cn(cell, 'w-16 uppercase')} value={d.currency} maxLength={3} aria-label="Currency"
              onChange={(e) => onChange({ currency: e.target.value.toUpperCase() })} />
          )}
        </td>
        <td className="p-2">
          <Input className={cn(cell, 'w-24 text-right')} inputMode="decimal" value={d.quantity} aria-label="Quantity"
            onChange={(e) => onChange({ quantity: e.target.value })} />
        </td>
        <td className="p-2">
          <div className="flex items-center justify-end gap-1">
            <Input className={cn(cell, 'w-28 text-right')} inputMode="decimal" value={d.price} aria-label="Price"
              onChange={(e) => onChange({ price: e.target.value })} />
            {d.currency === 'GBP' && (
              <select className={cn(cell, 'rounded-md border bg-transparent text-xs')} value={d.pence ? 'GBX' : 'GBP'}
                aria-label="Price unit" onChange={(e) => onChange({ pence: e.target.value === 'GBX' })}>
                <option value="GBX">p</option>
                <option value="GBP">£</option>
              </select>
            )}
          </div>
        </td>
        <td className="p-2">
          <Input className={cn(cell, 'ml-auto w-20 text-right')} inputMode="decimal" value={d.fee} placeholder="0"
            aria-label="Fee" onChange={(e) => onChange({ fee: e.target.value })} />
        </td>
      </tr>
      {(messages.length > 0 || d.row.sourceText) && (
        <tr>
          <td />
          <td colSpan={7} className="px-2 pb-2 text-xs">
            {messages.map(({ m, error }) => (
              <p key={m} className={error ? 'text-destructive' : 'text-amber-700 dark:text-amber-400'}>{m}</p>
            ))}
            {d.row.sourceText && (
              <p className="truncate font-mono text-muted-foreground" title={d.row.sourceText}>
                From document: {d.row.sourceText}
              </p>
            )}
          </td>
        </tr>
      )}
    </>
  )
}
