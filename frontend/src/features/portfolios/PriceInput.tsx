import { Input } from '@/components/ui/input'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import type { PriceUnit } from './priceUnit'

/**
 * Price input with, for GBP holdings, a pence/pounds choice next to it.
 * A "controlled" component pair: the parent owns both values and passes change handlers down.
 */
export function PriceInput({ id, value, onChange, currency, unit, onUnitChange, invalid }: {
  id: string
  value: string
  onChange: (value: string) => void
  currency: string
  unit: PriceUnit
  onUnitChange: (unit: PriceUnit) => void
  invalid?: boolean
}) {
  return (
    <div className="flex gap-2">
      <Input id={id} inputMode="decimal" value={value} placeholder={currency === 'GBP' && unit === 'GBX' ? '1302' : '60.50'}
        aria-invalid={invalid} onChange={(e) => onChange(e.target.value)} className="min-w-0 flex-1" />
      {currency === 'GBP' && (
        <NativeSelect aria-label="Price unit" value={unit} onChange={(e) => onUnitChange(e.target.value as PriceUnit)}>
          <NativeSelectOption value="GBX">pence</NativeSelectOption>
          <NativeSelectOption value="GBP">pounds</NativeSelectOption>
        </NativeSelect>
      )}
    </div>
  )
}
