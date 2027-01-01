import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { Pencil, Plus, Target, Trash2, UserRound } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Section } from '@/components/common/Section'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { usePortfolios } from '@/features/portfolios/api'
import { formatDate, formatMoney, formatNumber } from '@/lib/format'
import {
  currencyFor,
  useAdvisor,
  useDeleteGoal,
  useOverallAdvisor,
  type Goal,
  type PortfolioRef,
  type Profile,
} from './advisorApi'
import { GoalsForm } from './GoalsForm'
import { ProfileForm } from './ProfileForm'

/** On the portfolios page: the investor profile and every goal, all editable here. */
export function AllGoalsSection() {
  const { data, isPending, isError, error } = useOverallAdvisor()
  if (isPending) return null // the portfolios list above already shows a loading state
  if (isError) return <p className="text-sm text-destructive">Could not load your goals: {error.message}</p>
  return (
    <GoalsSection
      goals={data.goals}
      portfolios={data.portfolios}
      profile={<ProfileSummary profile={data.profile} defaultCurrency={currencyFor(null, data.portfolios)} editable />}
      empty="No goals yet. Add what you want to reach: for all portfolios together, or for one portfolio."
    />
  )
}

/** On a portfolio's page: the goals that apply to it (for all portfolios, and its own). */
export function PortfolioGoalsSection({ portfolioId }: { portfolioId: number }) {
  const advisor = useAdvisor(portfolioId)
  const list = usePortfolios()
  if (advisor.isPending || list.isPending) return null
  if (advisor.isError) return <p className="text-sm text-destructive">Could not load the goals: {advisor.error.message}</p>
  const portfolios = list.data ?? []
  return (
    <GoalsSection
      goals={advisor.data.goals}
      portfolios={portfolios}
      profile={<ProfileSummary profile={advisor.data.profile} defaultCurrency={currencyFor(portfolioId, portfolios)} />}
      empty="No goals apply to this portfolio yet. Goals for all portfolios also show up here."
    />
  )
}

/** New goals default to "All portfolios", on either page. */
function GoalsSection({ goals, portfolios, profile, empty }: {
  goals: Goal[]
  portfolios: PortfolioRef[]
  profile: ReactNode
  empty: string
}) {
  const names = new Map(portfolios.map((p) => [p.id, p.name]))
  return (
    <Section
      title="Goals"
      action={<GoalDialog goal={null} portfolios={portfolios} />}
    >
      <div className="flex flex-col gap-3">
        {profile}
        {goals.length === 0 ? (
          <p className="text-sm text-muted-foreground">{empty}</p>
        ) : (
          <ul className="grid gap-3 md:grid-cols-2">
            {goals.map((g) => (
              <GoalCard key={g.id} goal={g} portfolios={portfolios}
                appliesTo={g.portfolioId === null ? 'All portfolios' : names.get(g.portfolioId) ?? 'One portfolio'} />
            ))}
          </ul>
        )}
      </div>
    </Section>
  )
}

/** The investor profile in one line. Editable on the portfolios page; elsewhere it links there. */
function ProfileSummary({ profile, defaultCurrency, editable = false }: {
  profile: Profile | null
  defaultCurrency: string
  editable?: boolean
}) {
  const parts = profile && [
    `${profile.riskTolerance.toLowerCase()} risk`,
    profile.maxLoanToValuePercent && `loan-to-value max ${formatNumber(profile.maxLoanToValuePercent)} %`,
    profile.monthlyContribution && `adding ${formatMoney(profile.monthlyContribution, profile.currency)} / month`,
    profile.limits && Object.values(profile.limits).some((v) => v !== null) && 'limits set',
    profile.preferences,
  ].filter(Boolean)

  return (
    <div className="flex items-center gap-3 rounded-lg bg-muted/50 px-3 py-2">
      <UserRound className="size-4 shrink-0 text-muted-foreground" />
      <div className="min-w-0 flex-1 text-sm">
        <span className="font-medium">Investor profile: </span>
        {parts
          ? <span className="text-muted-foreground">{parts.join(' · ')}</span>
          : <span className="text-muted-foreground">not set. Your risk tolerance and loan limit help the assistant.</span>}
      </div>
      {editable ? (
        <ProfileDialog profile={profile} defaultCurrency={defaultCurrency} />
      ) : (
        <Button variant="ghost" size="sm" asChild>
          <Link to="/portfolios">Edit</Link>
        </Button>
      )}
    </div>
  )
}

function ProfileDialog({ profile, defaultCurrency }: { profile: Profile | null; defaultCurrency: string }) {
  const [open, setOpen] = useState(false)
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button variant="ghost" size="sm">{profile ? 'Edit' : 'Set up'}</Button>
      </DialogTrigger>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>Investor profile</DialogTitle>
          <DialogDescription>How you invest, for all portfolios. The assistant reads it before every answer.</DialogDescription>
        </DialogHeader>
        {open && <ProfileForm profile={profile} defaultCurrency={defaultCurrency} onSaved={() => setOpen(false)} />}
      </DialogContent>
    </Dialog>
  )
}

function GoalCard({ goal, portfolios, appliesTo }: { goal: Goal; portfolios: PortfolioRef[]; appliesTo: string }) {
  const deleteGoal = useDeleteGoal()
  const details = [
    goal.targetMonthlyIncome && `${formatMoney(goal.targetMonthlyIncome, goal.currency)} / month`,
    goal.targetDate && `by ${formatDate(goal.targetDate)}`,
  ].filter(Boolean)

  return (
    <li className="flex gap-3 rounded-lg border p-3">
      <Target className="mt-0.5 size-4 shrink-0 text-primary" />
      <div className="min-w-0 flex-1">
        <p className="text-sm font-medium">{goal.objective}</p>
        <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
          <Badge variant={goal.portfolioId === null ? 'secondary' : 'outline'} className="font-normal">{appliesTo}</Badge>
          {details.map((d) => <span key={d as string}>{d}</span>)}
        </div>
      </div>
      <div className="flex shrink-0 items-start">
        <GoalDialog goal={goal} portfolios={portfolios} />
        <ConfirmDeleteButton
          title="Delete this goal?"
          description={`“${goal.objective}” is removed. The assistant stops using it from the next question on.`}
          onConfirm={() => deleteGoal.mutateAsync(goal.id)}
          trigger={
            <Button variant="ghost" size="icon" className="size-8 text-muted-foreground" aria-label="Delete goal">
              <Trash2 />
            </Button>
          }
        />
      </div>
    </li>
  )
}

/** "Add goal" (goal = null) or the edit pencil of one goal. */
function GoalDialog({ goal, portfolios }: { goal: Goal | null; portfolios: PortfolioRef[] }) {
  const [open, setOpen] = useState(false)
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        {goal ? (
          <Button variant="ghost" size="icon" className="size-8 text-muted-foreground" aria-label="Edit goal">
            <Pencil />
          </Button>
        ) : (
          <Button variant="outline" size="sm"><Plus /> Add goal</Button>
        )}
      </DialogTrigger>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{goal ? 'Edit goal' : 'New goal'}</DialogTitle>
          <DialogDescription>The assistant keeps every goal that applies in mind, in every chat.</DialogDescription>
        </DialogHeader>
        {/* Rendered only while open, so the form starts from the saved goal each time. */}
        {open && (
          <GoalsForm goal={goal} portfolios={portfolios} onSaved={() => setOpen(false)} />
        )}
      </DialogContent>
    </Dialog>
  )
}
