import { useState, type MouseEvent, type ReactNode } from 'react'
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

type Props = {
  title: string
  description: string
  /** Runs the delete; resolve to close the dialog, reject to show the error. Pass a `mutateAsync` call. */
  onConfirm: () => Promise<unknown>
  /** What opens the dialog; a small red "Delete" button by default. */
  trigger?: ReactNode
}

// A Delete button with a confirmation dialog. The dialog stays open while the request runs
// and shows the server's message if it fails (e.g. "would break a later sell").
export function ConfirmDeleteButton({ title, description, onConfirm, trigger }: Props) {
  const [open, setOpen] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleConfirm(event: MouseEvent) {
    event.preventDefault() // AlertDialogAction would otherwise close the dialog immediately
    setPending(true)
    setError(null)
    try {
      await onConfirm()
      setOpen(false)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Delete failed')
    } finally {
      setPending(false)
    }
  }

  function handleOpenChange(next: boolean) {
    if (pending) return // don't close mid-request
    if (!next) setError(null)
    setOpen(next)
  }

  return (
    <AlertDialog open={open} onOpenChange={handleOpenChange}>
      <AlertDialogTrigger asChild>
        {trigger ?? <Button variant="ghost" size="sm" className="text-destructive">Delete</Button>}
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{description}</AlertDialogDescription>
        </AlertDialogHeader>
        {error && <p className="text-sm text-destructive">{error}</p>}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={pending}>Cancel</AlertDialogCancel>
          <AlertDialogAction variant="destructive" onClick={handleConfirm} disabled={pending}>
            {pending ? 'Deleting…' : 'Delete'}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
