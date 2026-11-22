// Helpers for turning form input (always strings) into API request values.

/**
 * Normalizes a typed number to the API's format ("1302.5"), accepting common ways people write numbers:
 * - "60,5" -> "60.5"            (decimal comma)
 * - "1,302" / "1,302.50"        -> "1302" / "1302.50"   (comma as thousands separator, as brokers show)
 * - "1.302,50" / "1 302,50"     -> "1302.50"            (European thousands + decimal comma)
 * Ambiguous input like "1,302" is read as thousands; the form shows how it was read (see readAs).
 * Returns undefined for an empty field so it's left out of the request.
 */
export function decimal(value: string) {
  let v = value.trim().replace(/[\s']/g, '')
  if (v === '') return undefined
  const lastComma = v.lastIndexOf(',')
  const lastDot = v.lastIndexOf('.')
  if (lastComma >= 0 && lastDot >= 0) {
    // Both used: whichever comes last is the decimal separator, the other groups thousands.
    v = lastComma > lastDot ? v.replace(/\./g, '').replace(',', '.') : v.replace(/,/g, '')
  } else if (lastComma >= 0) {
    const thousands = /^[1-9]\d{0,2}(,\d{3})+$/.test(v) // "1,302", "12,345,678" (not "0,123")
    v = thousands ? v.replace(/,/g, '') : v.replace(',', '.')
  }
  return v
}

/** Trim and turn "" into undefined. */
export function text(value: string) {
  const v = value.trim()
  return v === '' ? undefined : v
}

/** How a typed number will be sent, for showing under the field ("Read as 1,302"); null if not a number. */
export function readAs(value: string): string | null {
  const v = decimal(value)
  return v !== undefined && /^\d+(\.\d+)?$/.test(v) ? v : null
}
