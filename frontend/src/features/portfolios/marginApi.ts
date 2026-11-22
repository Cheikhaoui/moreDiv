import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost } from '@/api/client'
import { portfolioKeys } from './api'

// Mirrors com.morediv.portfolio.MarginLoanResponse. Decimals are strings.
export type MarginEntry = {
  id: number
  asOf: string
  amount: string
  currency: string
  /** Percent per year, e.g. "5.8300" = 5.83 %. */
  annualRate: string
  /** amount x rate, computed on the server. */
  estimatedAnnualInterest: string
  note: string | null
}

export type MarginOverview = {
  current: MarginEntry | null
  history: MarginEntry[]
}

// Mirrors com.morediv.portfolio.MarginLoanRequest.
export type MarginInput = {
  asOf: string
  amount?: string
  currency: string
  annualRate?: string
  note?: string
}

// Mirrors com.morediv.portfolio.MarginChangeRequest. The server adds/subtracts from the latest balance.
export type MarginChangeInput = {
  asOf: string
  type: 'BORROW' | 'REPAY'
  amount?: string
  /** Empty keeps the latest rate. */
  annualRate?: string
  note?: string
}

// Mirrors com.morediv.portfolio.MarginMetricsResponse. Every amount is in baseCurrency.
export type MarginMetrics = {
  baseCurrency: string
  portfolioValue: string
  /** null when the loan's currency could not be converted. */
  loan: string | null
  equity: string | null
  loanToValuePercent: string | null
  annualRate: string | null
  annualInterest: string | null
  cushions: { loanToValuePercent: string; maxDropPercent: string }[]
  exchangeRates: { from: string; to: string; rate: string }[]
  holdingsValued: number
  holdingsNotValued: number
}

// Metrics sit under the margin key: invalidating the margin (or the whole portfolio, as the
// holding/transaction mutations do) also refetches them.
const marginKey = (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'margin'] as const
const metricsKey = (portfolioId: number) => [...marginKey(portfolioId), 'metrics'] as const

export function useMargin(portfolioId: number) {
  return useQuery({
    queryKey: marginKey(portfolioId),
    queryFn: () => apiGet<MarginOverview>(`/api/portfolios/${portfolioId}/margin`),
  })
}

/** Loan-to-value etc. from live prices; loaded separately so the loan itself shows immediately. */
export function useMarginMetrics(portfolioId: number) {
  return useQuery({
    queryKey: metricsKey(portfolioId),
    queryFn: () => apiGet<MarginMetrics>(`/api/portfolios/${portfolioId}/margin/metrics`),
    staleTime: 60_000, // prices and rates are cached for a minute on the server anyway
    retry: false,
  })
}

export function useChangeMargin(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: MarginChangeInput) =>
      apiPost<MarginEntry>(`/api/portfolios/${portfolioId}/margin/changes`, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: marginKey(portfolioId) }),
  })
}

export function useRecordMargin(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: MarginInput) => apiPost<MarginEntry>(`/api/portfolios/${portfolioId}/margin`, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: marginKey(portfolioId) }),
  })
}

export function useDeleteMarginEntry(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (entryId: number) => apiDelete(`/api/portfolios/${portfolioId}/margin/${entryId}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: marginKey(portfolioId) }),
  })
}
