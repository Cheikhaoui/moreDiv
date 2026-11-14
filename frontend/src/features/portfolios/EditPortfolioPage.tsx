import { useNavigate, useParams } from 'react-router'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { usePortfolio, useUpdatePortfolio } from './api'
import { PortfolioForm } from './PortfolioForm'

export function EditPortfolioPage() {
  // useParams = Angular's ActivatedRoute.snapshot.params. URL params are always strings.
  const id = Number(useParams().id)
  const { data: portfolio, isPending, isError, error } = usePortfolio(id)
  const updatePortfolio = useUpdatePortfolio(id)
  const navigate = useNavigate()

  if (isPending) return <p className="text-muted-foreground">Loading…</p>
  if (isError) return <p className="text-destructive">Could not load portfolio: {error.message}</p>

  return (
    <Card className="mx-auto max-w-md">
      <CardHeader>
        <CardTitle>Edit portfolio</CardTitle>
      </CardHeader>
      <CardContent>
        {/* The form is only rendered once data has loaded, because useState in PortfolioForm reads
            initialValues just once. `key` forces a fresh form (fresh state) if the id ever changes. */}
        <PortfolioForm
          key={portfolio.id}
          initialValues={{
            name: portfolio.name,
            broker: portfolio.broker ?? '',
            baseCurrency: portfolio.baseCurrency,
            marginEnabled: portfolio.marginEnabled,
          }}
          submitLabel="Save"
          isSubmitting={updatePortfolio.isPending}
          error={updatePortfolio.error}
          onSubmit={(values) => updatePortfolio.mutate(values, { onSuccess: () => navigate('/portfolios') })}
        />
      </CardContent>
    </Card>
  )
}
