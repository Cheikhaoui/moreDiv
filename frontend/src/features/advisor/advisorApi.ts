import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut } from '@/api/client'
import { portfolioKeys } from '@/features/portfolios/api'

export type RiskTolerance = 'LOW' | 'MEDIUM' | 'HIGH'

// Mirrors com.morediv.advisor.GoalResponse. Amounts in the portfolio's base currency.
export type Goals = {
  objective: string
  targetMonthlyIncome: string | null
  targetDate: string | null
  monthlyContribution: string | null
  riskTolerance: RiskTolerance
  maxLoanToValuePercent: string | null
  preferences: string | null
  updatedAt: string
}

// Mirrors com.morediv.advisor.GoalRequest.
export type GoalsInput = {
  objective: string
  targetMonthlyIncome?: string
  targetDate?: string
  monthlyContribution?: string
  riskTolerance: RiskTolerance
  maxLoanToValuePercent?: string
  preferences?: string
}

// Mirrors com.morediv.advisor.MessageResponse.
export type ChatMessage = {
  id: number
  role: 'USER' | 'ASSISTANT'
  content: string
  createdAt: string
}

// Mirrors com.morediv.advisor.AdvisorService.Overview.
export type AdvisorOverview = {
  /** false when the backend has no ANTHROPIC_API_KEY */
  available: boolean
  goals: Goals | null
  messages: ChatMessage[]
}

/**
 * Where a chat lives: the chat of one portfolio, or the overall chat about all portfolios.
 * Both overviews have `messages`, so the same hooks and the same <Chat> work for both.
 */
export type ChatScope = { path: string; key: readonly unknown[] }

export const portfolioChat = (portfolioId: number): ChatScope => ({
  path: `/api/portfolios/${portfolioId}/advisor`,
  key: [...portfolioKeys.detail(portfolioId), 'advisor'],
})

export const overallChat: ChatScope = { path: '/api/advisor', key: ['advisor', 'overall'] }

export function useAdvisor(portfolioId: number) {
  const scope = portfolioChat(portfolioId)
  return useQuery({
    queryKey: scope.key,
    queryFn: () => apiGet<AdvisorOverview>(scope.path),
  })
}

// Mirrors com.morediv.advisor.AdvisorService.OverallOverview.
export type OverallOverview = {
  available: boolean
  portfolios: { portfolioId: number; name: string; baseCurrency: string; goals: Goals | null }[]
  messages: ChatMessage[]
}

export function useOverallAdvisor() {
  return useQuery({
    queryKey: overallChat.key,
    queryFn: () => apiGet<OverallOverview>(overallChat.path),
  })
}

export function useSaveGoals(portfolioId: number) {
  const queryClient = useQueryClient()
  const scope = portfolioChat(portfolioId)
  return useMutation({
    mutationFn: (input: GoalsInput) => apiPut<Goals>(`${scope.path}/goals`, input),
    onSuccess: (goals) => {
      // Patch the cached overview with the saved goals instead of refetching the whole chat...
      queryClient.setQueryData<AdvisorOverview>(scope.key, (old) => old && { ...old, goals })
      // ...and refresh the overall assistant, which lists every portfolio's goals.
      return queryClient.invalidateQueries({ queryKey: overallChat.key })
    },
  })
}

type WithMessages = { messages: ChatMessage[] }

/** A paid AI call that can take up to a minute: a mutation, so it only runs when the user presses Send. */
export function useAsk(scope: ChatScope) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (content: string) => apiPost<ChatMessage[]>(`${scope.path}/messages`, { content }),
    // The server returns the saved question and answer: append them to the cached chat.
    onSuccess: (saved) =>
      queryClient.setQueryData<WithMessages>(scope.key, (old) => old && { ...old, messages: [...old.messages, ...saved] }),
  })
}

export function useClearChat(scope: ChatScope) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => apiDelete(`${scope.path}/messages`),
    onSuccess: () => queryClient.setQueryData<WithMessages>(scope.key, (old) => old && { ...old, messages: [] }),
  })
}
