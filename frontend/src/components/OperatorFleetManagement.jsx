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
    Promise.all([getManagedHubs(token), getRetiredKarts(token)]).then(([managedHubs, retired]) => {
      if (current) {
        setHubs(managedHubs)
        setRetiredKarts(retired)
      }
    }).catch((failure) => {
      if (current) setError(failure.message)
    })
    return () => { current = false }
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
    applyChange(() => registerKart({ id: kartId, hubId: kartHubId }, token), () => setKartId(''))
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

  const registeredKarts = hubs
    ? [...hubs.flatMap((hub) => hub.karts), ...retiredKarts]
    : []
  const fleetTotal = registeredKarts.length
  const statusCounts = registeredKarts.reduce((counts, kart) => {
    counts[kart.status] = (counts[kart.status] || 0) + 1
    return counts
  }, {})
  const fleetStatuses = kartStatusOrder.filter((status) => statusCounts[status])

  return (
    <section className="active-trips fleet-management" aria-labelledby="fleet-management-title">
      <h3 id="fleet-management-title">Fleet management</h3>
      {hubs !== null && (
        <div className="fleet-management__overview" aria-labelledby="fleet-overview-title">
          <h4 id="fleet-overview-title">Fleet overview</h4>
          <p>Total mini-karts: {fleetTotal}</p>
          {fleetTotal === 0 ? (
            <p>No mini-karts registered</p>
          ) : (
            <ul>
              {fleetStatuses.map((status) => (
                <li key={status}>{kartStatusLabels[status]}: {statusCounts[status]}</li>
              ))}
            </ul>
          )}
        </div>
      )}
      {message && <p className="hub-message" role="status">{message}</p>}
      {error && !retiringKart && <p className="hub-message hub-message--error" role="alert">{error}</p>}
      {hubs === null && !error && <p role="status">Loading fleet…</p>}

      <form className="booking-panel" aria-labelledby="hub-form-title" onSubmit={submitHub}>
        <h4 className="booking-panel__heading" id="hub-form-title">
          {editingHubId ? 'Edit hub' : 'Register hub'}
        </h4>
        <label>
          Hub name
          <input name="name" value={hubForm.name} onChange={changeHubField} maxLength={255} required />
        </label>
        <label>
          Location
          <input name="address" value={hubForm.address} onChange={changeHubField} maxLength={255} required />
        </label>
        <label>
          Capacity
          <input name="capacity" type="number" min="1" step="1" value={hubForm.capacity} onChange={changeHubField} required />
        </label>
        <button className="booking-confirm" type="submit" disabled={busy}>
          {editingHubId ? 'Save hub' : 'Register hub'}
        </button>
        {editingHubId && (
          <button className="kart-select" type="button" onClick={resetHubForm} disabled={busy}>Cancel edit</button>
        )}
      </form>

      <form className="booking-panel" aria-labelledby="kart-form-title" onSubmit={submitKart}>
        <h4 className="booking-panel__heading" id="kart-form-title">Register mini-kart</h4>
        <label>
          Mini-kart identifier
          <input value={kartId} onChange={(event) => setKartId(event.target.value)} maxLength={64} required />
        </label>
        <label>
          Parking hub
          <select value={kartHubId} onChange={(event) => setKartHubId(event.target.value)} required>
            <option value="">Choose a hub</option>
            {hubs?.map((hub) => <option key={hub.id} value={hub.id}>{hub.name} — {hub.address}</option>)}
          </select>
        </label>
        <button className="booking-confirm" type="submit" disabled={busy || !hubs?.length}>Register mini-kart</button>
      </form>

      {hubs?.map((hub) => (
        <article key={hub.id} className="fleet-management__hub" aria-label={hub.name}>
          <h4>{hub.name}</h4>
          <p>{hub.address} · {hub.occupancy} / {hub.capacity} spaces occupied</p>
          <button className="kart-select" type="button" disabled={busy} onClick={() => {
            setEditingHubId(hub.id)
            setHubForm({ name: hub.name, address: hub.address, capacity: String(hub.capacity) })
          }}>Edit hub</button>
          {hub.karts.length > 0 && (
            <ul>
              {hub.karts.map((kart) => (
                <li key={kart.id} aria-label={kart.id}>
                  <strong>{kart.id}</strong>
                  <span>{kart.batteryLevel}% · {kart.status.replaceAll('_', ' ')} · {kart.active ? 'Active' : 'Inactive'}</span>
                  <span>{kart.locked ? 'Locked' : 'Unlocked'}</span>
                  <span>Reported location: {reportedLocationLabel(kart, hubs)}</span>
                  <span>{kart.criticalFault ? 'Critical fault' : 'No critical fault'}</span>
                  <span>{kart.reservable ? 'Available for reservation' : 'Unavailable for reservation'}</span>
                  {kart.status !== 'RETIRED' && (
                    <button className="kart-select" type="button" disabled={busy}
                      onClick={() => applyChange(() => setKartActive(kart.id, !kart.active, token))}>
                      {kart.active ? 'Deactivate' : 'Activate'}
                    </button>
                  )}
                  <button className="kart-select" type="button" disabled={busy}
                    onClick={() => beginRetirement(kart)}>Retire Vehicle</button>
                </li>
              ))}
            </ul>
          )}
        </article>
      ))}

      <section className="fleet-management__retired" aria-labelledby="retired-fleet-title">
        <h4 id="retired-fleet-title">Retired fleet</h4>
        {retiredKarts.length === 0 && <p>No retired mini-karts.</p>}
        {retiredKarts.length > 0 && (
          <ul>
            {retiredKarts.map((kart) => (
              <li key={kart.id} aria-label={kart.id}>
                <strong>{kart.id}</strong>
                <span>{kart.batteryLevel}% · Retired · Inactive</span>
                <span>Retirement reason: {kart.retirementReason}</span>
                <button className="kart-select" type="button" disabled={busy}
                  onClick={() => beginRetirement(kart)}>Retire Vehicle</button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {retiringKart && (
        <div className="fleet-management__retirement-backdrop">
          <section className="booking-panel fleet-management__retirement-dialog"
            role="dialog" aria-modal="true" aria-labelledby="retirement-dialog-title">
            <h4 id="retirement-dialog-title">Retire Vehicle</h4>
            <p>Retire mini-kart {retiringKart.id} permanently.</p>
            {error && <p className="hub-message hub-message--error" role="alert">{error}</p>}
            <form onSubmit={submitRetirement} noValidate>
              <label>
                Retirement reason
                <textarea value={retirementReason} required rows="3"
                  onChange={(event) => setRetirementReason(event.target.value)} />
              </label>
              <button className="booking-confirm" type="submit" disabled={busy}>
                Confirm retirement
              </button>
              <button className="kart-select" type="button" disabled={busy}
                onClick={cancelRetirement}>Cancel retirement</button>
            </form>
          </section>
        </div>
      )}
    </section>
  )
}
