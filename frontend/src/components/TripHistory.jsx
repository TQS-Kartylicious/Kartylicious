import { useEffect, useState } from 'react'
import { getTripHistory } from '../api/ridesApi.js'
import FareBreakdown, { formatCharge } from './FareBreakdown.jsx'

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })

function durationLabel(startedAt, endedAt) {
  if (!endedAt) return 'Duration unavailable'
  const seconds = Math.max(0, Math.floor((Date.parse(endedAt) - Date.parse(startedAt)) / 1000))
  const minutes = Math.floor(seconds / 60)
  return minutes ? `${minutes} min ${seconds % 60} sec` : `${seconds} sec`
}

export default function TripHistory({ token, hubName, lastCompletedRideId }) {
  const [history, setHistory] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    setError('')
    getTripHistory(token)
      .then((trips) => { if (active) setHistory(trips) })
      .catch((failure) => { if (active) setError(failure.message) })
    return () => { active = false }
  }, [token, lastCompletedRideId])

  return (
    <section className="trip-history" aria-labelledby="trip-history-title">
      <h3 id="trip-history-title">Trip history</h3>
      {error && <p className="hub-message hub-message--error" role="alert">{error}</p>}
      {!history && !error && <p className="hub-message" role="status">Loading trip history…</p>}
      {history?.length === 0 && <p className="hub-message">No trips yet.</p>}
      {history?.length > 0 && (
        <ol className="trip-history__list">
          {history.map((trip) => (
            <li key={trip.id}>
              <div>
                <h4>{trip.kartId}</h4>
                <time dateTime={trip.startedAt}>{dateFormat.format(new Date(trip.startedAt))}</time>
                <p>{hubName(trip.hubId)} → {hubName(trip.endHubId)}</p>
                <p>{durationLabel(trip.startedAt, trip.endedAt)}</p>
              </div>
              <div className="ride-receipt">
                <p className="ride-receipt__total">
                  {trip.finalCharge == null ? 'Total unavailable' : `Fare ${formatCharge(trip.finalCharge)}`}
                </p>
                {trip.amountPaid != null && (
                  <p className="ride-receipt__paid">Paid {formatCharge(trip.amountPaid)}</p>
                )}
                {trip.paymentStatus && trip.paymentStatus !== 'SETTLED' && (
                  <p className="hub-message hub-message--error" role="status">
                    Payment status: {trip.paymentStatus.toLowerCase()}
                  </p>
                )}
                {trip.fare ? (
                  <details>
                    <summary>Fare breakdown</summary>
                    <FareBreakdown fare={trip.fare} />
                  </details>
                ) : <p>Historical fare breakdown unavailable.</p>}
              </div>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}
