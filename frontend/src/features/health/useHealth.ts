import { useQuery } from '@tanstack/react-query'
import { apiGet } from '@/api/client'

// Mirrors com.morediv.health.HealthController.HealthResponse on the backend.
export type HealthResponse = {
  status: 'UP' | 'DOWN'
  database: 'UP' | 'DOWN'
  timestamp: string
}

// A custom hook: a plain function whose name starts with "use" and that calls other hooks.
// useQuery fetches the data, caches it under the key ['health'], and tracks loading/error state.
export function useHealth() {
  return useQuery({
    queryKey: ['health'],
    queryFn: () => apiGet<HealthResponse>('/api/health'),
    refetchInterval: 10_000, // re-check every 10s
  })
}
