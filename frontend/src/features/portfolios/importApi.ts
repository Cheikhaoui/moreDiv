import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiPost, apiUpload } from '@/api/client'
import { portfolioKeys } from './api'

// Mirrors com.morediv.portfolio.ImportPreviewResponse. Decimals are strings; unreadable values are null.
export type ImportPreviewRow = {
  index: number
  tradeDate: string | null
  type: 'BUY' | 'SELL' | null
  /** Existing holding; null = a new holding will be created. */
  holdingId: number | null
  symbol: string | null
  name: string | null
  isin: string | null
  currency: string | null
  quantity: string | null
  price: string | null
  /** "GBX" when the price is in pence. */
  priceCurrency: 'GBX' | null
  fee: string | null
  /** Same trade already in the portfolio. */
  duplicate: boolean
  warnings: string[]
  sourceText: string | null
}

export type ImportPreview = {
  filename: string
  rows: ImportPreviewRow[]
  notes: string[]
}

// Mirrors com.morediv.portfolio.ImportRequest.Row.
export type ImportRowInput = {
  tradeDate: string
  type: 'BUY' | 'SELL'
  holdingId?: number
  symbol: string
  name?: string
  isin?: string
  currency: string
  quantity?: string
  price?: string
  priceCurrency?: string
  fee?: string
}

/**
 * Upload + AI read. A mutation, not a query: it is triggered by a click, costs money each time,
 * and its result is local to the dialog (nothing in the cache needs it).
 */
export function usePreviewImport(portfolioId: number) {
  return useMutation({
    mutationFn: (file: File) => apiUpload<ImportPreview>(`/api/portfolios/${portfolioId}/imports/preview`, file),
  })
}

export function useCommitImport(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (rows: ImportRowInput[]) =>
      apiPost<{ transactionsImported: number; holdingsCreated: number }>(`/api/portfolios/${portfolioId}/imports`, { rows }),
    // New holdings and trades: refresh everything under this portfolio (holdings, values, margin).
    onSuccess: () => queryClient.invalidateQueries({ queryKey: portfolioKeys.detail(portfolioId) }),
  })
}
