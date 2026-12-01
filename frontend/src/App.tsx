import { useCallback, useEffect, useState, type FormEvent } from 'react'

type Email = {
  id: number
  subject: string
  sender: string
  body: string
  category: string
  importance: string
  direction: string
  receivedDate: string
}

type Summary = {
  total: number
  deployments: number
  important: number
  sent: number
  importantEmails: Array<{ subject: string; sender: string; importance: string }>
}

const EMAIL_PAGE_SIZE = 50

function App() {
  const [token, setToken] = useState(() => sessionStorage.getItem('smartmail-token') ?? '')
  const [userEmail, setUserEmail] = useState(() => sessionStorage.getItem('smartmail-email') ?? '')
  const [authMode, setAuthMode] = useState<'login' | 'register'>('login')
  const [password, setPassword] = useState('')
  const [imapPassword, setImapPassword] = useState('')
  const [registrationKey, setRegistrationKey] = useState('')
  const [authError, setAuthError] = useState('')
  const [summary, setSummary] = useState<Summary | null>(null)
  const [emails, setEmails] = useState<Email[]>([])
  const [nextEmailPage, setNextEmailPage] = useState(1)
  const [hasMoreEmails, setHasMoreEmails] = useState(false)
  const [activeSearch, setActiveSearch] = useState('')
  const [aiSummary, setAiSummary] = useState('')
  const [search, setSearch] = useState('')
  const [loading, setLoading] = useState(false)
  const [message, setMessage] = useState('')

  const apiFetch = useCallback(async (
    path: string,
    options: RequestInit = {},
    accessToken = token,
  ) => {
    const response = await fetch(path, {
      ...options,
      headers: {
        ...options.headers,
        ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      },
    })
    if (response.status === 401 && accessToken) {
      sessionStorage.removeItem('smartmail-token')
      sessionStorage.removeItem('smartmail-email')
      setToken('')
      setUserEmail('')
    }
    if (!response.ok) {
      const payload = await response.json().catch(() => ({}))
      throw new Error(payload.error ?? `Request failed (${response.status})`)
    }
    return response
  }, [token])

  async function authenticate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setAuthError('')
    try {
      const endpoint = authMode === 'login' ? '/api/auth/login' : '/api/auth/register'
      const body = authMode === 'login'
        ? { email: userEmail, password }
        : { email: userEmail, password, imapPassword, registrationKey }
      const response = await fetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      })
      const payload = await response.json()
      if (!response.ok) throw new Error(payload.error ?? 'Authentication failed')
      sessionStorage.setItem('smartmail-token', payload.token)
      sessionStorage.setItem('smartmail-email', payload.email)
      setToken(payload.token)
      setUserEmail(payload.email)
      setPassword('')
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'Authentication failed')
    }
  }

  function signOut() {
    sessionStorage.removeItem('smartmail-token')
    sessionStorage.removeItem('smartmail-email')
    setToken('')
    setUserEmail('')
    setSummary(null)
    setEmails([])
    setHasMoreEmails(false)
  }

  const loadDashboard = useCallback(async () => {
    if (!token) return
    setLoading(true)
    try {
      const [summaryRes, emailsRes] = await Promise.all([
        apiFetch('/api/summary'),
        apiFetch(`/api/emails?limit=${EMAIL_PAGE_SIZE}&page=0`),
      ])
      setSummary(await summaryRes.json())
      const emailPayload = await emailsRes.json()
      setEmails(emailPayload.emails ?? [])
      setNextEmailPage((emailPayload.page ?? 0) + 1)
      setHasMoreEmails(emailPayload.hasNext ?? false)
      setActiveSearch('')
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not reach the Smart Mail API.')
    } finally {
      setLoading(false)
    }
  }, [apiFetch, token])

  async function generateAiSummary() {
    setLoading(true)
    try {
      const response = await apiFetch('/api/summary/ai')
      const payload = await response.json()
      setAiSummary(payload.summary)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Summary generation failed.')
    } finally {
      setLoading(false)
    }
  }

  async function triggerDigest() {
    setLoading(true)
    try {
      const response = await apiFetch('/api/digest/trigger', { method: 'POST' })
      const payload = await response.json()
      setMessage(payload.message ?? 'Digest started')
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Digest trigger failed.')
    } finally {
      setLoading(false)
    }
  }

  async function connectGmail() {
    try {
      const response = await apiFetch('/api/oauth/google/authorize')
      const payload = await response.json()
      window.location.href = payload.authorizationUrl
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Gmail authorization failed.')
    }
  }

  async function fetchGmail() {
    setLoading(true)
    try {
      const response = await apiFetch('/api/oauth/google/fetch', { method: 'POST' })
      const payload = await response.json()
      setMessage(`Gmail fetch saved ${payload.saved ?? 0} new emails`)
      await loadDashboard()
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Gmail fetch failed.')
    } finally {
      setLoading(false)
    }
  }

  async function runSearch() {
    if (!search.trim()) {
      setActiveSearch('')
      await loadDashboard()
      return
    }
    setLoading(true)
    try {
      const query = search.trim()
      const response = await apiFetch(
        `/api/emails/search?q=${encodeURIComponent(query)}&limit=${EMAIL_PAGE_SIZE}&page=0`,
      )
      const payload = await response.json()
      setEmails(payload.search_results ?? [])
      setNextEmailPage((payload.page ?? 0) + 1)
      setHasMoreEmails(payload.hasNext ?? false)
      setActiveSearch(query)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Search failed.')
    } finally {
      setLoading(false)
    }
  }

  async function loadMoreEmails() {
    setLoading(true)
    try {
      const endpoint = activeSearch
        ? `/api/emails/search?q=${encodeURIComponent(activeSearch)}&limit=${EMAIL_PAGE_SIZE}&page=${nextEmailPage}`
        : `/api/emails?limit=${EMAIL_PAGE_SIZE}&page=${nextEmailPage}`
      const response = await apiFetch(endpoint)
      const payload = await response.json()
      const pageEmails = activeSearch ? payload.search_results : payload.emails
      setEmails((currentEmails) => [...currentEmails, ...(pageEmails ?? [])])
      setNextEmailPage((payload.page ?? nextEmailPage) + 1)
      setHasMoreEmails(payload.hasNext ?? false)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not load more emails.')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    if (!token) return
    const timer = window.setTimeout(() => { void loadDashboard() }, 0)
    return () => window.clearTimeout(timer)
  }, [loadDashboard, token])

  if (!token) {
    return (
      <main className="auth-page">
        <form className="auth-card" onSubmit={authenticate}>
          <div className="brand"><span>SM</span> SmartMail</div>
          <p className="eyebrow">Secure workspace</p>
          <h1>{authMode === 'login' ? 'Welcome back' : 'Create your account'}</h1>
          <label>Email address<input type="email" autoComplete="email" required value={userEmail}
            onChange={(event) => setUserEmail(event.target.value)} /></label>
          <label>Password<input type="password" autoComplete={authMode === 'login' ? 'current-password' : 'new-password'}
            minLength={12} required value={password}
            onChange={(event) => setPassword(event.target.value)} /></label>
          {authMode === 'register' && <>
            <label>Invitation key<input type="password" required value={registrationKey}
              onChange={(event) => setRegistrationKey(event.target.value)} /></label>
            <label>IMAP password <span className="optional">(optional)</span><input type="password"
              value={imapPassword} onChange={(event) => setImapPassword(event.target.value)} /></label>
          </>}
          {authError && <p className="auth-error">{authError}</p>}
          <button className="primary" type="submit">
            {authMode === 'login' ? 'Sign in' : 'Register'}
          </button>
          <button className="auth-toggle" type="button" onClick={() => {
            setAuthError('')
            setAuthMode(authMode === 'login' ? 'register' : 'login')
          }}>
            {authMode === 'login' ? 'Have an invitation? Create an account' : 'Already registered? Sign in'}
          </button>
        </form>
      </main>
    )
  }

  return (
    <main className="app-shell">
      <aside className="sidebar">
        <div className="brand"><span>SM</span> SmartMail</div>
        <nav>
          <button className="nav-active">Overview</button>
          <button onClick={() => document.querySelector('#emails')?.scrollIntoView({ behavior: 'smooth' })}>
            Emails
          </button>
          <button onClick={() => document.querySelector('#integrations')?.scrollIntoView({ behavior: 'smooth' })}>
            Integrations
          </button>
        </nav>
      </aside>

      <section className="content">
        <header className="topbar">
          <div>
            <p className="eyebrow">Workspace</p>
            <h1>Email intelligence</h1>
          </div>
          <div className="account-actions">
            <span>{userEmail}</span>
            <button onClick={signOut}>Sign out</button>
            <button className="primary" onClick={triggerDigest} disabled={loading}>Run digest</button>
          </div>
        </header>

        {message && <div className="notice">{message}</div>}

        <section className="filter-row" id="integrations">
          <button onClick={connectGmail} disabled={loading}>Connect Gmail</button>
          <button onClick={fetchGmail} disabled={loading}>Fetch Gmail</button>
        </section>

        <section className="metrics">
          <article><p>Total emails</p><strong>{summary?.total ?? 0}</strong></article>
          <article><p>Important</p><strong>{summary?.important ?? 0}</strong></article>
          <article><p>Deployments</p><strong>{summary?.deployments ?? 0}</strong></article>
          <article><p>Sent</p><strong>{summary?.sent ?? 0}</strong></article>
        </section>

        <section className="grid">
          <article className="panel ai-panel">
            <div className="panel-heading">
              <div>
                <p className="eyebrow">AI brief</p>
                <h2>Daily summary</h2>
              </div>
              <button onClick={generateAiSummary} disabled={loading}>Generate</button>
            </div>
            <p className="ai-summary">
              {aiSummary || 'Generate an AI or deterministic summary of your recent mail.'}
            </p>
          </article>

          <article className="panel">
            <p className="eyebrow">Priority queue</p>
            <h2>Needs attention</h2>
            <div className="priority-list">
              {(summary?.importantEmails ?? []).slice(0, 5).map((email, index) => (
                <div className="priority-item" key={`${email.subject}-${index}`}>
                  <span className={`badge ${email.importance.toLowerCase()}`}>{email.importance}</span>
                  <div><strong>{email.subject}</strong><small>{email.sender}</small></div>
                </div>
              ))}
              {(summary?.importantEmails?.length ?? 0) === 0 && (
                <p className="muted">No important emails in this period.</p>
              )}
            </div>
          </article>
        </section>

        <section className="panel email-panel" id="emails">
          <div className="panel-heading">
            <div>
              <p className="eyebrow">Inbox intelligence</p>
              <h2>Recent emails</h2>
            </div>
            <div className="search">
              <input
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                onKeyDown={(event) => event.key === 'Enter' && runSearch()}
                placeholder="Search mail"
              />
              <button onClick={runSearch}>Search</button>
            </div>
          </div>
          <div className="email-list">
            {emails.map((email) => (
              <article className="email-row" key={email.id}>
                <span className={`badge ${email.importance.toLowerCase()}`}>{email.importance}</span>
                <div className="email-main">
                  <strong>{email.subject}</strong>
                  <small>{email.sender}</small>
                </div>
                <span className="category">{email.category.replaceAll('_', ' ')}</span>
                <time>{email.receivedDate?.replace('T', ' ').slice(0, 16)}</time>
              </article>
            ))}
            {emails.length === 0 && <p className="muted">No emails found for this filter.</p>}
          </div>
          {hasMoreEmails && (
            <button onClick={loadMoreEmails} disabled={loading}>
              {loading ? 'Loading...' : 'Load more'}
            </button>
          )}
        </section>
      </section>
    </main>
  )
}

export default App
