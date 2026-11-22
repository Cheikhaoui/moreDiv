import { useId } from 'react'
import { cn } from '@/lib/utils'

// The moreDiv mark: rising bars and an up-trending line. Same artwork as public/favicon.svg.
// An inline SVG is just JSX, so it scales cleanly and can take a className like any element.
export function LogoMark({ className }: { className?: string }) {
  // useId gives a unique id per rendered logo, so two logos on a page don't share one gradient id.
  const gradientId = useId()
  return (
    <svg viewBox="0 0 64 64" className={cn('size-8', className)} role="img" aria-label="moreDiv logo">
      <defs>
        <linearGradient id={gradientId} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#34d399" />
          <stop offset="1" stopColor="#047857" />
        </linearGradient>
      </defs>
      <rect width="64" height="64" rx="15" fill={`url(#${gradientId})`} />
      <g fill="#fff" fillOpacity={0.3}>
        <rect x="13" y="40" width="9" height="12" rx="2" />
        <rect x="27.5" y="32" width="9" height="20" rx="2" />
        <rect x="42" y="24" width="9" height="28" rx="2" />
      </g>
      <g fill="none" stroke="#fff" strokeWidth={5} strokeLinecap="round" strokeLinejoin="round">
        <polyline points="12,40 25,29 34,34 50,16" />
        <polyline points="40,15 51,15 51,26" />
      </g>
    </svg>
  )
}

/** Mark + wordmark, for the header. */
export function Logo() {
  return (
    <span className="flex items-center gap-2">
      <LogoMark />
      <span className="text-lg font-semibold tracking-tight">
        more<span className="text-emerald-600 dark:text-emerald-400">Div</span>
      </span>
    </span>
  )
}
