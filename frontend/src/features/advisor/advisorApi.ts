import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiDelete, apiGet, apiPost, apiPut } from '@/api/client'
import { portfolioKeys } from '@/features/portfolios/api'

export type RiskTolerance = 'LOW' | 'MEDIUM' | 'HIGH'

// Mirrors com.morediv.advisor.GoalResponse. Amounts in the portfolio's base currency.
export type Goal = {
  id: number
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
export type GoalInput = {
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

// Mirrors com.morediv.advisor.SessionResponse: one chat in the list of chats.
export type Session = { id: number; title: string; updatedAt: string }

// Mirrors com.morediv.advisor.SessionMessages.
export type SessionMessages = { session: Session; messages: ChatMessage[] }

// Mirrors com.morediv.advisor.AdvisorService.Overview.
export type AdvisorOverview = {
  /** false when the backend has no ANTHROPIC_API_KEY */
  available: boolean
  goals: Goal[]
  /** most recent first */
  sessions: Session[]
}

// Mirrors com.morediv.advisor.AdvisorService.OverallOverview.
export type OverallOverview = {
  available: boolean
  portfolios: { portfolioId: number; name: string; baseCurrency: string; goals: Goal[] }[]
  sessions: Session[]
}

/**
 * Where chats live: the chats of one portfolio, or the overall chats about all portfolios.
 * `key` is the cached overview holding the list of chats; `startPath` creates a new chat.
 * Opening, continuing and deleting a chat use the same /api/advisor/sessions endpoints for both.
 */
export type ChatScope = { key: readonly unknown[]; startPath: string }

const portfolioAdvisorKey = (portfolioId: number) => [...portfolioKeys.detail(portfolioId), 'advisor'] as const

export const portfolioChat = (portfolioId: number): ChatScope => ({
  key: portfolioAdvisorKey(portfolioId),
  startPath: `/api/portfolios/${portfolioId}/advisor/sessions`,
})

export const overallChat: ChatScope = { key: ['advisor', 'overall'], startPath: '/api/advisor/sessions' }

const sessionKey = (sessionId: number) => ['advisor', 'session', sessionId] as const

export function useAdvisor(portfolioId: number) {
  return useQuery({
    queryKey: portfolioAdvisorKey(portfolioId),
    queryFn: () => apiGet<AdvisorOverview>(`/api/portfolios/${portfolioId}/advisor`),
  })
}

export function useOverallAdvisor() {
  return useQuery({
    queryKey: overallChat.key,
    queryFn: () => apiGet<OverallOverview>('/api/advisor'),
  })
}

/** The messages of one chat. `enabled: false` (a new, unsaved chat) means no request at all. */
export function useSession(sessionId: number | null) {
  return useQuery({
    queryKey: sessionKey(sessionId ?? 0),
    queryFn: () => apiGet<SessionMessages>(`/api/advisor/sessions/${sessionId}`),
    enabled: sessionId !== null,
  })
}

// ---- Goals ----------------------------------------------------------------------------------------------

/** Create (no id) or update a goal. The goals list and the overall assistant are refetched afterwards. */
export function useSaveGoal(portfolioId: number) {
  const queryClient = useQueryClient()
  const path = `/api/portfolios/${portfolioId}/advisor/goals`
  return useMutation({
    mutationFn: ({ id, input }: { id?: number; input: GoalInput }) =>
      id === undefined ? apiPost<Goal>(path, input) : apiPut<Goal>(`${path}/${id}`, input),
    onSuccess: () => invalidateGoals(queryClient, portfolioId),
  })
}

export function useDeleteGoal(portfolioId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (goalId: number) => apiDelete(`/api/portfolios/${portfolioId}/advisor/goals/${goalId}`),
    onSuccess: () => invalidateGoals(queryClient, portfolioId),
  })
}

function invalidateGoals(queryClient: ReturnType<typeof useQueryClient>, portfolioId: number) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: portfolioAdvisorKey(portfolioId) }),
    queryClient.invalidateQueries({ queryKey: overallChat.key }), // it lists every portfolio's goals
  ])
}

// ---- Chats ----------------------------------------------------------------------------------------------

type WithSessions = { sessions: Session[] }

/** Puts a chat at the top of the cached list (new chat, or one that just got a new answer). */
function moveToTop(old: WithSessions | undefined, session: Session) {
  return old && { ...old, sessions: [session, ...old.sessions.filter((s) => s.id !== session.id)] }
}

/**
 * A paid AI call that can take up to a minute: a mutation, so it only runs when the user presses Send.
 * sessionId null starts a new chat; the answer then tells us its id.
 */
export function useAsk(scope: ChatScope) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ sessionId, content }: { sessionId: number | null; content: string }) =>
      sessionId === null
        ? apiPost<SessionMessages>(scope.startPath, { content })
        : apiPost<SessionMessages>(`/api/advisor/sessions/${sessionId}/messages`, { content }),
    // The server returns the saved question and answer: append them to the cached chat
    // (setQueryData = write into the cache directly instead of refetching).
    onSuccess: (saved, { sessionId }) => {
      queryClient.setQueryData<SessionMessages>(sessionKey(saved.session.id), (old) =>
        sessionId === null || !old ? saved : { session: saved.session, messages: [...old.messages, ...saved.messages] })
      queryClient.setQueryData<WithSessions>(scope.key, (old) => moveToTop(old, saved.session))
    },
  })
}

export function useDeleteSession(scope: ChatScope) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (sessionId: number) => apiDelete(`/api/advisor/sessions/${sessionId}`),
    onSuccess: (_, sessionId) => {
      queryClient.removeQueries({ queryKey: sessionKey(sessionId) })
      queryClient.setQueryData<WithSessions>(scope.key, (old) =>
        old && { ...old, sessions: old.sessions.filter((s) => s.id !== sessionId) })
    },
  })
}
