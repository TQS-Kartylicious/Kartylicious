import { useEffect, useState } from 'react'
import {
  getMunicipalHubs,
  getMunicipalRules,
  updateHubCapacity,
  updateMaximumReservationDuration,
} from '../api/municipalApi.js'
import { useAuth } from '../auth/AuthContext.jsx'

export default function MunicipalRulesPage() {
  const { token } = useAuth()
  const [maximumDuration, setMaximumDuration] = useState(null)
  const [durationInput, setDurationInput] = useState('')
  const [hubs, setHubs] = useState(null)
  const [capacityInputs, setCapacityInputs] = useState({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    let current = true
    Promise.all([getMunicipalRules(token), getMunicipalHubs(token)])
      .then(([rule, municipalHubs]) => {
        if (!current) return
        setMaximumDuration(rule.maximumReservationDurationMinutes)
        setDurationInput(String(rule.maximumReservationDurationMinutes))
        setHubs(municipalHubs)
        setCapacityInputs(
          Object.fromEntries(
            municipalHubs.map((hub) => [hub.id, String(hub.capacity)]),
          ),
        )
      })
      .catch((failure) => {
        if (current) setError(failure.message)
      })
    return () => { current = false }
  }, [token])

  async function refresh() {
    const [rule, municipalHubs] = await Promise.all([
      getMunicipalRules(token),
      getMunicipalHubs(token),
    ])
    setMaximumDuration(rule.maximumReservationDurationMinutes)
    setDurationInput(String(rule.maximumReservationDurationMinutes))
    setHubs(municipalHubs)
    setCapacityInputs(
      Object.fromEntries(municipalHubs.map((hub) => [hub.id, String(hub.capacity)])),
    )
  }

  async function submitDuration(event) {
    event.preventDefault()
    setBusy(true)
    setMessage('')
    setError('')
    try {
      const result = await updateMaximumReservationDuration(Number(durationInput), token)
      setMessage(result.message)
      await refresh()
    } catch (failure) {
      setError(failure.message)
    } finally {
      setBusy(false)
    }
  }

  async function submitCapacity(event, hub) {
    event.preventDefault()
    setBusy(true)
    setMessage('')
    setError('')
    try {
      const result = await updateHubCapacity(hub.id, Number(capacityInputs[hub.id]), token)
      setMessage(result.message)
      await refresh()
    } catch (failure) {
      setError(failure.message)
    } finally {
      setBusy(false)
    }
  }

  function changeCapacity(hubId, value) {
    setCapacityInputs((current) => ({ ...current, [hubId]: value }))
  }

  return (
    <section className="active-trips municipal-rules" aria-labelledby="municipal-rules-title">
      <h3 id="municipal-rules-title">Rules of use</h3>
      {message && <p className="hub-message" role="status">{message}</p>}
      {error && <p className="hub-message hub-message--error" role="alert">{error}</p>}
      {maximumDuration === null && !error && <p role="status">Loading municipal rules…</p>}

      {maximumDuration !== null && (
        <>
          <p className="municipal-rules__current">
            Maximum permitted rental duration: {maximumDuration} minutes
          </p>
          <form className="booking-panel" aria-labelledby="duration-form-title" onSubmit={submitDuration}>
            <h4 className="booking-panel__heading" id="duration-form-title">
              Maximum reservation duration
            </h4>
            <label>
              Duration (minutes)
              <input
                type="number"
                step="1"
                value={durationInput}
                onChange={(event) => setDurationInput(event.target.value)}
              />
            </label>
            <button className="booking-confirm" type="submit" disabled={busy}>
              Save rule
            </button>
          </form>
        </>
      )}

      {hubs !== null && (
        <div className="municipal-rules__hubs" aria-labelledby="municipal-hubs-title">
          <h4 id="municipal-hubs-title">Hub capacity</h4>
          {hubs.length === 0 && <p>No municipal hubs registered.</p>}
          {hubs.map((hub) => (
            <article key={hub.id} className="fleet-management__hub" aria-label={hub.name}>
              <h4>{hub.name}</h4>
              <p>
                {hub.address} · {hub.occupancy} / {hub.capacity} spaces occupied
              </p>
              <form className="municipal-rules__capacity" onSubmit={(event) => submitCapacity(event, hub)}>
                <label>
                  Capacity
                  <input
                    type="number"
                    step="1"
                    value={capacityInputs[hub.id] ?? ''}
                    onChange={(event) => changeCapacity(hub.id, event.target.value)}
                  />
                </label>
                <button className="kart-select" type="submit" disabled={busy}>
                  Save capacity
                </button>
              </form>
            </article>
          ))}
        </div>
      )}
    </section>
  )
}
