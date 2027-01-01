// Thin fetch wrapper. All backend calls go through here, so adding the JWT later is a one-line change.
// VITE_API_BASE_URL is empty in dev (Vite proxies /api) and set to the server URL for Capacitor builds.
import { getAiModel } from '@/lib/aiModelChoice'

const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? ''

// Shape of the backend's RFC 9457 ProblemDetail error body (see com.morediv.shared.ApiExceptionHandler).
export type ProblemDetail = {
  status: number
  title?: string
  detail?: string
  errors?: Record<string, string> // field -> message, only on validation errors
}

// Thrown for any non-2xx response, so callers can read `status` and field `errors`.
export class ApiError extends Error {
  readonly status: number
  readonly problem?: ProblemDetail

  constructor(status: number, message: string, problem?: ProblemDetail) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
  }

  get fieldErrors(): Record<string, string> {
    return this.problem?.errors ?? {}
  }
}

/** Field -> message map from a failed request (empty if none). */
export function fieldErrorsOf(error: unknown): Record<string, string> {
  return error instanceof ApiError ? error.fieldErrors : {}
}

/** The message to show above a form, when the error isn't tied to a specific field. */
export function generalErrorOf(error: unknown): string | null {
  if (!error) return null
  if (Object.keys(fieldErrorsOf(error)).length > 0) return null
  return error instanceof Error ? error.message : 'Something went wrong'
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  // FormData (file uploads) is sent as-is: the browser sets the multipart Content-Type with its boundary.
  const isForm = body instanceof FormData
  const aiModel = getAiModel() // the model picked in the header; only the AI endpoints read it
  const response = await fetch(`${BASE_URL}${path}`, {
    method,
    headers: {
      Accept: 'application/json',
      ...(body !== undefined && !isForm && { 'Content-Type': 'application/json' }),
      ...(aiModel && { 'X-AI-Model': aiModel }),
    },
    body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
  })

  if (!response.ok) {
    const problem = await response.json().catch(() => undefined) as ProblemDetail | undefined
    const message = problem?.detail ?? `${method} ${path} failed: ${response.status} ${response.statusText}`
    throw new ApiError(response.status, message, problem)
  }
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

export const apiGet = <T>(path: string) => request<T>('GET', path)
export const apiPost = <T>(path: string, body: unknown) => request<T>('POST', path, body)
export const apiPut = <T>(path: string, body: unknown) => request<T>('PUT', path, body)
/** Uploads one file as multipart/form-data under the given field name. */
export function apiUpload<T>(path: string, file: File, field = 'file') {
  const form = new FormData()
  form.append(field, file)
  return request<T>('POST', path, form)
}
/** T is void for the usual 204; some deletes answer with the changed resource. */
export const apiDelete = <T = void>(path: string) => request<T>('DELETE', path)
