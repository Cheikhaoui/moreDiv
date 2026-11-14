import { isRouteErrorResponse, Link, useRouteError } from 'react-router'

// Shown for unknown URLs (404) or if a page component throws while rendering.
export function RouteError() {
  const error = useRouteError()
  const message = isRouteErrorResponse(error)
    ? `${error.status} ${error.statusText}`
    : error instanceof Error
      ? error.message
      : 'Unknown error'

  return (
    <main className="mx-auto flex min-h-svh max-w-md flex-col justify-center gap-4 p-6">
      <h1 className="text-2xl font-semibold">Something went wrong</h1>
      <p className="text-muted-foreground">{message}</p>
      <Link to="/" className="text-sm underline">Back to the app</Link>
    </main>
  )
}
