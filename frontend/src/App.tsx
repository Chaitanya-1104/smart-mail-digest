import { useEffect, useState } from 'react'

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

function App() {
  const [userEmail, setUserEmail] = useState('')
  const [summary, setSummary] = useState<Summary | null>(null)
  const [emails, setEmails] = useState<Email[]>([])
  const [aiSummary, setAiSummary] = useState('')
  const [search, setSearch] = useState('')
  const [loading, setLoading] = useState(false)
  const [message, setMessage] = useState('')

  async function loadDashboard() {
    setLoading(true)
    try {
      const params = userEmail ? `?userEmail=${encodeURIComponent(userEmail)}` : ''
      const [summaryRes, emailsRes] = await Promise.all([
        fetch(`/api/summary${params}`),
        fetch(`/api/emails${params}${params ? '&' : '?'}limit=50`),
      ])
      setSummary(await summaryRes.json())
      const emailPayload = await emailsRes.json()
      setEmails(emailPayload.emails ?? [])
    } catch {
      setMessage('Could not reach the Smart Mail API.')
    } finally {
      setLoading(false)
    }
  }

  async function generateAiSummary() {
    setLoading(true)
    try {
      const params = userEmail ? `?userEmail=${encodeURIComponent(userEmail)}` : ''
      const response = await fetch(`/api/summary/ai${params}`)
      const payload = await response.json()
      setAiSummary(payload.summary)
    } finally {
      setLoading(false)
    }
  }

  async function triggerDigest() {
    setLoading(true)
    const response = await fetch('/api/digest/trigger', { method: 'POST' })
    const payload = await response.json()
    setMessage(payload.message ?? 'Digest started')
    setLoading(false)
  }

  async function connectGmail() {
    if (!userEmail.trim()) {
      setMessage('Enter the mailbox email before connecting Gmail.')
      return
    }
    const response = await fetch(
      `/api/oauth/google/authorize?userEmail=${encodeURIComponent(userEmail.trim())}`)
    const payload = await response.json()
    window.location.href = payload.authorizationUrl
  }

  async function fetchGmail() {
    if (!userEmail.trim()) {
      setMessage('Enter the mailbox email before fetching Gmail.')
      return
    }
    setLoading(true)
    const response = await fetch(
      `/api/oauth/google/fetch?userEmail=${encodeURIComponent(userEmail.trim())}`)
    const payload = await response.json()
    setMessage(`Gmail fetch saved ${payload.saved ?? 0} new emails`)
    await loadDashboard()
  }

  async function runSearch() {
    if (!search.trim()) {
      await loadDashboard()
      return
    }
    setLoading(true)
    const response = await fetch(`/api/emails/search?q=${encodeURIComponent(search)}&limit=50`)
    const payload = await response.json()
    setEmails(payload.search_results ?? [])
    setLoading(false)
  }

  useEffect(() => {
    loadDashboard()
  }, [])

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
          <button className="primary" onClick={triggerDigest} disabled={loading}>
            Run digest
          </button>
        </header>

        {message && <div className="notice">{message}</div>}

        <section className="filter-row" id="integrations">
          <input
            aria-label="Mailbox email"
            value={userEmail}
            onChange={(event) => setUserEmail(event.target.value)}
            placeholder="you@company.com"
          />
          <button onClick={loadDashboard} disabled={loading}>Apply</button>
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
        </section>
      </section>
    </main>
  )
}

export default App
