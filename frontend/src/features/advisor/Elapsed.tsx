import { useEffect, useState } from 'react'

/** Seconds since it appeared. useEffect with a cleanup is Angular's ngOnInit + ngOnDestroy for the interval. */
export function Elapsed() {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const timer = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(timer)
  }, [])
  return <span className="tabular-nums">({seconds} s)</span>
}
