// Thin fetch wrapper. All backend calls go through here, so adding the JWT later is a one-line change.
// VITE_API_BASE_URL is empty in dev (Vite proxies /api) and set to the server URL for Capacitor builds.
const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? ''

export async function apiGet<T>(path: string): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, { headers: { Accept: 'application/json' } })
  if (!response.ok) {
    throw new Error(`GET ${path} failed: ${response.status} ${response.statusText}`)
  }
  return (await response.json()) as T
}
