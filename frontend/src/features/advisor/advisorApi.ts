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

const advisorKey = (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'advisor'] as const

export function useAdvisor(portfolioId: number) {
  return useQuery({
    queryKey: advisorKey(portfolioId),
    queryFn: () => apiGet<AdvisorOverview>(`/api/portfolios/${portfolioId}/advisor`),
  })
}

export function useSaveGoals(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: GoalsInput) => apiPut<Goals>(`/api/portfolios/${portfolioId}/advisor/goals`, input),
    // Patch the cached overview with the saved goals instead of refetching the whole chat.
    onSuccess: (goals) =>
      queryClient.setQueryData<AdvisorOverview>(advisorKey(portfolioId), (old) => old && { ...old, goals }),
  })
}

/** A paid AI call that can take up to a minute: a mutation, so it only runs when the user presses Send. */
export function useAsk(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (content: string) =>
      apiPost<ChatMessage[]>(`/api/portfolios/${portfolioId}/advisor/messages`, { content }),
    // The server returns the saved question and answer: append them to the cached chat.
    onSuccess: (saved) =>
      queryClient.setQueryData<AdvisorOverview>(advisorKey(portfolioId),
        (old) => old && { ...old, messages: [...old.messages, ...saved] }),
  })
}

export function useClearChat(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => apiDelete(`/api/portfolios/${portfolioId}/advisor/messages`),
    onSuccess: () =>
      queryClient.setQueryData<AdvisorOverview>(advisorKey(portfolioId), (old) => old && { ...old, messages: [] }),
  })
}
