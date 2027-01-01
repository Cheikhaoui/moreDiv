import { queryOptions, useQuery } from '@tanstack/react-query'
import { apiGet } from '@/api/client'

// Mirrors com.morediv.ai.AiModelController.Option.
export type AiModelOption = {
  /** the name sent in the X-AI-Model header */
  id: string
  label: string
  /** e.g. "Claude Opus 5.6" */
  model: string
  description: string
  /** USD per million tokens */
  inputPricePerMillion: string
  outputPricePerMillion: string
  isDefault: boolean
}

export const aiModelsQuery = queryOptions({
  queryKey: ['ai', 'models'],
  queryFn: () => apiGet<AiModelOption[]>('/api/ai/models'),
  staleTime: Infinity, // a fixed list: load it once per page load
})

export function useAiModels() {
  return useQuery(aiModelsQuery)
}
