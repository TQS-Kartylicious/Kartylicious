import { useEffect, useState } from 'react'
import {
  getManagedHubs,
  getRetiredKarts,
  registerKart,
  retireKart,
  saveHub,
  setKartActive,
} from '../api/fleetApi.js'
import { useAuth } from '../auth/AuthContext.jsx'

const emptyHub = { name: '', address: '', capacity: '1' }

const kartStatusLabels = {
  AVAILABLE: 'Available',
  LOW_BATTERY: 'Low Battery',
  INACTIVE: 'Inactive',
  IN_USE: 'In Use',
  RESERVED: 'Reserved',
  IN_MAINTENANCE: 'In Maintenance',
  RETIRED: 'Retired',
}

const kartStatusOrder = [
  'AVAILABLE',
  'LOW_BATTERY',
  'INACTIVE',
  'IN_USE',
  'RESERVED',
  'IN_MAINTENANCE',
  'RETIRED',
]

function reportedLocationLabel(kart, hubs) {
  if (!kart.reportedHubId) return 'Outside a hub'
  return hubs?.find((hub) => hub.id === kart.reportedHubId)?.name || kart.reportedHubId
}

function statusSlug(status) {
  return String(status || '').toLowerCase().replaceAll('_', '-')
}

export default function OperatorFleetManagement() {
  const { token } = useAuth()
  const [hubs, setHubs] = useState(null)
  const [retiredKarts, setRetiredKarts] = useState([])
  const [editingHubId, setEditingHubId] = useState(null)
  const [hubForm, setHubForm] = useState(emptyHub)
  const [kartId, setKartId] = useState('')
  const [kartHubId, setKartHubId] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [retiringKart, setRetiringKart] = useState(null)
  const [retirementReason, setRetirementReason] = useState('')

  useEffect(() => {
    let current = true
    Promise.all([getManagedHubs(token), getRetiredKarts(token)])
      .then(([managedHubs, retired]) => {
        if (current) {
          setHubs(managedHubs)
          setRetiredKarts(retired)
        }
      })
      .catch((failure) => {
        if (current) setError(failure.message)
      })
    return () => {
      current = false
    }
  }, [token])

  async function applyChange(operation, onSaved) {
    setBusy(true)
    setMessage('')
    setError('')
    try {
      const result = await operation()
      onSaved?.()
      setMessage(result.message)
      const [managedHubs, retired] = await Promise.all([
        getManagedHubs(token),
        getRetiredKarts(token),
      ])
      setHubs(managedHubs)
      setRetiredKarts(retired)
    } catch (failure) {
      setError(failure.message)
    } finally {
      setBusy(false)
    }
  }

  function resetHubForm() {
    setEditingHubId(null)
    setHubForm(emptyHub)
  }

  function changeHubField(event) {
    const { name, value } = event.target
    setHubForm((current) => ({ ...current, [name]: value }))
  }

  function submitHub(event) {
    event.preventDefault()
    applyChange(
      () => saveHub(editingHubId, { ...hubForm, capacity: Number(hubForm.capacity) }, token),
      resetHubForm,
    )
  }

  function submitKart(event) {
    event.preventDefault()
    applyChange(
      () => registerKart({ id: kartId, hubId: kartHubId }, token),
      () => setKartId(''),
    )
  }

  function beginRetirement(kart) {
    setRetiringKart(kart)
    setRetirementReason('')
    setMessage('')
    setError('')
  }

  function submitRetirement(event) {
    event.preventDefault()
    if (!retirementReason.trim()) {
      setError('Retirement reason is required.')
      return
    }
    applyChange(
      () => retireKart(retiringKart.id, retirementReason, token),
      () => {
        setRetiringKart(null)
        setRetirementReason('')
      },
    )
  }

  function cancelRetirement() {
    setRetiringKart(null)
    setRetirementReason('')
    setError('')
  }

  const registeredKarts = hubs ? [...hubs.flatMap((hub) => hub.karts), ...retiredKarts] : []
  const fleetTotal = registeredKarts.length
  const statusCounts = registeredKarts.reduce((counts, kart) => {
    counts[kart.status] = (counts[kart.status] || 0) + 1
    return counts
  }, {})
  const fleetStatuses = kartStatusOrder.filter((status) => statusCounts[status])

  return (
    <section className="panel fleet-panel" aria-labelledby="fleet-management-title">
      <div className="panel__head">
        <div>
          <p className="eyebrow">SERVICE OPERATOR</p>
          <h2 id="fleet-management-title">Fleet management</h2>
        </div>
      </div>

      {hubs !== null && (
        <div className="overview" aria-labelledby="fleet-overview-title">
          <h3 id="fleet-overview-title">Fleet overview</h3>
          <p className="overview__total">Total mini-karts: {fleetTotal}</p>
          {fleetTotal === 0 ? (
            <p className="muted">No mini-karts registered</p>
          ) : (
            <ul className="overview__stats">
              {fleetStatuses.map((status) => (
                <li key={status}>
                  {kartStatusLabels[status]}: {statusCounts[status]}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {message && (
        <p className="alert alert--success" role="status">
          {message}
        </p>
      )}
      {error && !retiringKart && (
        <p className="alert alert--error" role="alert">
          {error}
        </p>
      )}
      {hubs === null && !error && (
        <p className="muted" role="status">
          Loading fleet…
        </p>
      )}

      <div className="forms-grid">
        <form
          className="card form-stack"
          aria-labelledby="hub-form-title"
          noValidate
          onSubmit={submitHub}
        >
          <h3 id="hub-form-title">{editingHubId ? 'Edit hub' : 'Register hub'}</h3>
          <div className="form-field">
            <label htmlFor="hub-name">Hub name</label>
            <input
              id="hub-name"
              name="name"
              value={hubForm.name}
              onChange={changeHubField}
              maxLength={255}
              required
            />
          </div>
          <div className="form-field">
            <label htmlFor="hub-address">Location</label>
            <input
              id="hub-address"
              name="address"
              value={hubForm.address}
              onChange={changeHubField}
              maxLength={255}
              required
            />
          </div>
          <div className="form-field">
            <label htmlFor="hub-capacity">Capacity</label>
            <input
              id="hub-capacity"
              name="capacity"
              type="number"
              min="1"
              step="1"
              value={hubForm.capacity}
              onChange={changeHubField}
              required
            />
          </div>
          <div className="form-actions">
            <button className="btn btn--primary" type="submit" disabled={busy}>
              {editingHubId ? 'Save hub' : 'Register hub'}
            </button>
            {editingHubId && (
              <button className="btn btn--ghost" type="button" onClick={resetHubForm} disabled={busy}>
                Cancel edit
              </button>
            )}
          </div>
        </form>

        <form
          className="card form-stack"
          aria-labelledby="kart-form-title"
          noValidate
          onSubmit={submitKart}
        >
          <h3 id="kart-form-title">Register mini-kart</h3>
          <div className="form-field">
            <label htmlFor="kart-id">Mini-kart identifier</label>
            <input
              id="kart-id"
              value={kartId}
              onChange={(event) => setKartId(event.target.value)}
              maxLength={64}
              required
            />
          </div>
          <div className="form-field">
            <label htmlFor="kart-hub">Parking hub</label>
            <select
              id="kart-hub"
              value={kartHubId}
              onChange={(event) => setKartHubId(event.target.value)}
              required
            >
              <option value="">Choose a hub</option>
              {hubs?.map((hub) => (
                <option key={hub.id} value={hub.id}>
                  {hub.name} — {hub.address}
                </option>
              ))}
            </select>
          </div>
          <div className="form-actions">
            <button className="btn btn--primary" type="submit" disabled={busy || !hubs?.length}>
              Register mini-kart
            </button>
          </div>
        </form>
      </div>

      <div className="hub-cards">
        {hubs?.map((hub) => (
          <article key={hub.id} className="hub-card" aria-label={hub.name}>
            <header className="hub-card__head">
              <div>
                <h3>{hub.name}</h3>
                <p className="hub-card__meta">
                  {hub.address} · {hub.occupancy} / {hub.capacity} spaces occupied
                </p>
              </div>
              <button
                className="btn btn--ghost btn--sm"
                type="button"
                disabled={busy}
                onClick={() => {
                  setEditingHubId(hub.id)
                  setHubForm({
                    name: hub.name,
                    address: hub.address,
                    capacity: String(hub.capacity),
                  })
                }}
              >
                Edit hub
              </button>
            </header>

            {hub.karts.length > 0 && (
              <ul className="kart-rows">
                {hub.karts.map((kart) => (
                  <li key={kart.id} aria-label={kart.id} className="kart-row">
                    <div className="kart-row__main">
                      <strong className="kart-row__id">{kart.id}</strong>
                      <span className={`status-pill status-pill--${statusSlug(kart.status)}`}>
                        {kartStatusLabels[kart.status] || kart.status}
                      </span>
                      <span className="kart-row__summary">
                        {kart.batteryLevel}% · {kart.status} · {kart.active ? 'Active' : 'Inactive'}
                      </span>
                    </div>
                    <div className="kart-row__meta">
                      <span>{kart.locked ? 'Locked' : 'Unlocked'}</span>
                      <span>Reported location: {reportedLocationLabel(kart, hubs)}</span>
                      <span>{kart.criticalFault ? 'Critical fault' : 'No critical fault'}</span>
                      <span>
                        {kart.reservable
                          ? 'Available for reservation'
                          : 'Unavailable for reservation'}
                      </span>
                    </div>
                    <div className="kart-row__actions">
                      {kart.status !== 'RETIRED' && (
                        <button
                          className="btn btn--ghost btn--sm"
                          type="button"
                          disabled={busy}
                          onClick={() =>
                            applyChange(() => setKartActive(kart.id, !kart.active, token))
                          }
                        >
                          {kart.active ? 'Deactivate' : 'Activate'}
                        </button>
                      )}
                      <button
                        className="btn btn--ghost btn--sm"
                        type="button"
                        disabled={busy}
                        onClick={() => beginRetirement(kart)}
                      >
                        Retire Vehicle
                      </button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </article>
        ))}
      </div>

      <section className="retired" aria-labelledby="retired-fleet-title">
        <div className="section-subhead">
          <h3 id="retired-fleet-title">Retired fleet</h3>
        </div>
        {retiredKarts.length === 0 && <p className="muted">No retired mini-karts.</p>}
        {retiredKarts.length > 0 && (
          <ul className="kart-rows">
            {retiredKarts.map((kart) => (
              <li key={kart.id} aria-label={kart.id} className="kart-row">
                <div className="kart-row__main">
                  <strong className="kart-row__id">{kart.id}</strong>
                  <span className="status-pill status-pill--retired">Retired</span>
                  <span className="kart-row__summary">
                    {kart.batteryLevel}% · Retired · Inactive
                  </span>
                </div>
                <div className="kart-row__meta">
                  <span>Retirement reason: {kart.retirementReason}</span>
                </div>
                <div className="kart-row__actions">
                  <button
                    className="btn btn--ghost btn--sm"
                    type="button"
                    disabled={busy}
                    onClick={() => beginRetirement(kart)}
                  >
                    Retire Vehicle
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      {retiringKart && (
        <div className="modal-backdrop">
          <section
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="retirement-dialog-title"
          >
            <h3 id="retirement-dialog-title">Retire Vehicle</h3>
            <p className="muted">Retire mini-kart {retiringKart.id} permanently.</p>
            {error && (
              <p className="alert alert--error" role="alert">
                {error}
              </p>
            )}
            <form className="form-stack" onSubmit={submitRetirement} noValidate>
              <div className="form-field">
                <label htmlFor="retirement-reason">Retirement reason</label>
                <textarea
                  id="retirement-reason"
                  value={retirementReason}
                  required
                  rows={3}
                  onChange={(event) => setRetirementReason(event.target.value)}
                />
              </div>
              <div className="form-actions">
                <button className="btn btn--danger" type="submit" disabled={busy}>
                  Confirm retirement
                </button>
                <button
                  className="btn btn--ghost"
                  type="button"
                  disabled={busy}
                  onClick={cancelRetirement}
                >
                  Cancel retirement
                </button>
              </div>
            </form>
          </section>
        </div>
      )}
    </section>
  )
}
