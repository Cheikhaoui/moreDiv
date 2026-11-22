import { useId, useState, type KeyboardEvent } from 'react'
import { Search } from 'lucide-react'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'
import { useInstrumentSearch, type InstrumentMatch } from './api'

const TYPE_LABELS: Record<InstrumentMatch['type'], string> = { EQUITY: 'Stock', ETF: 'ETF', MUTUALFUND: 'Fund' }

/**
 * Type a name, ticker or ISIN; matches appear below as you type. Arrow keys + Enter or a click picks one.
 * A "combobox" built from an input and a list, with ARIA attributes so screen readers understand it.
 */
export function StockSearch({ id, onSelect }: { id: string; onSelect: (match: InstrumentMatch) => void }) {
  const [text, setText] = useState('')
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(0)
  const listId = useId()
  const { data: matches = [], isFetching, isError } = useInstrumentSearch(text)

  const showList = open && text.trim().length >= 2

  function choose(match: InstrumentMatch) {
    onSelect(match)
    setText(`${match.symbol} · ${match.name}`)
    setOpen(false)
  }

  function handleKeyDown(e: KeyboardEvent<HTMLInputElement>) {
    if (!showList || matches.length === 0) return
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      setActive((i) => (i + 1) % matches.length)
    } else if (e.key === 'ArrowUp') {
      e.preventDefault()
      setActive((i) => (i - 1 + matches.length) % matches.length)
    } else if (e.key === 'Enter') {
      e.preventDefault() // don't submit the surrounding form
      choose(matches[Math.min(active, matches.length - 1)])
    }
  }

  return (
    <div className="relative">
      <Search className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-muted-foreground" />
      <Input
        id={id}
        value={text}
        autoFocus
        autoComplete="off"
        placeholder="Search by name, ticker or ISIN, e.g. Coca-Cola or ASML"
        className="pl-8"
        role="combobox"
        aria-expanded={showList}
        aria-controls={listId}
        aria-activedescendant={showList && matches[active] ? `${listId}-${active}` : undefined}
        onChange={(e) => {
          setText(e.target.value)
          setOpen(true)
          setActive(0)
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onKeyDown={handleKeyDown}
      />
      {showList && (
        <ul
          id={listId}
          role="listbox"
          className="absolute z-50 mt-1 max-h-72 w-full overflow-auto rounded-lg border bg-popover p-1 text-sm shadow-md"
        >
          {isError && (
            <li className="px-2 py-1.5 text-muted-foreground">Search is unavailable right now. Fill in the details below.</li>
          )}
          {!isError && matches.length === 0 && (
            <li className="px-2 py-1.5 text-muted-foreground">{isFetching ? 'Searching…' : 'No matches'}</li>
          )}
          {matches.map((m, i) => (
            <li
              key={m.symbol}
              id={`${listId}-${i}`}
              role="option"
              aria-selected={i === active}
              // onMouseDown + preventDefault: pick the item *before* the input's blur closes the list.
              onMouseDown={(e) => {
                e.preventDefault()
                choose(m)
              }}
              onMouseEnter={() => setActive(i)}
              className={cn('flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5', i === active && 'bg-accent')}
            >
              <span className="w-20 shrink-0 font-medium">{m.symbol}</span>
              <span className="min-w-0 flex-1 truncate">{m.name}</span>
              <span className="shrink-0 text-xs text-muted-foreground">
                {[m.exchangeName, TYPE_LABELS[m.type]].filter(Boolean).join(' · ')}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
