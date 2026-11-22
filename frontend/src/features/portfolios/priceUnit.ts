import { formatNumber } from '@/lib/format'

/** "GBX" = pence. Only offered for GBP holdings: London prices are quoted in pence. */
export type PriceUnit = 'GBX' | 'GBP'

/** Hint under the price: how the number was read, in which unit. */
export function priceHint(read: string | null, currency: string, unit: PriceUnit) {
  if (!read) return undefined
  const unitLabel = currency === 'GBP' ? (unit === 'GBX' ? 'pence' : 'pounds') : currency
  return `Read as ${formatNumber(read, 8)} ${unitLabel}`
}

/** The request's priceCurrency: only set when it differs from the holding's currency. */
export function priceCurrencyFor(currency: string, unit: PriceUnit) {
  return currency === 'GBP' && unit === 'GBX' ? 'GBX' : undefined
}
