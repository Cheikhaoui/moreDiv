import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut } from '@/api/client'
import { portfolioKeys } from './api'

// Decimals arrive as strings (the backend serializes BigDecimal as JSON strings). Keep them as strings:
// format them for display, send them back as-is, and never do money math in the browser.

// Mirrors com.morediv.portfolio.HoldingResponse.
export type Holding = {
  id: number
  symbol: string
  exchange: string | null
  isin: string | null
  name: string | null
  currency: string
  assetType: AssetType
  quantity: string
  costBasis: string
  averageCost: string
  realizedGain: string
}

export type AssetType = 'STOCK' | 'ETF' | 'REIT' | 'FUND'
export type TransactionType = 'BUY' | 'SELL' | 'DEPOSIT' | 'WITHDRAWAL' | 'FEE' | 'MARGIN_INTEREST'

export const TRANSACTION_LABELS: Record<TransactionType, string> = {
  BUY: 'Buy',
  SELL: 'Sell',
  DEPOSIT: 'Deposit',
  WITHDRAWAL: 'Withdrawal',
  FEE: 'Fee',
  MARGIN_INTEREST: 'Margin interest',
}

// Mirrors com.morediv.portfolio.TransactionResponse.
export type Transaction = {
  id: number
  type: TransactionType
  tradeDate: string
  holdingId: number | null
  symbol: string | null
  quantity: string | null
  price: string | null
  fee: string
  amount: string
  currency: string
  fxRate: string
  note: string | null
}

// Nested under the portfolio's own key (['portfolios', id, ...]), so invalidating
// portfolioKeys.detail(id) refreshes the portfolio and all of its ledger data in one call.
export const ledgerKeys = {
  holdings: (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'holdings'] as const,
  transactions: (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'transactions'] as const,
  valuations: (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'valuations'] as const,
}

export function useHoldings(portfolioId: number) {
  return useQuery({
    queryKey: ledgerKeys.holdings(portfolioId),
    queryFn: () => apiGet<Holding[]>(`/api/portfolios/${portfolioId}/holdings`),
  })
}

// Mirrors com.morediv.portfolio.HoldingValuationResponse. Money is in the holding's currency.
export type HoldingValuation = {
  holdingId: number
  currency: string
  status: 'OK' | 'UNAVAILABLE' | 'UNKNOWN_SYMBOL' | 'CURRENCY_MISMATCH'
  price: string | null
  priceTime: string | null
  marketValue: string | null
  unrealizedGain: string | null
  unrealizedGainPercent: string | null
  /** Gross dividends since the first buy; null when the dividend history couldn't be loaded. */
  dividendsReceived: string | null
  valuePlusDividends: string | null
  /** unrealizedGain + dividendsReceived */
  totalReturn: string | null
  totalReturnPercent: string | null
  /** Individual payments, newest first. */
  dividends: DividendPayment[]
  message: string | null
}

// Mirrors com.morediv.portfolio.DividendCalculator.Payment.
export type DividendPayment = {
  exDate: string
  shares: string
  perShare: string
  amount: string
}

/** Current prices: loaded separately so the holdings table appears immediately and values fill in after. */
export function useHoldingValuations(portfolioId: number) {
  return useQuery({
    queryKey: ledgerKeys.valuations(portfolioId),
    queryFn: () => apiGet<HoldingValuation[]>(`/api/portfolios/${portfolioId}/holdings/valuations`),
    staleTime: 60_000, // prices are cached for a minute on the server anyway
    retry: false,
  })
}

export function useTransactions(portfolioId: number) {
  return useQuery({
    queryKey: ledgerKeys.transactions(portfolioId),
    queryFn: () => apiGet<Transaction[]>(`/api/portfolios/${portfolioId}/transactions`),
  })
}


// Mirrors com.morediv.portfolio.HoldingRequest.
export type HoldingInput = {
  symbol: string
  exchange?: string
  isin?: string
  name?: string
  currency: string
  assetType: AssetType
  /** The first purchase, created together with the holding (one request, one DB transaction). */
  initialBuy?: { tradeDate: string; quantity?: string; price?: string; priceCurrency?: string; fee?: string }
}

// Any ledger write changes holdings and transactions, so refresh everything under the portfolio.
function useInvalidatePortfolio(portfolioId: number) {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: portfolioKeys.detail(portfolioId) })
}

export function useCreateHolding(portfolioId: number) {
  const invalidate = useInvalidatePortfolio(portfolioId)
  return useMutation({
    mutationFn: (input: HoldingInput) => apiPost<Holding>(`/api/portfolios/${portfolioId}/holdings`, input),
    onSuccess: invalidate,
  })
}

// Mirrors com.morediv.portfolio.HoldingUpdateRequest.
export type HoldingUpdateInput = {
  symbol: string
  exchange?: string
  isin?: string
  name?: string
  currency: string
  assetType: AssetType
}

export function useUpdateHolding(portfolioId: number, holdingId: number) {
  const invalidate = useInvalidatePortfolio(portfolioId)
  return useMutation({
    mutationFn: (input: HoldingUpdateInput) =>
      apiPut<Holding>(`/api/portfolios/${portfolioId}/holdings/${holdingId}`, input),
    onSuccess: invalidate, // symbol/currency changes affect prices, values and transactions
  })
}

export function useDeleteHolding(portfolioId: number) {
  const invalidate = useInvalidatePortfolio(portfolioId)
  return useMutation({
    mutationFn: (holdingId: number) => apiDelete(`/api/portfolios/${portfolioId}/holdings/${holdingId}`),
    onSuccess: invalidate,
  })
}

// Mirrors com.morediv.portfolio.TransactionRequest. Decimals are sent as strings; fields that don't
// apply to the type are left undefined, and JSON.stringify drops them from the body.
export type TransactionInput = {
  type: TransactionType
  tradeDate: string
  holdingId?: number
  quantity?: string
  price?: string
  fee?: string
  amount?: string
  currency?: string
  note?: string
  /** "GBX" when `price` is in pence for a GBP holding. */
  priceCurrency?: string
}

export const isTrade = (type: TransactionType) => type === 'BUY' || type === 'SELL'

export function useCreateTransaction(portfolioId: number) {
  const invalidate = useInvalidatePortfolio(portfolioId)
  return useMutation({
    mutationFn: (input: TransactionInput) => apiPost<Transaction>(`/api/portfolios/${portfolioId}/transactions`, input),
    onSuccess: invalidate,
  })
}

export function useDeleteTransaction(portfolioId: number) {
  const invalidate = useInvalidatePortfolio(portfolioId)
  return useMutation({
    mutationFn: (transactionId: number) => apiDelete(`/api/portfolios/${portfolioId}/transactions/${transactionId}`),
    onSuccess: invalidate,
  })
}
