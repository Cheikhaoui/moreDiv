import { useEffect, useState } from 'react'

/**
 * Returns `value`, but only after it has stopped changing for `delayMs`.
 * Used so a search fires when the user pauses typing, not on every keystroke.
 *
 * This is a legitimate use of useEffect: syncing with something outside React (a timer).
 * The returned cleanup cancels the previous timer whenever `value` changes again.
 */
export function useDebouncedValue<T>(value: T, delayMs = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delayMs)
    return () => clearTimeout(timer)
  }, [value, delayMs])
  return debounced
}
