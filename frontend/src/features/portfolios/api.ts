import { useQuery } from '@tanstack/react-query'
import { apiGet } from '@/api/client'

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
