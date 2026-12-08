import { useEffect, useRef, useState, type FormEvent } from 'react'
import { bankingApi, type Session } from './bankingApi'

type Account = { id: string; label: string; balance: string; status: string; transferReference: string; version: number }
type Transaction = { id: string; type: string; amount: string; postedAt: string }
type Notice = { id: string; transactionId: string; createdAt: string; readAt: string | null }
type Merchant = { id: string; displayName: string }
const views = ['Accounts', 'Moves', 'Payments', 'Transactions', 'Statements', 'Notifications', 'Settings'] as const
type View = typeof views[number]
type Movement = 'deposit' | 'withdrawal' | 'transfer'
type Review = {
  path: string
  body: Record<string, string>
  key: string
  signature: string
  action: string
  account: string
  destination: string
}

const viewNames: Record<View, string> = {
  Accounts: 'Accounts', Moves: 'Move money', Payments: 'Payments', Transactions: 'Transactions',
  Statements: 'Statements', Notifications: 'Notifications', Settings: 'Settings',
}
const date = new Intl.DateTimeFormat('en-MY', { dateStyle: 'medium', timeStyle: 'short' })

function Activity({ items }: { items: Transaction[] }) {
  if (!items.length) return <p className="empty-state">No transactions yet.</p>
  return <ul className="activity-list">{items.map(item => <li key={item.id}>
    <span className="activity-icon" aria-hidden="true">{item.type === 'DEPOSIT' || item.type === 'REVERSAL' ? '↓' : '↗'}</span>
    <div><strong>{item.type.charAt(0) + item.type.slice(1).toLowerCase()}</strong>
      <time dateTime={item.postedAt}>{date.format(new Date(item.postedAt))}</time></div>
    <strong className="activity-amount">{item.amount} MYR</strong>
  </li>)}</ul>
}

export function CustomerPortal({ session }: { session: Session }) {
  const [view, setView] = useState<View>('Accounts')
  const [accounts, setAccounts] = useState<Account[]>([])
  const [merchants, setMerchants] = useState<Merchant[]>([])
  const [history, setHistory] = useState<Transaction[]>([])
  const [notices, setNotices] = useState<Notice[]>([])
  const [profile, setProfile] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [kind, setKind] = useState<Movement>('deposit')
  const [review, setReview] = useState<Review | null>(null)
  const [accountsLoading, setAccountsLoading] = useState(true)
  const [historyLoading, setHistoryLoading] = useState(true)
  const [statementUrl, setStatementUrl] = useState('')
  const keys = useRef(new Map<string, string>())
  const inFlight = useRef(false)

  useEffect(() => {
    let mounted = true
    bankingApi<Account[]>('/accounts').then(items => { if (mounted) setAccounts(items) })
      .catch(error => { if (mounted) setMessage(error.message) })
      .finally(() => { if (mounted) setAccountsLoading(false) })
    return () => { mounted = false }
  }, [])

  useEffect(() => {
    let mounted = true
    const load = async () => {
      if (view === 'Payments') {
        const data = await bankingApi<Merchant[]>('/merchants')
        if (mounted) setMerchants(data)
      } else if (view === 'Accounts' || view === 'Transactions') {
        const limit = view === 'Accounts' ? 5 : 50
        const data = await bankingApi<{ items: Transaction[] }>('/transactions?limit=' + limit)
        if (mounted) setHistory(data.items)
      } else if (view === 'Notifications') {
        const data = await bankingApi<Notice[]>('/notifications')
        if (mounted) setNotices(data)
      } else if (view === 'Settings') {
        const data = await bankingApi<{ displayName: string }>('/customers/me')
        if (mounted) setProfile(data.displayName)
      }
    }
    if (view === 'Accounts' || view === 'Transactions') setHistoryLoading(true)
    load().catch(error => {
      if (mounted) setMessage(view === 'Settings' ? 'Enter a display name to set up your profile.' : error.message)
    }).finally(() => { if (mounted) setHistoryLoading(false) })
    return () => { mounted = false }
  }, [view])

  async function perform(action: () => Promise<void>, success: string) {
    if (inFlight.current) return
    inFlight.current = true
    setBusy(true)
    setMessage('')
    try {
      await action()
      setMessage(success)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Request failed.')
    } finally {
      inFlight.current = false
      setBusy(false)
    }
  }

  function change(view: View, movement?: Movement) {
    setMessage('')
    setReview(null)
    if (movement) setKind(movement)
    setView(view)
  }

  function move(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const sourceAccountId = String(form.get('account'))
    const amount = String(form.get('amount'))
    const currency = 'MYR'
    const action = view === 'Payments' ? 'payment' : kind
    const selection = String(form.get('destination') ?? '')
    const signature = JSON.stringify([action, sourceAccountId, amount, selection])
    const key = keys.current.get(signature) ?? crypto.randomUUID()
    keys.current.set(signature, key)
    let path = '/accounts/' + sourceAccountId + (kind === 'withdrawal' ? '/withdrawals' : '/deposits')
    const body: Record<string, string> = { amount, currency, operationReference: key }
    if (action === 'transfer') {
      path = '/transfers'
      Object.assign(body, { sourceAccountId, destinationReference: selection })
    } else if (action === 'payment') {
      path = '/payments'
      Object.assign(body, { sourceAccountId, merchantId: selection })
    }
    setMessage('')
    setReview({ path, body, key, signature, action,
      account: accounts.find(account => account.id === sourceAccountId)?.label ?? 'Selected account',
      destination: action === 'payment' ? (merchants.find(merchant => merchant.id === selection)?.displayName ?? selection) : selection,
    })
  }

  function confirmMovement() {
    if (!review) return
    void perform(async () => {
      await bankingApi(review.path, session, 'POST', review.body, review.key)
      keys.current.delete(review.signature)
      setReview(null)
      void bankingApi<Account[]>('/accounts').then(setAccounts).catch(() => undefined)
    }, 'Transaction completed.')
  }

  function prepareStatement(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const query = new URLSearchParams({ from: String(data.get('from')), to: String(data.get('to')) })
    setStatementUrl('/api/v1/accounts/' + String(data.get('account')) + '/statements?' + query)
  }

  const accountSelect = (
    <label>Account
      <select name="account" required defaultValue="">
        <option value="" disabled>Select an account</option>
        {accounts.map(account => <option key={account.id} value={account.id}>{account.label} · {account.balance} MYR</option>)}
      </select>
    </label>
  )

  return (
    <section className="portal" aria-labelledby="customer-title">
      <header className="portal-heading">
        <p className="section-label">Personal banking</p>
        <h1 id="customer-title">Customer banking</h1>
      </header>
      <nav className="portal-nav" aria-label="Customer banking">
        {views.map(item => <button key={item} type="button" aria-pressed={item === view} disabled={busy}
          onClick={() => change(item)}>{viewNames[item]}</button>)}
      </nav>
      <div className="portal-content">
      {view !== 'Accounts' && <div className="section-heading"><h2>{viewNames[view]}</h2>
        {view === 'Notifications' && <button type="button" className="button-subtle" disabled={busy}
          onClick={() => void perform(async () => {
            setNotices(await bankingApi<Notice[]>('/notifications'))
          }, 'Notifications refreshed.')}>Refresh</button>}
      </div>}
      {view === 'Accounts' && <>
        <div className="section-heading"><h2>Your accounts</h2>
        <button type="button" className="button-subtle" disabled={busy} onClick={() => void perform(async () => {
          await bankingApi('/accounts', session, 'POST')
          setAccounts(await bankingApi<Account[]>('/accounts'))
        }, 'Account opened.')}>Open account</button></div>
        {accountsLoading ? <p role="status">Loading accounts…</p> : accounts.length === 0 &&
          <p className="empty-state">Set your display name in Settings before opening the first account.</p>}
        <ul className="account-grid">{accounts.map(account => <li key={account.id} className="account-card">
          <div className="account-header"><strong>{account.label}</strong><span className="account-status">{account.status.toLowerCase()}</span></div>
          <p className="account-label">Available balance</p>
          <p className="account-balance"><span>{account.balance}</span> MYR</p>
          <details><summary>Account details</summary>
          <p>Transfer reference<br /><code>{account.transferReference}</code></p>
          {account.status === 'ACTIVE' && <button type="button" className="button-subtle" disabled={busy} onClick={() => void perform(async () => {
            await bankingApi('/accounts/' + account.id + '/freeze', session, 'POST')
            setAccounts(await bankingApi<Account[]>('/accounts'))
          }, 'Account frozen.')}>Freeze {account.label}</button>}
          </details>
        </li>)}</ul>
        <div className="quick-actions" aria-label="Quick actions">
          <button type="button" onClick={() => change('Moves', 'transfer')}><span aria-hidden="true">↗</span> Transfer</button>
          <button type="button" onClick={() => change('Payments')}><span aria-hidden="true">◎</span> Pay merchant</button>
          <button type="button" onClick={() => change('Moves', 'deposit')}><span aria-hidden="true">＋</span> Deposit</button>
          <button type="button" onClick={() => change('Statements')}><span aria-hidden="true">≡</span> Get statement</button>
        </div>
        <div className="section-heading"><h2>Recent activity</h2><button type="button" className="text-button" onClick={() => change('Transactions')}>View all activity</button></div>
        {historyLoading ? <p role="status">Loading activity…</p> : <Activity items={history} />}
      </>}
      {(view === 'Moves' || view === 'Payments') && <form onSubmit={move} className="bank-form" hidden={!!review}>
        {view === 'Moves' && <label>Movement<select value={kind} onChange={event => setKind(event.target.value as Movement)}>
          <option value="deposit">Deposit</option><option value="withdrawal">Withdraw</option><option value="transfer">Transfer</option>
        </select></label>}
        {accountSelect}
        {view === 'Moves' && kind === 'transfer' && <label>Destination transfer reference<input name="destination" required /></label>}
        {view === 'Payments' && <label>Merchant<select name="destination" required defaultValue="">
          <option value="" disabled>Select a merchant</option>
          {merchants.map(merchant => <option key={merchant.id} value={merchant.id}>{merchant.displayName}</option>)}
        </select></label>}
        <label>Amount in MYR<input name="amount" inputMode="decimal" pattern="[0-9]+([.][0-9]{1,2})?" required /></label>
        <button type="submit" disabled={busy}>Submit {view === 'Payments' ? 'payment' : kind}</button>
      </form>}
      {review && <section className="review-card" aria-labelledby="review-title">
        <h3 id="review-title">Review {review.action}</h3>
        <dl><div><dt>Amount</dt><dd>{review.body.amount} MYR</dd></div>
          <div><dt>Account</dt><dd>{review.account}</dd></div>
          {review.destination && <div><dt>Destination</dt><dd>{review.destination}</dd></div>}</dl>
        <div className="review-actions">
          <button type="button" className="button-subtle" disabled={busy} onClick={() => setReview(null)}>Edit details</button>
          <button type="button" disabled={busy} onClick={confirmMovement}>Confirm {review.action}</button>
        </div>
      </section>}
      {view === 'Transactions' && (historyLoading ? <p role="status">Loading activity…</p> : <Activity items={history} />)}
      {view === 'Statements' && <form onSubmit={prepareStatement}>
        {accountSelect}
        <label>Start date<input name="from" type="date" required /></label>
        <label>End date (exclusive)<input name="to" type="date" required /></label>
        <button type="submit">Prepare statement</button>
        {statementUrl && <a href={statementUrl}>Download CSV statement</a>}
      </form>}
      {view === 'Notifications' && (notices.length === 0 ? <p>No notifications yet.</p> :
        <ul>{notices.map(item => <li key={item.id} className="account-item">
          Transaction posted · {item.createdAt}
          {item.readAt ? <span> · Read</span> : <button type="button" disabled={busy} onClick={() => void perform(async () => {
            await bankingApi('/notifications/' + item.id + '/read', session, 'PUT')
            setNotices(await bankingApi<Notice[]>('/notifications'))
          }, 'Notification marked as read.')}>Mark as read</button>}
        </li>)}</ul>)}
      {view === 'Settings' && <form onSubmit={event => {
        event.preventDefault()
        void perform(async () => {
          await bankingApi('/customers/me', session, 'PUT', { displayName: profile })
        }, 'Profile saved.')
      }}>
        <label>Display name<input value={profile} onChange={event => setProfile(event.target.value)} maxLength={100} required /></label>
        <button type="submit" disabled={busy}>Save profile</button>
      </form>}
      <p role="status">{message}</p>
      </div>
    </section>
  )
}
