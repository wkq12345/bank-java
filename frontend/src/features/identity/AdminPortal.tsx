import { useEffect, useRef, useState, type FormEvent } from 'react'
import { bankingApi, type Session } from './bankingApi'

const areas = [
  { title: 'Customers', path: '/customers', roles: ['ROLE_SUPPORT_READER', 'ROLE_SUPPORT_OPERATOR'] },
  { title: 'Accounts', path: '/accounts', roles: ['ROLE_SUPPORT_READER', 'ROLE_SUPPORT_OPERATOR'] },
  { title: 'Transactions', path: '/transactions', roles: ['ROLE_SUPPORT_READER', 'ROLE_SUPPORT_OPERATOR'] },
  { title: 'Reversals', path: '/payments', roles: ['ROLE_PAYMENTS_OPERATOR'] },
  { title: 'Risk monitoring', path: '/risk-cases', roles: ['ROLE_RISK_REVIEWER'] },
  { title: 'Reconciliation', path: '/reconciliation-runs', roles: ['ROLE_RECONCILIATION_READER', 'ROLE_RECONCILIATION_OPERATOR', 'ROLE_AUDITOR'] },
  { title: 'Audit log', path: '/audit-events', roles: ['ROLE_AUDITOR'] },
  { title: 'System monitoring', path: '/events', roles: ['ROLE_OPERATIONS'] },
] as const

export function AdminPortal({ session }: { session: Session }) {
  const allowed = areas.filter(area => area.roles.some(role => session.roles.includes(role)))
  const [active, setActive] = useState((allowed[0]?.path ?? '') as string)
  const [rows, setRows] = useState<Record<string, unknown>[]>([])
  const [message, setMessage] = useState('')
  const [working, setWorking] = useState(false)
  const [loading, setLoading] = useState(true)
  const [version, refresh] = useState(0)
  const pending = useRef(new Map<string, string>())
  const locked = useRef(false)

  useEffect(() => {
    if (!active) return
    let mounted = true
    setLoading(true)
    bankingApi<Record<string, unknown>[] | Record<string, unknown>>('/admin' + active)
      .then(data => { if (mounted) setRows(Array.isArray(data) ? data : [data]) })
      .catch(error => { if (mounted) setMessage(error.message) })
      .finally(() => { if (mounted) setLoading(false) })
    return () => { mounted = false }
  }, [active, version])

  if (!allowed.length) return null
  const permissions = new Set(session.roles)
  const support = permissions.has('ROLE_SUPPORT_OPERATOR')
  const statusAction = active === '/customers' || active === '/accounts'
  const review = active === '/risk-cases'
  const reverse = active === '/payments'
  const editable = (statusAction && support) || review || reverse

  async function action(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (locked.current) return
    locked.current = true
    const form = new FormData(event.currentTarget)
    const target = String(form.get('record') ?? '')
    const reason = String(form.get('reason') ?? '')
    const selection = String(form.get('status') ?? '')
    setWorking(true)
    setMessage('')
    try {
      if (active === '/reconciliation-runs') {
        await bankingApi('/admin/reconciliation-runs', session, 'POST')
      } else if (reverse) {
        const signature = JSON.stringify([target, reason])
        const reference = pending.current.get(signature) ?? crypto.randomUUID()
        pending.current.set(signature, reference)
        await bankingApi('/admin/payments/' + target + '/reversals', session, 'POST',
          { operationReference: reference, reason }, reference)
        pending.current.delete(signature)
      } else if (review) {
        await bankingApi('/admin/risk-cases/' + target, session, 'PATCH', { status: selection, reason })
      } else {
        await bankingApi('/admin' + active + '/' + target + '/status', session, 'PATCH',
          active === '/customers' ? { active: selection === 'active', reason } : { status: selection, reason })
      }
      setMessage('Action completed.')
      refresh(value => value + 1)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Request failed.')
    } finally {
      setWorking(false)
      locked.current = false
    }
  }

  const columns = Array.from(new Set(rows.flatMap(row => Object.keys(row))))
  const choices = review ? ['REVIEWED', 'DISMISSED', 'ESCALATED']
    : active === '/customers' ? ['active', 'inactive'] : ['ACTIVE', 'FROZEN', 'CLOSED']
  return (
    <section className="portal admin-portal" aria-labelledby="admin-title">
      <header className="portal-heading">
        <p className="section-label">Bank operations</p>
        <h1 id="admin-title">Administration</h1>
      </header>
      <nav className="portal-nav" aria-label="Administration">
        {allowed.map(area => <button key={area.path} type="button" aria-pressed={area.path === active} disabled={working}
          onClick={() => {
            if (area.path !== active) { setRows([]); setMessage(''); setLoading(true); setActive(area.path) }
          }}>{area.title}</button>)}
      </nav>
      <div className="portal-content">
      <div className="section-heading"><h2>{allowed.find(area => area.path === active)?.title}</h2>
        <button type="button" className="button-subtle" disabled={loading || working} onClick={() => {
          setMessage('')
          refresh(value => value + 1)
        }}>Refresh</button></div>
      {loading ? <p role="status">Loading records…</p> : rows.length === 0 ? <p className="empty-state">No records to display.</p> : <div className="table-scroll" tabIndex={0} aria-label="Results table" role="region">
        <table>
          <thead><tr>{columns.map(column => <th key={column} scope="col">{column.replaceAll('_', ' ')}</th>)}</tr></thead>
          <tbody>{rows.map((row, index) => <tr key={String(row.id ?? index)}>
            {columns.map(column => <td key={column}>{row[column] == null ? '—' : column === 'status' ?
              <span className="table-status">{String(row[column]).toLowerCase()}</span> : String(row[column])}</td>)}
          </tr>)}</tbody>
        </table>
      </div>}
      {editable && rows.length > 0 && <form onSubmit={action} className="bank-form">
        <label>Record<select name="record" required defaultValue=""><option value="" disabled>Select a record</option>
          {rows.map(row => <option key={String(row.id)} value={String(row.id)}>
            {String(row.display_name ?? row.label ?? row.id)}</option>)}
        </select></label>
        {!reverse && <label>New status<select name="status">{choices.map(choice =>
          <option key={choice} value={choice}>{choice}</option>)}</select></label>}
        <label>Reason<input name="reason" maxLength={240} required /></label>
        <button type="submit" disabled={working}>{reverse ? 'Reverse payment' : 'Save decision'}</button>
      </form>}
      {active === '/reconciliation-runs' && permissions.has('ROLE_RECONCILIATION_OPERATOR') &&
        <form onSubmit={action}><button type="submit" disabled={working}>Run reconciliation</button></form>}
      <p role="status">{message}</p>
      </div>
    </section>
  )
}
