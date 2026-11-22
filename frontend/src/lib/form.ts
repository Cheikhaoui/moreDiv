// Helpers for turning form input (always strings) into API request values.

/** Trim, accept a decimal comma ("60,5"), and turn "" into undefined so the field is omitted. */
export function decimal(value: string) {
  const v = value.trim().replace(',', '.')
  return v === '' ? undefined : v
}

/** Trim and turn "" into undefined. */
export function text(value: string) {
  const v = value.trim()
  return v === '' ? undefined : v
}
