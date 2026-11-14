import { useNavigate } from 'react-router'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { useCreatePortfolio, type PortfolioInput } from './api'
import { PortfolioForm } from './PortfolioForm'

const EMPTY: PortfolioInput = { name: '', broker: '', baseCurrency: 'EUR', marginEnabled: false }

export function NewPortfolioPage() {
  const createPortfolio = useCreatePortfolio()
  const navigate = useNavigate()

  return (
    <Card className="mx-auto max-w-md">
      <CardHeader>
        <CardTitle>New portfolio</CardTitle>
      </CardHeader>
      <CardContent>
        <PortfolioForm
          initialValues={EMPTY}
          submitLabel="Create"
          isSubmitting={createPortfolio.isPending}
          error={createPortfolio.error}
          onSubmit={(values) => createPortfolio.mutate(values, { onSuccess: () => navigate('/portfolios') })}
        />
      </CardContent>
    </Card>
  )
}
