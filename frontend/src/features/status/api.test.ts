import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchServiceHealth } from './api'

describe('fetchServiceHealth', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('reads the health contract and passes along the abort signal', async () => {
    const health = { status: 'UP', currency: 'MYR', simulated: true }
    const fetchMock = vi.fn().mockResolvedValue(Response.json(health))
    vi.stubGlobal('fetch', fetchMock)
    const { signal } = new AbortController()

    await expect(fetchServiceHealth(signal)).resolves.toEqual(health)
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/health', { signal })
  })

  it('rejects an unavailable or unexpected response', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(new Response(null, { status: 503 }))
      .mockResolvedValueOnce(Response.json({ status: 'UP' })))
    const { signal } = new AbortController()

    await expect(fetchServiceHealth(signal)).rejects.toThrow('Health request failed')
    await expect(fetchServiceHealth(signal)).rejects.toThrow('Unexpected health response')
  })
})
