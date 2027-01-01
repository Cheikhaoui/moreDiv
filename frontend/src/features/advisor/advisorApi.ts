import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, apiDelete, apiGet, apiPost, apiPut } from '@/api/client'
import { portfolioKeys } from '@/features/portfolios/api'

export type RiskTolerance = 'LOW' | 'MEDIUM' | 'HIGH'

// Mirrors com.morediv.advisor.GoalResponse.
export type Goal = {
  id: number
  /** null: the goal is for all portfolios together */
  portfolioId: number | null
  objective: string
  targetMonthlyIncome: string | null
  /** currency of targetMonthlyIncome */
  currency: string
  targetDate: string | null
  updatedAt: string
}

// Mirrors com.morediv.advisor.GoalRequest.
export type GoalInput = {
  portfolioId: number | null
  objective: string
  targetMonthlyIncome?: string
  currency: string
  targetDate?: string
}

// Mirrors com.morediv.advisor.PortfolioLimits: percent of all portfolios together; null = no limit.
export type PortfolioLimits = {
  /** one company's stock */
  maxStockPercent: string | null
  /** one ETF or fund */
  maxFundPercent: string | null
  /** one high-yield stock */
  maxHighYieldStockPercent: string | null
  /** all high-yield holdings together */
  maxHighYieldPercent: string | null
  /** never buy a single stock yielding more */
  maxStockYieldPercent: string | null
  /** the yield from which a holding counts as high-yield */
  highYieldFromPercent: string | null
  /** any one currency other than the main one */
  maxCurrencyPercent: string | null
}

export type LimitInput = { [K in keyof PortfolioLimits]?: string }

// Mirrors com.morediv.advisor.ProfileResponse: how the user invests, for every portfolio.
export type Profile = {
  riskTolerance: RiskTolerance
  maxLoanToValuePercent: string | null
  monthlyContribution: string | null
  /** currency of monthlyContribution */
  currency: string
  preferences: string | null
  limits: PortfolioLimits
  updatedAt: string
}

// Mirrors com.morediv.advisor.ProfileRequest.
export type ProfileInput = {
  riskTolerance: RiskTolerance
  maxLoanToValuePercent?: string
  monthlyContribution?: string
  currency: string
  preferences?: string
  limits?: LimitInput
}

/** What the goal forms need to know about a portfolio. */
export type PortfolioRef = { id: number; name: string; baseCurrency: string }

/** The portfolio's currency, or for all portfolios the first portfolio's (EUR without portfolios). */
export function currencyFor(portfolioId: number | null, portfolios: PortfolioRef[]) {
  const p = portfolios.find((x) => x.id === portfolioId) ?? portfolios[0]
  return p?.baseCurrency ?? 'EUR'
}

// Mirrors com.morediv.advisor.MessageResponse.
export type ChatMessage = {
  id: number
  role: 'USER' | 'ASSISTANT'
  content: string
  /** the model that wrote an answer, e.g. "Claude Opus 5.6"; null for questions and older answers */
  model: string | null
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
  profile: Profile | null
  /** the goals that apply to this portfolio: those for all portfolios first, then its own */
  goals: Goal[]
  /** most recent first */
  sessions: Session[]
}

// Mirrors com.morediv.advisor.AdvisorService.OverallOverview.
export type OverallOverview = {
  available: boolean
  profile: Profile | null
  /** all of the user's goals */
  goals: Goal[]
  portfolios: PortfolioRef[]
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

// ---- Profile and goals ----------------------------------------------------------------------------------

/**
 * Goals and the profile show up in every assistant overview (each portfolio's and the overall one), so after
 * a change all of them are refetched. A predicate picks the queries to invalidate by their key.
 */
function invalidateOverviews(queryClient: ReturnType<typeof useQueryClient>) {
  return queryClient.invalidateQueries({
    predicate: (q) => q.queryKey.includes('advisor') && q.queryKey[1] !== 'session',
  })
}

export function useSaveProfile() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: ProfileInput) => apiPut<Profile>('/api/advisor/profile', input),
    onSuccess: () => invalidateOverviews(queryClient),
  })
}

/** Create (no id) or update a goal. */
export function useSaveGoal() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, input }: { id?: number; input: GoalInput }) =>
      id === undefined ? apiPost<Goal>('/api/advisor/goals', input) : apiPut<Goal>(`/api/advisor/goals/${id}`, input),
    onSuccess: () => invalidateOverviews(queryClient),
  })
}

export function useDeleteGoal() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (goalId: number) => apiDelete(`/api/advisor/goals/${goalId}`),
    onSuccess: () => invalidateOverviews(queryClient),
  })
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

// ---- Buy plan -------------------------------------------------------------------------------------------

// Mirrors com.morediv.advisor.BuyPlanRequest.
export type BuyPlanInput = {
  portfolioId: number
  /** new money, in the portfolio's base currency */
  cash: string
  /** borrow on top of the cash, up to the target loan-to-value */
  useMargin: boolean
  /** empty: the profile's maximum minus 5 points */
  targetLoanToValuePercent?: string
}

// Mirrors com.morediv.advisor.BuyPlanBudget: computed in Java, no AI.
export type BuyPlanBudget = {
  portfolioId: number
  portfolioName: string
  baseCurrency: string
  marginEnabled: boolean
  cash: string
  useMargin: boolean
  maxLoanToValuePercent: string | null
  targetLoanToValuePercent: string | null
  holdingsValue: string
  loan: string | null
  loanToValuePercent: string | null
  loanAnnualRatePercent: string | null
  /** the most that can be borrowed this month */
  loanRoom: string
  /** cash + loanRoom */
  budget: string
  loanToValueAtFullBudgetPercent: string | null
  notes: string[]
}

// Mirrors com.morediv.advisor.BuyPlanResponse.Buy. Weights are of all portfolios together.
export type PlannedBuy = {
  symbol: string
  name: string
  /** an ETF or fund, else a single stock */
  fund: boolean
  /** counts as high-yield under the profile's limits */
  highYield: boolean
  shares: string
  price: string
  priceCurrency: string
  priceInBase: string
  cost: string
  dividendYieldPercent: string | null
  expectedMonthlyDividends: string
  weightNowPercent: string | null
  weightAfterPercent: string | null
  /** its weight limit; null = none */
  limitPercent: string | null
  reason: string
}

// Mirrors com.morediv.advisor.BuyPlanCalculator.CurrencyShare.
export type CurrencyShare = { currency: string; nowPercent: string | null; afterPercent: string | null; limitPercent: string | null }

// Mirrors com.morediv.advisor.BuyPlanResponse.AllPortfolios: all portfolios together, before and after the plan.
export type AllPortfolios = {
  currency: string
  yieldNowPercent: string | null
  yieldAfterPercent: string | null
  highYieldNowPercent: string | null
  highYieldAfterPercent: string | null
  highYieldLimitPercent: string | null
  currencies: CurrencyShare[]
  limits: PortfolioLimits
}

// Mirrors com.morediv.advisor.BuyPlanResponse.GoalImpact.
export type GoalImpact = {
  objective: string
  appliesTo: string
  targetMonthlyIncome: string
  currency: string
  incomeBefore: string | null
  progressBeforePercent: string | null
  incomeAfter: string | null
  progressAfterPercent: string | null
}

// Mirrors com.morediv.advisor.BuyPlanResponse: every figure computed in Java; the AI chose and explained.
export type BuyPlan = {
  budget: BuyPlanBudget
  buys: PlannedBuy[]
  totalCost: string
  cashUsed: string
  loanUsed: string
  cashLeft: string
  loanAfter: string
  loanToValueAfterPercent: string | null
  extraAnnualInterest: string | null
  addedAnnualDividends: string
  addedMonthlyDividends: string
  allPortfolios: AllPortfolios
  goals: GoalImpact[]
  /** Markdown */
  explanation: string
  /** the model that chose the plan; null for the user's own version */
  model: string | null
  /** after a challenge: whether the AI took the user's version */
  verdict: Verdict | null
  /** limits the plan breaks or budget it exceeds; only the user's own version can have any */
  warnings: string[]
  notes: string[]
}

export type Verdict = 'AGREE' | 'DISAGREE'

// Mirrors com.morediv.advisor.BuyPlanLines: a plan as whole shares; the backend prices it again.
export type PlanLine = { symbol: string; shares: number; reason?: string | null }
export type BuyPlanLines = { request: BuyPlanInput; buys: PlanLine[]; explanation?: string }

// Mirrors com.morediv.advisor.SaveBuyPlanRequest.Entry: one message of a challenge.
export type DiscussionEntry = {
  role: 'USER' | 'ASSISTANT'
  content: string
  /** the model that answered (ASSISTANT only) */
  model?: string | null
  verdict?: Verdict | null
}

// Mirrors com.morediv.advisor.SavedBuyPlanResponse.
/** NOT_STARTED: nothing bought or skipped yet. DONE: every stock bought or skipped; the plan is closed. */
export type Execution = 'NOT_STARTED' | 'IN_PROGRESS' | 'DONE'
/** One stock of a saved plan; for a bought one, what you really got (price in the holding's currency, cost without fees). */
export type PlanStep = {
  symbol: string
  status: 'TO_DO' | 'BOUGHT' | 'SKIPPED'
  tradeDate: string | null
  shares: string | null
  price: string | null
  currency: string | null
  cost: string | null
}
export type SavedBuyPlan = {
  month: string
  savedAt: string
  /** null once the plan's portfolio is deleted: it can't be bought then */
  portfolioId: number | null
  execution: Execution
  steps: PlanStep[]
  plan: BuyPlan
  discussion: DiscussionEntry[]
}
export type SavedBuyPlanSummary = {
  month: string
  portfolioName: string
  currency: string
  totalCost: string
  stocks: number
  execution: Execution
  savedAt: string
}
/** Buy: the date, shares and price you really got (priceCurrency "GBX" for pence). Skip: nothing else. */
export type ExecuteStep = {
  symbol: string
  action: 'BUY' | 'SKIP'
  tradeDate?: string
  shares?: string | null
  price?: string | null
  priceCurrency?: string
}

/** The lines of a plan as shown, to send back (reasons kept, figures recomputed by the backend). */
export function linesOf(plan: BuyPlan): PlanLine[] {
  return plan.buys.map((b) => ({ symbol: b.symbol, shares: Number(b.shares), reason: b.reason }))
}

/** Your own version of a plan, priced in Java: free, no AI. */
export function useEvaluatePlan() {
  return useMutation({
    mutationFn: (lines: BuyPlanLines) => apiPost<BuyPlan>('/api/advisor/buy-plan/evaluate', lines),
  })
}

/** Sends your version and note to the AI, which agrees or proposes another plan: a paid AI call. */
export function useChallengePlan() {
  return useMutation({
    mutationFn: (input: { current: BuyPlanLines; mine: BuyPlanLines; note: string; discussion: DiscussionEntry[] }) =>
      apiPost<BuyPlan>('/api/advisor/buy-plan/challenge', {
        ...input,
        discussion: input.discussion.map(({ role, content }) => ({ role, content })),
      }),
  })
}

const savedKeys = {
  all: ['advisor', 'buy-plans'] as const,
  month: (month: string) => ['advisor', 'buy-plans', month] as const,
}

/** The month as the backend names it, e.g. "2027-01" (local time). */
export function currentMonth() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

/** "2027-01" -> "January 2027". */
export function monthLabel(month: string) {
  const [y, m] = month.split('-').map(Number)
  return new Date(y, m - 1, 1).toLocaleDateString(undefined, { month: 'long', year: 'numeric' })
}

export function useSavedPlans() {
  return useQuery({ queryKey: savedKeys.all, queryFn: () => apiGet<SavedBuyPlanSummary[]>('/api/advisor/buy-plans') })
}

/** The plan kept for a month; null when there is none (the backend answers 404). */
export function useSavedPlan(month: string | null) {
  return useQuery({
    queryKey: savedKeys.month(month ?? ''),
    enabled: month !== null,
    queryFn: () => apiGet<SavedBuyPlan>(`/api/advisor/buy-plans/${month}`)
      .catch((e: unknown) => {
        if (e instanceof ApiError && e.status === 404) return null
        throw e
      }),
  })
}

/** Keeps a plan as this month's plan (replacing an earlier one). */
export function useSavePlan() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: { plan: BuyPlanLines; model: string | null; verdict: Verdict | null; discussion: DiscussionEntry[] }) =>
      apiPut<SavedBuyPlan>('/api/advisor/buy-plans/current', input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: savedKeys.all }),
  })
}

export function useDeleteSavedPlan() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (month: string) => apiDelete(`/api/advisor/buy-plans/${month}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: savedKeys.all }),
  })
}

/**
 * The budget for the form, recomputed as the inputs change (null = inputs not valid yet: no request).
 * The inputs are part of the query key, so each combination is cached on its own; keepPreviousData shows the
 * last budget while the next one loads, instead of flashing empty.
 */
export function useBuyPlanBudget(input: BuyPlanInput | null) {
  return useQuery({
    queryKey: ['advisor', 'buy-plan-budget', input],
    queryFn: () => apiPost<BuyPlanBudget>('/api/advisor/buy-plan/budget', input),
    enabled: input !== null,
    placeholderData: keepPreviousData,
    retry: false,
  })
}

/** The plan itself: a paid AI call of up to a few minutes, so a mutation, run only on the button. Not saved. */
export function useBuyPlan() {
  return useMutation({
    mutationFn: (input: BuyPlanInput) => apiPost<BuyPlan>('/api/advisor/buy-plan', input),
  })
}

/**
 * Saves the answer in the month's cache entry (setQueryData: no refetch needed), refreshes the list and the
 * portfolio (its holdings and transactions changed).
 */
function useAfterSteps(month: string) {
  const queryClient = useQueryClient()
  return (saved: SavedBuyPlan) => {
    queryClient.setQueryData(savedKeys.month(month), saved)
    void queryClient.invalidateQueries({ queryKey: savedKeys.all, exact: true })
    if (saved.portfolioId !== null) void queryClient.invalidateQueries({ queryKey: portfolioKeys.detail(saved.portfolioId) })
  }
}

/** Records stocks as bought (a BUY each in the plan's portfolio) or skipped. All or nothing. */
export function useExecutePlan(month: string) {
  const onSuccess = useAfterSteps(month)
  return useMutation({
    mutationFn: (steps: ExecuteStep[]) => apiPost<SavedBuyPlan>(`/api/advisor/buy-plans/${month}/steps`, { steps }),
    onSuccess,
  })
}

/** Puts a stock back to do; a buy is deleted from the portfolio again. */
export function useUndoStep(month: string) {
  const onSuccess = useAfterSteps(month)
  return useMutation({
    mutationFn: (symbol: string) =>
      apiDelete<SavedBuyPlan>(`/api/advisor/buy-plans/${month}/steps/${encodeURIComponent(symbol)}`),
    onSuccess,
  })
}
