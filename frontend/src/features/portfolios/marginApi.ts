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

const marginKey = (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'margin'] as const

export function useMargin(portfolioId: number) {
  return useQuery({
    queryKey: marginKey(portfolioId),
    queryFn: () => apiGet<MarginOverview>(`/api/portfolios/${portfolioId}/margin`),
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
