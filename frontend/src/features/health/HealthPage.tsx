import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { useHealth } from './useHealth'

// A component is a function that returns JSX (HTML-like markup). React re-runs it whenever its data changes.
export function HealthPage() {
  const { data, isPending, isError, error, refetch, isFetching } = useHealth()

  return (
    <main className="mx-auto flex min-h-svh max-w-md flex-col justify-center gap-6 p-6">
      <h1 className="text-3xl font-semibold tracking-tight">Rijk</h1>
      <Card>
        <CardHeader>
          <CardTitle>Backend health</CardTitle>
          <CardDescription>GET /api/health</CardDescription>
        </CardHeader>
        <CardContent className="flex flex-col gap-4">
          {isPending && <p className="text-muted-foreground">Checking…</p>}

          {isError && (
            <p className="text-destructive">Cannot reach the backend: {error.message}</p>
          )}

          {data && (
            <dl className="grid grid-cols-2 gap-2 text-sm">
              <dt className="text-muted-foreground">Application</dt>
              <dd><StatusBadge value={data.status} /></dd>
              <dt className="text-muted-foreground">Database</dt>
              <dd><StatusBadge value={data.database} /></dd>
              <dt className="text-muted-foreground">Checked at</dt>
              <dd>{new Date(data.timestamp).toLocaleTimeString()}</dd>
            </dl>
          )}

          <Button variant="outline" onClick={() => refetch()} disabled={isFetching}>
            {isFetching ? 'Refreshing…' : 'Refresh'}
          </Button>
        </CardContent>
      </Card>
    </main>
  )
}

// Props are a component's inputs, like constructor arguments.
function StatusBadge({ value }: { value: 'UP' | 'DOWN' }) {
  return <Badge variant={value === 'UP' ? 'default' : 'destructive'}>{value}</Badge>
}
