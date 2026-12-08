import { useEffect, useState } from 'react'
import { CustomerPortal } from './CustomerPortal'
import { AdminPortal } from './AdminPortal'
import type { Session } from './bankingApi'

export function SessionPanel() {
  const [session, setSession] = useState<Session | null>()
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetch('/api/v1/session', { signal: AbortSignal.any([controller.signal, AbortSignal.timeout(8000)]) })
      .then(async (response) => {
        if (response.status === 401 || response.status === 403) return null
        if (!response.ok) throw new Error('Session check failed')
        return (await response.json()) as Session
      })
      .then((current) => {
        if (!controller.signal.aborted) setSession(current)
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true)
      })
    return () => controller.abort()
  }, [attempt])

  if (!session) {
    return (
      <section className="welcome" aria-labelledby="welcome-title">
        <div className="welcome-copy">
          <p className="section-label">bank-java online banking</p>
          <h1 id="welcome-title">Your banking,<br />in one place.</h1>
          <p>Manage your accounts, transfer funds and track payments from one dashboard.</p>
          <div className="welcome-actions">
            <a className="button button-gold" href="/oauth2/authorization/keycloak">Sign in or register <span aria-hidden="true">↗</span></a>
            {failed && <button type="button" className="button-subtle" onClick={() => {
              setFailed(false)
              setAttempt(value => value + 1)
            }}>Retry session check</button>}
          </div>
          {failed && <p role="status">Sign-in status is unavailable.</p>}
        </div>
        <div className="welcome-art" aria-hidden="true">
          <div className="orbit orbit-outer" /><div className="orbit orbit-inner" />
          <div className="preview-card preview-back" />
          <div className="preview-card preview-front">
            <div className="preview-brand"><span className="brand-mark">B</span>bank-java</div>
            <div className="preview-chip" />
            <div className="preview-bottom"><span>BANK-JAVA ACCOUNT</span><strong>MYR</strong></div>
          </div>
        </div>
      </section>
    )
  }
  return (
    <>
      <section className="session-bar" aria-labelledby="session-heading">
        <h2 id="session-heading">Signed in</h2>
        <form action="/logout" method="post">
          <input type="hidden" name={session.csrfParameter} value={session.csrfToken} />
          <button type="submit" className="button-subtle">Sign out</button>
        </form>
      </section>
      {session.roles.includes('ROLE_CUSTOMER') && <CustomerPortal session={session} />}
      <AdminPortal session={session} />
    </>
  )
}
