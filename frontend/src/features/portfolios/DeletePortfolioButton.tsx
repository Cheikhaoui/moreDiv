import { useState, type MouseEvent } from 'react'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { useDeletePortfolio, type Portfolio } from './api'

export function DeletePortfolioButton({ portfolio }: { portfolio: Portfolio }) {
  // We control `open` ourselves so the dialog stays open while the request runs,
  // and can show an error instead of closing if the delete fails.
  const [open, setOpen] = useState(false)
  const deletePortfolio = useDeletePortfolio()

  function handleConfirm(event: MouseEvent) {
    event.preventDefault() // AlertDialogAction would otherwise close the dialog immediately
    deletePortfolio.mutate(portfolio.id, { onSuccess: () => setOpen(false) })
  }

  function handleOpenChange(next: boolean) {
    if (deletePortfolio.isPending) return // don't close mid-request
    if (!next) deletePortfolio.reset() // clear an old error for the next time it opens
    setOpen(next)
  }

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogTrigger asChild>
        <Button variant="ghost" size="sm" className="text-destructive">Delete</Button>
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Delete “{portfolio.name}”?</AlertDialogTitle>
          <AlertDialogDescription>
            This also deletes all of its holdings, transactions and dividend records. It cannot be undone.
          </AlertDialogDescription>
        </AlertDialogHeader>
        {deletePortfolio.isError && (
          <p className="text-sm text-destructive">{deletePortfolio.error.message}</p>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deletePortfolio.isPending}>Cancel</AlertDialogCancel>
          <AlertDialogAction variant="destructive" onClick={handleConfirm} disabled={deletePortfolio.isPending}>
            {deletePortfolio.isPending ? 'Deleting…' : 'Delete'}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
