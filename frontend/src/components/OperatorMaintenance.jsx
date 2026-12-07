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
    ]).then(([reports, tickets, hubs, technicians]) => {
      if (current) setRecords({ reports, tickets, hubs, technicians })
    }).catch((loadError) => {
      if (current) setError(loadError.message)
    })
    return () => { current = false }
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
      const result = await createMaintenanceTicket({
        ...ticketForm,
        problemDescription: ticketForm.problemDescription.trim(),
      }, token)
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

  if (error && !records) return <p className="hub-message hub-message--error" role="alert">{error}</p>
  if (!records) return <p role="status">Loading maintenance records…</p>

  const karts = records.hubs.flatMap((hub) => hub.karts)
  const techniciansById = new Map(records.technicians.map((technician) => [technician.id, technician.username]))

  return (
    <section className="operator-maintenance" aria-labelledby="maintenance-title">
      <h3 id="maintenance-title">Maintenance</h3>
      {message && <p className="hub-message" role="status">{message}</p>}
      {error && <p className="hub-message hub-message--error" role="alert">{error}</p>}

      <form className="booking-panel maintenance-form" aria-labelledby="ticket-form-title" onSubmit={submitTicket}>
        <h4 className="booking-panel__heading" id="ticket-form-title">Create maintenance ticket</h4>
        <label className="maintenance-form__kart">
          Mini-kart
          <select
            value={ticketForm.kartId}
            onChange={(event) => setTicketForm((current) => ({ ...current, kartId: event.target.value }))}
            required
          >
            <option value="">Choose a mini-kart</option>
            {karts.map((kart) => <option key={kart.id} value={kart.id}>{kart.id} · {kart.status.replaceAll('_', ' ')}</option>)}
          </select>
        </label>
        <label className="maintenance-form__description">
          Problem description
          <textarea
            value={ticketForm.problemDescription}
            onChange={(event) => setTicketForm((current) => ({ ...current, problemDescription: event.target.value }))}
            maxLength={2000}
            rows={3}
          />
        </label>
        <label className="maintenance-form__priority">
          Priority
          <select
            value={ticketForm.priority}
            onChange={(event) => setTicketForm((current) => ({ ...current, priority: event.target.value }))}
            required
          >
            <option value="LOW">Low</option>
            <option value="NORMAL">Normal</option>
            <option value="HIGH">High</option>
            <option value="CRITICAL">Critical</option>
          </select>
        </label>
        <button className="booking-confirm" type="submit" disabled={busy || karts.length === 0}>
          Create ticket
        </button>
      </form>

      <h3>Fault reports</h3>
      {records.reports.length === 0 ? <p>No fault reports.</p> : (
        <ul>
          {records.reports.map((report) => (
            <li key={report.id}>
              <span>{report.kartId} · {report.category}</span>
              <span>{report.description}</span>
            </li>
          ))}
        </ul>
      )}

      <div className="maintenance-ticket-board">
        <div className="maintenance-ticket-board__heading">
          <h3>Maintenance tickets</h3>
          <span>{records.tickets.length} {records.tickets.length === 1 ? 'ticket' : 'tickets'}</span>
        </div>
      {records.tickets.length === 0 ? <p>No maintenance tickets.</p> : (
        <ul className="maintenance-ticket-list">
          {records.tickets.map((ticket) => (
            <li className="maintenance-ticket-card" key={ticket.id}>
              <div className="maintenance-ticket-card__topline">
                <div>
                  <span className="maintenance-ticket-card__kicker">Mini-kart</span>
                  <h4>{ticket.kartId}</h4>
                </div>
                <span className={`maintenance-ticket-card__status maintenance-ticket-card__status--${ticket.status.toLowerCase()}`}>
                  {ticket.status}
                </span>
              </div>
              {ticket.problemDescription && <p className="maintenance-ticket-card__description">{ticket.problemDescription}</p>}
              <div className="maintenance-ticket-card__facts">
                <span><small>Priority</small><strong>{ticket.priority}</strong></span>
                <span>
                  <small>SLA deadline</small>
                  <strong>{ticket.slaDeadline
                    ? <time dateTime={ticket.slaDeadline}>{new Date(ticket.slaDeadline).toLocaleString()}</time>
                    : 'Not set'}</strong>
                </span>
                {ticket.assignedTechnicianId && (
                  <span>
                    <small>Technician</small>
                    <strong>{techniciansById.get(ticket.assignedTechnicianId) || 'Assigned operator'}</strong>
                  </span>
                )}
              </div>
              {ticket.status.toUpperCase() === 'OPEN' && (
                <div className="maintenance-ticket-action">
                  <label>
                    Assign technician
                    <select
                      value={technicianSelections[ticket.id] || ''}
                      onChange={(event) => setTechnicianSelections((current) => ({
                        ...current,
                        [ticket.id]: event.target.value,
                      }))}
                      required
                    >
                      <option value="">Choose a technician</option>
                      {records.technicians.map((technician) => (
                        <option key={technician.id} value={technician.id}>{technician.username}</option>
                      ))}
                    </select>
                  </label>
                  <button
                    className="kart-select"
                    type="button"
                    disabled={busy || !technicianSelections[ticket.id]}
                    onClick={() => applyChange(() => assignMaintenanceTicket(
                      ticket.id,
                      technicianSelections[ticket.id],
                      token,
                    ))}
                  >
                    Assign
                  </button>
                </div>
              )}
              {ticket.status.toUpperCase() === 'ASSIGNED'
                && (!user?.id || user.id === ticket.assignedTechnicianId) && (
                <form className="maintenance-ticket-action" onSubmit={(event) => submitResolution(event, ticket)}>
                  <label>
                    Resolution description
                    <textarea
                      value={resolutionDescriptions[ticket.id] || ''}
                      onChange={(event) => setResolutionDescriptions((current) => ({
                        ...current,
                        [ticket.id]: event.target.value,
                      }))}
                      maxLength={2000}
                      rows={2}
                    />
                  </label>
                  <button className="kart-select" type="submit" disabled={busy}>Close ticket</button>
                </form>
              )}
            </li>
          ))}
        </ul>
      )}
      </div>
    </section>
  )
}
