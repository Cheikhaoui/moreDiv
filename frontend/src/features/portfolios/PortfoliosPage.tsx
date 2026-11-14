import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { useDeletePortfolio, usePortfolios } from './api'

export function PortfoliosPage() {
  // No subscribe/unsubscribe, no async pipe: the hook re-renders this component when the data arrives.
  const { data: portfolios, isPending, isError, error } = usePortfolios()
  const deletePortfolio = useDeletePortfolio()

  return (
    <div className="flex flex-col gap-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold tracking-tight">Portfolios</h1>
        {/* asChild: the Button styles its child <Link> instead of rendering its own <button>. */}
        <Button asChild>
          <Link to="/portfolios/new">New portfolio</Link>
        </Button>
      </div>

      {/* Early states first. In JSX, `cond && <X />` is Angular's @if. */}
      {isPending && <p className="text-muted-foreground">Loading…</p>}
      {isError && <p className="text-destructive">Could not load portfolios: {error.message}</p>}
      {portfolios?.length === 0 && <p className="text-muted-foreground">No portfolios yet.</p>}

      {portfolios && portfolios.length > 0 && (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Name</TableHead>
              <TableHead>Broker</TableHead>
              <TableHead>Currency</TableHead>
              <TableHead>Margin</TableHead>
              <TableHead className="text-right">Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {/* .map() is Angular's @for; `key` is its `track`, so React can tell rows apart between renders. */}
            {portfolios.map((p) => (
              <TableRow key={p.id}>
                <TableCell className="font-medium">
                  <Link to={`/portfolios/${p.id}`} className="text-primary underline underline-offset-4 hover:no-underline">
                    {p.name}
                  </Link>
                </TableCell>
                <TableCell>{p.broker ?? '—'}</TableCell>
                <TableCell>{p.baseCurrency}</TableCell>
                <TableCell>
                  {p.marginEnabled ? <Badge>Enabled</Badge> : <Badge variant="outline">Off</Badge>}
                </TableCell>
                <TableCell className="text-right">
                  <Button variant="outline" size="sm" asChild>
                    <Link to={`/portfolios/${p.id}`}>Open</Link>
                  </Button>
                  <Button variant="ghost" size="sm" asChild>
                    <Link to={`/portfolios/${p.id}/edit`}>Edit</Link>
                  </Button>
                  <ConfirmDeleteButton
                    title={`Delete “${p.name}”?`}
                    description="This also deletes all of its holdings, transactions and dividend records. It cannot be undone."
                    onConfirm={() => deletePortfolio.mutateAsync(p.id)}
                  />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </div>
  )
}
