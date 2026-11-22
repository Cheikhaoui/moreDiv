import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut } from '@/api/client'

// Mirrors com.morediv.portfolio.PortfolioResponse.
export type Portfolio = {
  id: number
  name: string
  broker: string | null
  baseCurrency: string
  marginEnabled: boolean
  createdAt: string
  updatedAt: string
}

// Mirrors com.morediv.portfolio.PortfolioRequest.
export type PortfolioInput = {
  name: string
  broker: string
  baseCurrency: string
  marginEnabled: boolean
}

// All cache keys for this feature in one place. Keys are hierarchical arrays:
// invalidating `portfolioKeys.all` (['portfolios']) also hits ['portfolios', 'list'] and ['portfolios', 7].
export const portfolioKeys = {
  all: ['portfolios'] as const,
  list: () => [...portfolioKeys.all, 'list'] as const,
  detail: (id: number) => [...portfolioKeys.all, id] as const,
  value: (id: number) => [...portfolioKeys.detail(id), 'value'] as const,
}

/** The overall assistant lists every portfolio. Same value as overallChat.key in features/advisor
 * (repeated here so the two features don't import each other in a cycle). */
const OVERALL_ADVISOR_KEY = ['advisor', 'overall'] as const

export function usePortfolios() {
  return useQuery({
    queryKey: portfolioKeys.list(),
    queryFn: () => apiGet<Portfolio[]>('/api/portfolios'),
  })
}

export function usePortfolio(id: number) {
  return useQuery({
    queryKey: portfolioKeys.detail(id),
    queryFn: () => apiGet<Portfolio>(`/api/portfolios/${id}`),
  })
}

// Mirrors com.morediv.portfolio.PortfolioValueResponse. Amounts in the base currency.
export type PortfolioValue = {
  baseCurrency: string
  holdingsValue: string
  /** null when the loan's currency could not be converted; netValue is then null too. */
  loan: string | null
  /** holdingsValue - loan */
  netValue: string | null
  holdingsNotValued: number
}

/** Live value: loaded per portfolio after the list, so the list shows at once. */
export function usePortfolioValue(id: number) {
  return useQuery({
    queryKey: portfolioKeys.value(id),
    queryFn: () => apiGet<PortfolioValue>(`/api/portfolios/${id}/value`),
    staleTime: 60_000, // prices are cached for a minute on the server anyway
    retry: false,
  })
}

// useMutation = a write (POST/PUT/DELETE). Unlike useQuery it doesn't run on render;
// it runs when you call `mutate(...)`, and gives you isPending / error for that call.
export function useCreatePortfolio() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: PortfolioInput) => apiPost<Portfolio>('/api/portfolios', input),
    // Mark cached portfolio data as stale so it refetches: the new one shows up without a reload.
    onSuccess: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: portfolioKeys.all }),
      queryClient.invalidateQueries({ queryKey: OVERALL_ADVISOR_KEY }),
    ]),
  })
}

export function useUpdatePortfolio(id: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: PortfolioInput) => apiPut<Portfolio>(`/api/portfolios/${id}`, input),
    onSuccess: (updated) => {
      // The server already returned the new version: put it straight into the cache...
      queryClient.setQueryData(portfolioKeys.detail(id), updated)
      // ...and refetch the list (sort order may change with the name) and the overall assistant's list.
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: portfolioKeys.list() }),
        queryClient.invalidateQueries({ queryKey: OVERALL_ADVISOR_KEY }),
      ])
    },
  })
}

export function useDeletePortfolio() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => apiDelete(`/api/portfolios/${id}`),
    onSuccess: (_, id) => {
      // Drop the deleted item from the cache entirely (refetching it would only give a 404)...
      queryClient.removeQueries({ queryKey: portfolioKeys.detail(id) })
      // ...and refetch the list so the row disappears, and the overall assistant's list.
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: portfolioKeys.list() }),
        queryClient.invalidateQueries({ queryKey: OVERALL_ADVISOR_KEY }),
      ])
    },
  })
}
