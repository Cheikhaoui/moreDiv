import { keepPreviousData, queryOptions, useQuery } from '@tanstack/react-query'
import { apiGet } from '@/api/client'
import { useDebouncedValue } from '@/hooks/useDebouncedValue'

// Mirrors com.morediv.marketdata.InstrumentMatch.
export type InstrumentMatch = {
  symbol: string // provider symbol incl. exchange suffix, e.g. "ASML.AS"
  name: string
  exchange: string | null // short code, e.g. "AMS"
  exchangeName: string | null // readable, e.g. "Amsterdam"
  type: 'EQUITY' | 'ETF' | 'MUTUALFUND'
}

// Mirrors com.morediv.marketdata.Quote. `price` is a decimal string.
export type Quote = {
  symbol: string
  name: string
  price: string
  currency: string // ISO code; "GBp" means British pence
  exchange: string | null
  exchangeName: string | null
  marketTime: string | null
}

const MIN_QUERY_LENGTH = 2

export function useInstrumentSearch(text: string) {
  const query = useDebouncedValue(text.trim(), 300)
  return useQuery({
    queryKey: ['marketdata', 'search', query.toLowerCase()],
    queryFn: () => apiGet<InstrumentMatch[]>(`/api/marketdata/search?q=${encodeURIComponent(query)}`),
    enabled: query.length >= MIN_QUERY_LENGTH, // no request for "" or a single letter
    staleTime: 5 * 60_000,
    retry: false, // an unofficial API that rate-limits: don't hammer it
    placeholderData: keepPreviousData, // keep showing old results while the next search loads
  })
}

// queryOptions() bundles key + fetcher so the same definition can be used by useQuery (in render)
// and by queryClient.fetchQuery (in an event handler), sharing one cache entry.
export const quoteQuery = (symbol: string) =>
  queryOptions({
    queryKey: ['marketdata', 'quote', symbol.toUpperCase()],
    queryFn: () => apiGet<Quote>(`/api/marketdata/quote/${encodeURIComponent(symbol)}`),
    staleTime: 60_000,
    retry: false,
  })

export function useQuote(symbol: string | null) {
  return useQuery({ ...quoteQuery(symbol ?? ''), enabled: !!symbol })
}
