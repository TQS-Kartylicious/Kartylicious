import { useEffect, useState } from 'react'
import {
  assignMaintenanceTicket,
  closeMaintenanceTicket,
  createMaintenanceTicket,
  getFaults,
} from '../api/faultsApi.js'
import { getManagedHubs } from '../api/fleetApi.js'
import { useAuth } from '../auth/AuthContext.jsx'

const emptyTicket = { kartId: '', problemDescription: '', priority: 'NORMAL' }

function statusSlug(status) {
  return String(status || '').toLowerCase()
}

export default function OperatorMaintenance() {
  const { token, user } = useAuth()
  const [records, setRecords] = useState(null)
  const [ticketForm, setTicketForm] = useState(emptyTicket)
  const [technicianSelections, setTechnicianSelections] = useState({})
  const [resolutionDescriptions, setResolutionDescriptions] = useState({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  async function loadRecords() {
    const [reports, tickets, hubs, technicians] = await Promise.all([
      getFaults('/api/fault-reports', token),
      getFaults('/api/maintenance-tickets', token),
      getManagedHubs(token),
      getFaults('/api/maintenance-technicians', token),
    ])
    setRecords({ reports, tickets, hubs, technicians })
  }

  useEffect(() => {
    let current = true
    Promise.all([
      getFaults('/api/fault-reports', token),
      getFaults('/api/maintenance-tickets', token),
      getManagedHubs(token),
      getFaults('/api/maintenance-technicians', token),
    ])
      .then(([reports, tickets, hubs, technicians]) => {
        if (current) setRecords({ reports, tickets, hubs, technicians })
      })
      .catch((loadError) => {
        if (current) setError(loadError.message)
      })
    return () => {
      current = false
    }
  }, [token])

  async function applyChange(operation) {
    setBusy(true)
    setMessage('')
    setError('')
    try {
      const result = await operation()
      setMessage(result.message)
      await loadRecords()
    } catch (failure) {
      setError(failure.message)
    } finally {
      setBusy(false)
    }
  }

  function submitTicket(event) {
    event.preventDefault()
    if (!ticketForm.problemDescription.trim()) {
      setError('Problem description is required.')
      setMessage('')
      return
    }
    applyChange(async () => {
      const result = await createMaintenanceTicket(
        {
          ...ticketForm,
          problemDescription: ticketForm.problemDescription.trim(),
        },
        token,
      )
      setTicketForm(emptyTicket)
      return result
    })
  }

  function submitResolution(event, ticket) {
    event.preventDefault()
    const resolutionDescription = resolutionDescriptions[ticket.id] || ''
    if (!resolutionDescription.trim()) {
      setError('Resolution description is required.')
      setMessage('')
      return
    }
    applyChange(async () => {
      const result = await closeMaintenanceTicket(ticket.id, resolutionDescription.trim(), token)
      setResolutionDescriptions((current) => ({ ...current, [ticket.id]: '' }))
      return result
    })
  }

  if (error && !records) {
    return (
      <section className="panel maintenance-panel" aria-labelledby="maintenance-title">
        <div className="panel__head">
          <div>
            <p className="eyebrow">SERVICE OPERATOR</p>
            <h2 id="maintenance-title">Maintenance</h2>
          </div>
        </div>
        <p className="alert alert--error" role="alert">
          {error}
        </p>
      </section>
    )
  }
  if (!records) {
    return (
      <section className="panel maintenance-panel" aria-labelledby="maintenance-title">
        <div className="panel__head">
          <div>
            <p className="eyebrow">SERVICE OPERATOR</p>
            <h2 id="maintenance-title">Maintenance</h2>
          </div>
        </div>
        <p className="muted" role="status">
          Loading maintenance records…
        </p>
      </section>
    )
  }

  const karts = records.hubs.flatMap((hub) => hub.karts)
  const techniciansById = new Map(
    records.technicians.map((technician) => [technician.id, technician.username]),
  )

  return (
    <section className="panel maintenance-panel" aria-labelledby="maintenance-title">
      <div className="panel__head">
        <div>
          <p className="eyebrow">SERVICE OPERATOR</p>
          <h2 id="maintenance-title">Maintenance</h2>
        </div>
      </div>

      {message && (
        <p className="alert alert--success" role="status">
          {message}
        </p>
      )}
      {error && (
        <p className="alert alert--error" role="alert">
          {error}
        </p>
      )}

      <form
        className="card form-grid"
        aria-labelledby="ticket-form-title"
        noValidate
        onSubmit={submitTicket}
      >
        <h3 id="ticket-form-title">Create maintenance ticket</h3>
        <div className="form-grid__row">
          <div className="form-field">
            <label htmlFor="ticket-kart">Mini-kart</label>
            <select
              id="ticket-kart"
              value={ticketForm.kartId}
              onChange={(event) =>
                setTicketForm((current) => ({ ...current, kartId: event.target.value }))
              }
              required
            >
              <option value="">Choose a mini-kart</option>
              {karts.map((kart) => (
                <option key={kart.id} value={kart.id}>
                  {kart.id} · {kart.status.replaceAll('_', ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="ticket-priority">Priority</label>
            <select
              id="ticket-priority"
              value={ticketForm.priority}
              onChange={(event) =>
                setTicketForm((current) => ({ ...current, priority: event.target.value }))
              }
              required
            >
              <option value="LOW">Low</option>
              <option value="NORMAL">Normal</option>
              <option value="HIGH">High</option>
              <option value="CRITICAL">Critical</option>
            </select>
          </div>
        </div>
        <div className="form-field">
          <label htmlFor="ticket-description">Problem description</label>
          <textarea
            id="ticket-description"
            value={ticketForm.problemDescription}
            onChange={(event) =>
              setTicketForm((current) => ({
                ...current,
                problemDescription: event.target.value,
              }))
            }
            maxLength={2000}
            rows={3}
          />
        </div>
        <div className="form-actions">
          <button className="btn btn--primary" type="submit" disabled={busy || karts.length === 0}>
            Create ticket
          </button>
        </div>
      </form>

      <div className="maintenance-grid">
        <section className="maintenance-column" aria-labelledby="fault-reports-title">
          <div className="section-subhead">
            <h3 id="fault-reports-title">Fault reports</h3>
            <span className="count-chip">{records.reports.length}</span>
          </div>
          {records.reports.length === 0 ? (
            <p className="muted">No fault reports.</p>
          ) : (
            <ul className="ticket-list">
              {records.reports.map((report) => (
                <li className="report-card" key={report.id}>
                  <div className="report-card__top">
                    <strong>{report.kartId}</strong>
                    <span
                      className={`status-pill status-pill--${report.category === 'CRITICAL' ? 'critical' : 'normal'}`}
                    >
                      {report.category}
                    </span>
                  </div>
                  <p className="muted">{report.description}</p>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="maintenance-column" aria-labelledby="maintenance-tickets-title">
          <div className="section-subhead">
            <h3 id="maintenance-tickets-title">Maintenance tickets</h3>
            <span className="count-chip">
              {records.tickets.length} {records.tickets.length === 1 ? 'ticket' : 'tickets'}
            </span>
          </div>
          {records.tickets.length === 0 ? (
            <p className="muted">No maintenance tickets.</p>
          ) : (
            <ul className="ticket-list">
              {records.tickets.map((ticket) => (
                <li className="ticket-card" key={ticket.id}>
                  <div className="ticket-card__top">
                    <div>
                      <span className="ticket-card__kicker">Mini-kart</span>
                      <h4>{ticket.kartId}</h4>
                    </div>
                    <span className={`status-pill status-pill--${statusSlug(ticket.status)}`}>
                      {ticket.status}
                    </span>
                  </div>

                  {ticket.problemDescription && (
                    <p className="ticket-card__description">{ticket.problemDescription}</p>
                  )}

                  <dl className="ticket-card__facts">
                    <div>
                      <dt>Priority</dt>
                      <dd>{ticket.priority}</dd>
                    </div>
                    <div>
                      <dt>SLA deadline</dt>
                      <dd>
                        {ticket.slaDeadline ? (
                          <time dateTime={ticket.slaDeadline}>
                            {new Date(ticket.slaDeadline).toLocaleString()}
                          </time>
                        ) : (
                          'Not set'
                        )}
                      </dd>
                    </div>
                    {ticket.assignedTechnicianId && (
                      <div>
                        <dt>Technician</dt>
                        <dd>
                          {techniciansById.get(ticket.assignedTechnicianId) ||
                            'Assigned operator'}
                        </dd>
                      </div>
                    )}
                  </dl>

                  {ticket.status.toUpperCase() === 'OPEN' && (
                    <div className="ticket-card__action">
                      <div className="form-field">
                        <label htmlFor={`assign-${ticket.id}`}>Assign technician</label>
                        <select
                          id={`assign-${ticket.id}`}
                          value={technicianSelections[ticket.id] || ''}
                          onChange={(event) =>
                            setTechnicianSelections((current) => ({
                              ...current,
                              [ticket.id]: event.target.value,
                            }))
                          }
                          required
                        >
                          <option value="">Choose a technician</option>
                          {records.technicians.map((technician) => (
                            <option key={technician.id} value={technician.id}>
                              {technician.username}
                            </option>
                          ))}
                        </select>
                      </div>
                      <button
                        className="btn btn--primary btn--sm"
                        type="button"
                        disabled={busy || !technicianSelections[ticket.id]}
                        onClick={() =>
                          applyChange(() =>
                            assignMaintenanceTicket(ticket.id, technicianSelections[ticket.id], token),
                          )
                        }
                      >
                        Assign
                      </button>
                    </div>
                  )}

                  {ticket.status.toUpperCase() === 'ASSIGNED' &&
                    (!user?.id || user.id === ticket.assignedTechnicianId) && (
                      <form
                        className="ticket-card__action"
                        onSubmit={(event) => submitResolution(event, ticket)}
                      >
                        <div className="form-field">
                          <label htmlFor={`resolution-${ticket.id}`}>Resolution description</label>
                          <textarea
                            id={`resolution-${ticket.id}`}
                            value={resolutionDescriptions[ticket.id] || ''}
                            onChange={(event) =>
                              setResolutionDescriptions((current) => ({
                                ...current,
                                [ticket.id]: event.target.value,
                              }))
                            }
                            maxLength={2000}
                            rows={2}
                          />
                        </div>
                        <button className="btn btn--primary btn--sm" type="submit" disabled={busy}>
                          Close ticket
                        </button>
                      </form>
                    )}
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </section>
  )
}
