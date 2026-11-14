import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiGet, apiPost } from '@/api/client'

// Mirrors com.rijk.portfolio.PortfolioResponse.
export type Portfolio = {
  id: number
  name: string
  broker: string | null
  baseCurrency: string
  marginEnabled: boolean
  createdAt: string
  updatedAt: string
}

// All cache keys for this feature in one place. Invalidating `portfolioKeys.all`
// refreshes every portfolio query at once (list, single item, ...).
export const portfolioKeys = {
  all: ['portfolios'] as const,
}

export function usePortfolios() {
  return useQuery({
    queryKey: portfolioKeys.all,
    queryFn: () => apiGet<Portfolio[]>('/api/portfolios'),
  })
}

// Mirrors com.rijk.portfolio.PortfolioRequest.
export type PortfolioInput = {
  name: string
  broker: string
  baseCurrency: string
  marginEnabled: boolean
}

// useMutation = a write (POST/PUT/DELETE). Unlike useQuery it doesn't run on render;
// it runs when you call `mutate(...)`, and gives you isPending / error for that call.
export function useCreatePortfolio() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: PortfolioInput) => apiPost<Portfolio>('/api/portfolios', input),
    // Mark the cached list as stale so it refetches: the new portfolio shows up without a reload.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: portfolioKeys.all }),
  })
}
