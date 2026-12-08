export type ServiceHealth = {
  status: 'UP'
  currency: 'MYR'
  simulated: true
}

function isServiceHealth(value: unknown): value is ServiceHealth {
  return typeof value === 'object' && value !== null &&
    'status' in value && value.status === 'UP' &&
    'currency' in value && value.currency === 'MYR' &&
    'simulated' in value && value.simulated === true
}

export async function fetchServiceHealth(signal: AbortSignal): Promise<ServiceHealth> {
  const response = await fetch('/api/v1/health', { signal })
  if (!response.ok) throw new Error('Health request failed')

  const value: unknown = await response.json()
  if (!isServiceHealth(value)) throw new Error('Unexpected health response')
  return value
}
