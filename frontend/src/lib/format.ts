// Display helpers. The API sends decimals as strings ("606.2500"); Intl.NumberFormat formats such a
// string exactly, without first turning it into a floating-point number.
type Decimal = `${number}`

const cache = new Map<string, Intl.NumberFormat>()

function formatter(key: string, options: Intl.NumberFormatOptions) {
  let f = cache.get(key)
  if (!f) {
    f = new Intl.NumberFormat(undefined, options) // undefined = the browser's locale
    cache.set(key, f)
  }
  return f
}

/** "606.2500", "USD" -> "$606.25". Use maxDecimals 4 for prices. */
export function formatMoney(value: string, currency: string, maxDecimals = 2) {
  return formatter(`m:${currency}:${maxDecimals}`, {
    style: 'currency',
    currency,
    minimumFractionDigits: 2,
    maximumFractionDigits: maxDecimals,
  }).format(value as Decimal)
}

/** Share quantities: up to 8 decimals, no trailing zeros. */
export function formatQuantity(value: string) {
  return formatter('q', { maximumFractionDigits: 8 }).format(value as Decimal)
}

/** Plain number, e.g. a rate "5.8300" -> "5.83". No arithmetic: the string is formatted as-is. */
export function formatNumber(value: string, maxDecimals = 2) {
  return formatter(`n:${maxDecimals}`, { maximumFractionDigits: maxDecimals }).format(value as Decimal)
}

/** "2026-01-10" -> locale date. Formatted in UTC so the day never shifts with the browser's time zone. */
export function formatDate(isoDate: string) {
  return new Date(`${isoDate}T00:00:00Z`).toLocaleDateString(undefined, { timeZone: 'UTC', dateStyle: 'medium' })
}

/** Today as "YYYY-MM-DD" in the user's local time zone, for date inputs. */
export function todayIso() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** Sign of a decimal string without parsing it: -1, 0 or 1. */
export function signOf(value: string) {
  if (value.startsWith('-')) return -1
  return /[1-9]/.test(value) ? 1 : 0
}
