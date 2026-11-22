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
}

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

// useMutation = a write (POST/PUT/DELETE). Unlike useQuery it doesn't run on render;
// it runs when you call `mutate(...)`, and gives you isPending / error for that call.
export function useCreatePortfolio() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: PortfolioInput) => apiPost<Portfolio>('/api/portfolios', input),
    // Mark cached portfolio data as stale so it refetches: the new one shows up without a reload.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: portfolioKeys.all }),
  })
}

export function useUpdatePortfolio(id: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: PortfolioInput) => apiPut<Portfolio>(`/api/portfolios/${id}`, input),
    onSuccess: (updated) => {
      // The server already returned the new version: put it straight into the cache...
      queryClient.setQueryData(portfolioKeys.detail(id), updated)
      // ...and refetch the list, whose sort order may have changed with the name.
      return queryClient.invalidateQueries({ queryKey: portfolioKeys.list() })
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
      // ...and refetch the list so the row disappears.
      return queryClient.invalidateQueries({ queryKey: portfolioKeys.list() })
    },
  })
}
