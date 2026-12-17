export type Session = {
  id: string
  roles: string[]
  csrfParameter: string
  csrfToken: string
}

export class BankingApiError extends Error {
  constructor(message: string, readonly status: number) {
    super(message)
  }
}

export async function bankingApi<T>(path: string, session?: Session, method = 'GET',
  value?: unknown, key?: string): Promise<T> {
  const headers = new Headers()
  if (value !== undefined) headers.set('Content-Type', 'application/json')
  if (session && method !== 'GET') headers.set('X-CSRF-TOKEN', session.csrfToken)
  if (key) headers.set('Idempotency-Key', key)

  const response = await fetch('/api/v1' + path, {
    method, headers, body: value === undefined ? undefined : JSON.stringify(value),
    signal: AbortSignal.timeout(12_000),
  })
  if (response.status === 204) return undefined as T
  const data = await response.json().catch(() => null)
  if (!response.ok) {
    const detail = data?.detail ?? data?.rejectionCode?.replaceAll('_', ' ')
    throw new BankingApiError(detail || (response.status === 403 ? 'Access denied.' : 'The request could not be completed.'), response.status)
  }
  return data as T
}
