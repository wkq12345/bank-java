import { useEffect, useState } from 'react'
import { fetchServiceHealth, type ServiceHealth } from '../features/status/api'
import { SessionPanel } from '../features/identity/SessionPanel'

type ViewState =
  | { phase: 'loading' }
  | { phase: 'ready'; health: ServiceHealth }
  | { phase: 'unavailable' }

export function App() {
  const [theme, setTheme] = useState<'light' | 'dark'>(() =>
    localStorage.getItem('bank-java-theme') === 'dark' ? 'dark' : 'light',
  )
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<ViewState>({ phase: 'loading' })

  useEffect(() => {
    document.documentElement.dataset.theme = theme
    localStorage.setItem('bank-java-theme', theme)
  }, [theme])

  useEffect(() => {
    const controller = new AbortController()
    const timeout = AbortSignal.timeout(5000)
    fetchServiceHealth(AbortSignal.any([controller.signal, timeout]))
      .then((health) => {
        if (!controller.signal.aborted) setState({ phase: 'ready', health })
      })
      .catch(() => {
        if (!controller.signal.aborted) setState({ phase: 'unavailable' })
      })
    return () => controller.abort()
  }, [attempt])

  function checkAgain() {
    setState({ phase: 'loading' })
    setAttempt((previous) => previous + 1)
  }

  return (
    <>
      <header className="masthead">
        <div className="page-width masthead-inner">
          <a className="wordmark" href="/" aria-label="bank-java home"><span className="brand-mark" aria-hidden="true">B</span>bank-java</a>
          <button type="button" className="theme-toggle" aria-pressed={theme === 'dark'}
            onClick={() => setTheme(current => current === 'light' ? 'dark' : 'light')}>
            Dark mode
          </button>
        </div>
      </header>
      <main className="page-width">
        <SessionPanel />
      </main>
      <footer className="page-width footer">
        <div className="service-status">
          <span role="status">
            <span className={'status-dot ' + state.phase} aria-hidden="true" />
            {state.phase === 'ready' ? 'Operational' : state.phase === 'loading' ? 'Checking service' : 'Service unavailable'}
          </span>
          <button type="button" className="text-button" onClick={checkAgain} disabled={state.phase === 'loading'}>Check again</button>
        </div>
      </footer>
    </>
  )
}
