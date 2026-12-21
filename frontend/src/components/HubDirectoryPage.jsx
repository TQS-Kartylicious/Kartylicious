import { useEffect, useRef, useState } from 'react'
import { cancelBooking, createBooking, getActiveBookings } from '../api/bookingsApi.js'
import { getHub, getHubs } from '../api/hubsApi.js'
import { endRide, getActiveRide, startRide } from '../api/ridesApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import DepositAmountField from './DepositAmountField.jsx'
import FareBreakdown, { formatCharge } from './FareBreakdown.jsx'
import FaultReportForm from './FaultReportForm.jsx'
import TripHistory from './TripHistory.jsx'

function currentDateTimeLocal() {
  const now = new Date()
  const pad = (value) => String(value).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T${pad(now.getHours())}:${pad(now.getMinutes())}`
}

function statusSlug(status) {
  return String(status || '').toLowerCase().replaceAll(' ', '-')
}

function HubDirectoryPage() {
  const { token } = useAuth()
  const [hubs, setHubs] = useState([])
  const [selectedHubId, setSelectedHubId] = useState('')
  const [hub, setHub] = useState(null)
  const [selectedKartId, setSelectedKartId] = useState('')
  const [isLoadingHubs, setIsLoadingHubs] = useState(true)
  const [isLoadingHub, setIsLoadingHub] = useState(false)
  const [error, setError] = useState('')
  const [bookingMessage, setBookingMessage] = useState('')
  const [bookingError, setBookingError] = useState('')
  const [startsAt, setStartsAt] = useState('')
  const [duration, setDuration] = useState('60')
  const [depositAmount, setDepositAmount] = useState('20.00')
  const [depositQuoteReady, setDepositQuoteReady] = useState(false)
  const [rentalIntent, setRentalIntent] = useState('booking')
  const [isBooking, setIsBooking] = useState(false)
  const [activeBookings, setActiveBookings] = useState([])
  const [cancellingBookingId, setCancellingBookingId] = useState(null)
  const [hubRefresh, setHubRefresh] = useState(0)
  const [reportKartId, setReportKartId] = useState(null)
  const [faultMessage, setFaultMessage] = useState('')
  const [ride, setRide] = useState(null)
  const [isLoadingRide, setIsLoadingRide] = useState(true)
  const [rideError, setRideError] = useState('')
  const [isStartingRide, setIsStartingRide] = useState(false)
  const [isEndingRide, setIsEndingRide] = useState(false)
  const [endHubId, setEndHubId] = useState('')
  const [completedRide, setCompletedRide] = useState(null)
  const [lastCompletedRideId, setLastCompletedRideId] = useState(null)
  const [isRefreshingEstimate, setIsRefreshingEstimate] = useState(false)
  const bookingKey = useRef(null)
  const startKey = useRef(null)

  function idempotencyKeyFor(ref, signature) {
    if (!ref.current || ref.current.signature !== signature) {
      ref.current = { signature, key: crypto.randomUUID() }
    }
    return ref.current.key
  }

  function hubName(id) {
    return hubs.find((item) => item.id === id)?.name || id || 'Hub unavailable'
  }

  async function refreshEstimate() {
    setIsRefreshingEstimate(true)
    setRideError('')
    try {
      const currentRide = await getActiveRide(token)
      if (currentRide?.id !== ride.id) {
        setRideError('The estimate is unavailable. Reload to see your current ride.')
        return
      }
      setRide((current) => current?.id === currentRide.id ? currentRide : current)
    } catch (failure) {
      setRideError(failure.message)
    } finally {
      setIsRefreshingEstimate(false)
    }
  }

  async function refreshActiveBookings() {
    const result = await getActiveBookings(token)
    setActiveBookings(result)
  }

  async function refreshRentalData() {
    await refreshActiveBookings()
    setHubRefresh((revision) => revision + 1)
    setHubs(await getHubs(token))
  }

  async function startSelectedRide(hubId, kartId, bookingId, amount = depositAmount) {
    if (ride || isLoadingRide || isStartingRide) return
    if (!bookingId && (!Number.isFinite(Number(amount)) || Number(amount) < 5)) {
      setRideError('The minimum deposit is €5.00.')
      return
    }
    setIsStartingRide(true)
    setRideError('')
    const key = idempotencyKeyFor(
      startKey,
      `${hubId}|${kartId}|${bookingId || ''}|${bookingId ? '' : amount}`,
    )
    try {
      const request = { hubId, kartId, bookingId }
      if (!bookingId) request.depositAmount = Number(amount)
      const result = await startRide(request, token, key)
      startKey.current = null
      setRide(result)
      if (bookingId) {
        setActiveBookings((bookings) => bookings.filter((booking) => booking.id !== bookingId))
      }
      setCompletedRide(null)
      setEndHubId(hubId)
      await refreshRentalData()
    } catch (startError) {
      if (startError.retryable) startKey.current = null
      setRideError(
        startError.requiresAction
          ? 'Your bank needs to authenticate this payment. Open Payment Settings, confirm your card, and try again.'
          : startError.pending
            ? 'Payment authorization is still pending confirmation. Retry in a moment.'
            : startError.message,
      )
    } finally {
      setIsStartingRide(false)
    }
  }

  async function endActiveRide() {
    if (!ride || !endHubId) return
    setIsEndingRide(true)
    setRideError('')
    try {
      const result = await endRide(ride.id, { hubId: endHubId }, token)
      setCompletedRide(result)
      setLastCompletedRideId(result.id)
      setRide(null)
      setEndHubId('')
      await refreshRentalData()
    } catch (endError) {
      setRideError(endError.message)
    } finally {
      setIsEndingRide(false)
    }
  }

  function faultSubmitted(message, category) {
    setReportKartId(null)
    setFaultMessage(message)
    if (category === 'CRITICAL') {
      setHubRefresh((revision) => revision + 1)
      getHubs(token).then(setHubs).catch((loadError) => setError(loadError.message))
    }
  }

  async function cancelReservation(booking) {
    if (!window.confirm(`Cancel your reservation for ${booking.kartId}?`)) return
    setCancellingBookingId(booking.id)
    setBookingMessage('')
    setBookingError('')
    try {
      const result = await cancelBooking(booking.id, token)
      setBookingMessage(result.message)
      setActiveBookings((bookings) => bookings.filter((item) => item.id !== booking.id))
      await refreshRentalData()
    } catch (cancelError) {
      setBookingError(cancelError.message)
    } finally {
      setCancellingBookingId(null)
    }
  }

  async function bookSelectedKart() {
    const kart = hub?.karts.find((item) => item.id === selectedKartId)
    if (!kart || !startsAt || !depositQuoteReady) return
    setIsBooking(true)
    setBookingMessage('')
    setBookingError('')
    const start = new Date(startsAt)
    const end = new Date(start.getTime() + Number(duration) * 60 * 1000)
    const signature = `${selectedHubId}|${selectedKartId}|${startsAt}|${duration}|${depositAmount}`
    const key = idempotencyKeyFor(bookingKey, signature)
    try {
      const result = await createBooking({
        hubId: selectedHubId,
        kartId: selectedKartId,
        startsAt: start.toISOString(),
        endsAt: end.toISOString(),
        depositAmount: Number(depositAmount),
      }, token, key)
      bookingKey.current = null
      setBookingMessage(result.message)
      setSelectedKartId('')
      await refreshRentalData()
    } catch (bookingLoadError) {
      setBookingError(
        bookingLoadError.requiresAction
          ? 'Your bank needs to authenticate this payment. Open Payment Settings, confirm your card, and try again.'
          : bookingLoadError.pending
            ? 'The payment authorization is still pending confirmation. Retry in a moment.'
            : bookingLoadError.message,
      )
    } finally {
      setIsBooking(false)
    }
  }

  useEffect(() => {
    let isCancelled = false
    getHubs(token)
      .then((result) => {
        if (!isCancelled) {
          setHubs(result)
          setSelectedHubId(result[0]?.id || '')
        }
      })
      .catch((loadError) => {
        if (!isCancelled) setError(loadError.message)
      })
      .finally(() => {
        if (!isCancelled) setIsLoadingHubs(false)
      })

    return () => {
      isCancelled = true
    }
  }, [token])

  useEffect(() => {
    refreshActiveBookings().catch((loadError) => setBookingError(loadError.message))
  }, [token])

  useEffect(() => {
    let current = true
    setIsLoadingRide(true)
    getActiveRide(token)
      .then((activeRide) => {
        if (current) {
          setRide(activeRide)
          setEndHubId(activeRide?.hubId || '')
        }
      })
      .catch((loadError) => {
        if (current) setRideError(loadError.message)
      })
      .finally(() => {
        if (current) setIsLoadingRide(false)
      })
    return () => {
      current = false
    }
  }, [token])

  useEffect(() => {
    if (!selectedHubId) {
      setHub(null)
      return undefined
    }

    let isCancelled = false
    setIsLoadingHub(true)
    setError('')
    setSelectedKartId('')
    getHub(selectedHubId, token)
      .then((result) => {
        if (!isCancelled) setHub(result)
      })
      .catch((loadError) => {
        if (!isCancelled) {
          setHub(null)
          setError(loadError.message)
        }
      })
      .finally(() => {
        if (!isCancelled) setIsLoadingHub(false)
      })

    return () => {
      isCancelled = true
    }
  }, [selectedHubId, token, hubRefresh])

  const selectedKart = hub?.karts.find((kart) => kart.id === selectedKartId)
  const hasValidDeposit = Number.isFinite(Number(depositAmount)) && Number(depositAmount) >= 5

  return (
    <section className="directory" aria-labelledby="hub-directory-title">
      <div className="section-head">
        <div>
          <p className="eyebrow">YOUR CITY, READY TO RIDE</p>
          <h2 id="hub-directory-title">Find your mini-kart</h2>
          <p className="section-head__copy">
            Choose a municipal hub to see its fleet and battery levels.
          </p>
        </div>
        <span className="rule-chip">Minimum charge for booking: 20%</span>
      </div>

      {error && (
        <p className="alert alert--error" role="alert">
          {error}
        </p>
      )}
      {bookingMessage && (
        <p className="alert alert--success" role="status">
          {bookingMessage}
        </p>
      )}
      {bookingError && (
        <p className="alert alert--error" role="alert">
          {bookingError}
        </p>
      )}
      {rideError && (
        <p className="alert alert--error" role="alert">
          {rideError}
        </p>
      )}
      {faultMessage && (
        <p className="alert alert--success" role="status">
          {faultMessage}
        </p>
      )}

      {ride && (
        <section className="ride-card" role="status" aria-labelledby="active-ride-title">
          <div className="ride-card__info">
            <p className="eyebrow">RIDE IN PROGRESS</p>
            <h3 id="active-ride-title">{ride.kartId} is on the move</h3>
            <RideTimer startedAt={ride.startedAt} />
            <div className="active-trip__details">
              <span>Pickup hub {hubName(ride.hubId)}</span>
              <span>
                {ride.estimatedCharge == null
                  ? 'Current estimate unavailable'
                  : `Estimated current cost ${formatCharge(ride.estimatedCharge)}`}
              </span>
              <button
                className="btn btn--ghost btn--sm"
                disabled={isRefreshingEstimate || isEndingRide}
                onClick={refreshEstimate}
                type="button"
              >
                {isRefreshingEstimate ? 'Refreshing…' : 'Refresh estimate'}
              </button>
            </div>
          </div>
          <div className="ride-card__actions">
            <label className="field">
              Destination hub
              <select value={endHubId} onChange={(event) => setEndHubId(event.target.value)}>
                <option value="">Choose a municipal hub</option>
                {hubs.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.name}
                  </option>
                ))}
              </select>
            </label>
            <button
              className="btn btn--danger"
              disabled={isEndingRide || !endHubId}
              onClick={endActiveRide}
              type="button"
            >
              {isEndingRide ? 'Ending ride…' : 'End Ride'}
            </button>
          </div>
        </section>
      )}

      {completedRide && (
        <section className="ride-card ride-card--done" role="status" aria-label="Ride completed">
          <div className="ride-card__info">
            <p className="eyebrow">RIDE COMPLETED</p>
            <h3>{completedRide.message || 'Ride completed'}</h3>
            <div className="ride-receipt">
              {completedRide.fare && <FareBreakdown fare={completedRide.fare} />}
              <p className="ride-card__charge">
                Final charge: {formatCharge(completedRide.finalCharge)}
              </p>
            </div>
          </div>
        </section>
      )}

      <section className="active-trips" role="region" aria-labelledby="active-trips-title">
        <div className="section-subhead">
          <h3 id="active-trips-title">Active trips</h3>
          {activeBookings.length > 0 && (
            <span className="count-chip">
              {activeBookings.length} {activeBookings.length === 1 ? 'trip' : 'trips'}
            </span>
          )}
        </div>
        {activeBookings.length === 0 ? (
          !ride && !isLoadingRide && <p className="muted">No active trips.</p>
        ) : (
          <ul className="trip-list">
            {activeBookings.map((booking) => (
              <li className="trip-item" key={booking.id}>
                <div className="trip-item__main">
                  <span className="trip-item__kart">{booking.kartId}</span>
                  <span className="trip-item__meta">Pickup hub {hubName(booking.hubId)}</span>
                  {booking.projectedCharge != null && (
                    <span className="trip-item__meta">
                      Projected reservation cost {formatCharge(booking.projectedCharge)}
                    </span>
                  )}
                  <span className="pill pill--reserved">
                    {booking.status === 'ACTIVE' ? 'Reserved' : booking.status}
                  </span>
                </div>
                {booking.status === 'ACTIVE' && (
                  <div className="trip-item__actions">
                    <button
                      className="btn btn--primary btn--sm"
                      disabled={
                        Boolean(ride) ||
                        isLoadingRide ||
                        isStartingRide ||
                        cancellingBookingId !== null
                      }
                      onClick={() => startSelectedRide(booking.hubId, booking.kartId, booking.id)}
                      type="button"
                    >
                      {isStartingRide ? 'Starting…' : 'Start Ride'}
                    </button>
                    <button
                      className="btn btn--ghost btn--sm"
                      disabled={isStartingRide || cancellingBookingId !== null}
                      onClick={() => cancelReservation(booking)}
                      type="button"
                    >
                      {cancellingBookingId === booking.id ? 'Cancelling…' : 'Cancel Reservation'}
                    </button>
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <TripHistory key={token} token={token} hubName={hubName} lastCompletedRideId={lastCompletedRideId} />

      {isLoadingHubs ? (
        <p className="screen-loader" role="status">
          Loading municipal hubs…
        </p>
      ) : (
        <div className="hub-browser">
          <nav className="hub-nav" aria-label="Municipal hubs">
            {hubs.map((item) => (
              <button
                aria-pressed={selectedHubId === item.id}
                className={`hub-option${selectedHubId === item.id ? ' hub-option--selected' : ''}`}
                key={item.id}
                onClick={() => setSelectedHubId(item.id)}
                type="button"
              >
                <span className="hub-option__name">{item.name}</span>
                <span className="hub-option__address">{item.address}</span>
                <span className="hub-option__meta">
                  {item.availableKartCount} {item.availableKartCount === 1 ? 'kart' : 'karts'}{' '}
                  available
                </span>
              </button>
            ))}
          </nav>

          <div className="hub-panel" aria-live="polite">
            {isLoadingHub ? (
              <p className="muted" role="status">
                Loading karts…
              </p>
            ) : hub ? (
              <>
                <div className="hub-panel__head">
                  <div>
                    <p className="eyebrow">MUNICIPAL HUB</p>
                    <h3>{hub.name}</h3>
                    <p className="hub-panel__address">{hub.address}</p>
                  </div>
                  <span className="count-chip">
                    {hub.karts.length} {hub.karts.length === 1 ? 'kart' : 'karts'}
                  </span>
                </div>

                {hub.karts.every((kart) => !kart.selectable) && (
                  <p className="empty-state" role="status">
                    No karts are currently available at this location.
                  </p>
                )}

                <div className="kart-grid">
                  {hub.karts.map((kart) => {
                    const isSelected = selectedKartId === kart.id
                    return (
                      <article
                        aria-label={kart.id}
                        className={`kart-card${kart.selectable ? '' : ' kart-card--unavailable'}${isSelected ? ' kart-card--selected' : ''}`}
                        key={kart.id}
                      >
                        <header className="kart-card__top">
                          <div className="kart-card__identity">
                            <p className="kart-card__id">{kart.id}</p>
                            <h4>{kart.name}</h4>
                          </div>
                          <span className={`status-pill status-pill--${statusSlug(kart.status)}`}>
                            {kart.status}
                          </span>
                        </header>

                        <div className="battery" aria-label={`Battery ${kart.batteryLevel}%`}>
                          <div className="battery__label">
                            <span>Battery</span>
                            <strong>{kart.batteryLevel}%</strong>
                          </div>
                          <div className="battery__track" aria-hidden="true">
                            <span
                              className={`battery__fill${kart.batteryLevel < 20 ? ' battery__fill--low' : ''}`}
                              style={{ width: `${Math.max(0, Math.min(100, kart.batteryLevel))}%` }}
                            />
                          </div>
                        </div>

                        <div className="kart-card__actions">
                          <button
                            aria-pressed={isSelected}
                            className="btn btn--primary btn--sm"
                            disabled={!kart.selectable}
                            onClick={() => {
                              setSelectedKartId(kart.id)
                              setRentalIntent('booking')
                            }}
                            type="button"
                          >
                            {isSelected ? 'Selected' : 'Select kart'}
                          </button>
                          {kart.selectable && (
                            <button
                              className="btn btn--accent btn--sm"
                              disabled={Boolean(ride) || isLoadingRide || isStartingRide}
                              onClick={() => {
                                setSelectedKartId(kart.id)
                                setRentalIntent('ride')
                              }}
                              type="button"
                            >
                              {isStartingRide ? 'Starting…' : 'Start Ride'}
                            </button>
                          )}
                          {reportKartId !== kart.id && (
                            <button
                              className="btn btn--ghost btn--sm"
                              onClick={() => {
                                setFaultMessage('')
                                setReportKartId(kart.id)
                              }}
                              type="button"
                            >
                              Report Fault
                            </button>
                          )}
                        </div>

                        {reportKartId === kart.id && (
                          <FaultReportForm
                            kartId={kart.id}
                            token={token}
                            onCancel={() => setReportKartId(null)}
                            onSubmitted={faultSubmitted}
                          />
                        )}
                      </article>
                    )
                  })}
                </div>

                {selectedKart && rentalIntent === 'booking' && (
                  <div className="booking-panel">
                    <div className="booking-panel__head">
                      <p className="eyebrow">READY WHEN YOU ARE</p>
                      <h4>Book {selectedKart.name}</h4>
                      <p className="muted">Choose a start time and a duration of up to 60 minutes.</p>
                    </div>
                    <div className="booking-panel__fields">
                      <label className="field">
                        Start time
                        <input
                          min={currentDateTimeLocal()}
                          type="datetime-local"
                          value={startsAt}
                          onChange={(event) => setStartsAt(event.target.value)}
                        />
                      </label>
                      <label className="field">
                        Duration (minutes)
                        <input
                          min="1"
                          max="60"
                          type="number"
                          value={duration}
                          onChange={(event) => setDuration(event.target.value)}
                        />
                      </label>
                    </div>
                    <DepositAmountField
                      amount={depositAmount}
                      id="booking-deposit-amount"
                      onChange={setDepositAmount}
                      onQuoteReady={setDepositQuoteReady}
                      token={token}
                    />
                    <div className="booking-panel__actions">
                      <button
                        className="btn btn--primary"
                        disabled={isBooking || !startsAt || !hasValidDeposit || !depositQuoteReady}
                        onClick={bookSelectedKart}
                        type="button"
                      >
                        {isBooking ? 'Confirming…' : 'Confirm booking'}
                      </button>
                      <button
                        className="btn btn--ghost"
                        disabled={isBooking}
                        onClick={() => setSelectedKartId('')}
                        type="button"
                      >
                        Clear selection
                      </button>
                      <button
                        className="btn btn--ghost"
                        disabled={isBooking}
                        onClick={() => setRentalIntent('ride')}
                        type="button"
                      >
                        Start now instead
                      </button>
                    </div>
                  </div>
                )}
                {selectedKart && rentalIntent === 'ride' && (
                  <div className="booking-panel booking-panel--ride">
                    <div className="booking-panel__head">
                      <p className="eyebrow">READY TO RIDE</p>
                      <h4>Start {selectedKart.name} now</h4>
                      <p className="muted">
                        Choose the amount to authorize as your ride deposit.
                      </p>
                    </div>
                    <DepositAmountField
                      amount={depositAmount}
                      id="instant-deposit-amount"
                      onChange={setDepositAmount}
                      onQuoteReady={setDepositQuoteReady}
                      token={token}
                    />
                    <div className="booking-panel__actions">
                      <button
                        className="btn btn--accent"
                        disabled={isStartingRide || !hasValidDeposit || !depositQuoteReady}
                        onClick={() =>
                          startSelectedRide(selectedHubId, selectedKart.id, null, depositAmount)
                        }
                        type="button"
                      >
                        {isStartingRide ? 'Authorizing deposit…' : 'Authorize deposit & start'}
                      </button>
                      <button
                        className="btn btn--ghost"
                        disabled={isStartingRide}
                        onClick={() => setSelectedKartId('')}
                        type="button"
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                )}
              </>
            ) : null}
          </div>
        </div>
      )}
    </section>
  )
}

function RideTimer({ startedAt }) {
  const [elapsedSeconds, setElapsedSeconds] = useState(() => elapsedTime(startedAt))

  useEffect(() => {
    const timer = window.setInterval(() => setElapsedSeconds(elapsedTime(startedAt)), 1000)
    return () => window.clearInterval(timer)
  }, [startedAt])

  const hours = Math.floor(elapsedSeconds / 3600)
  const minutes = Math.floor((elapsedSeconds % 3600) / 60)
  const seconds = elapsedSeconds % 60
  return (
    <time className="ride-timer" dateTime={startedAt}>
      {hours > 0 ? `${String(hours).padStart(2, '0')}:` : ''}
      {String(minutes).padStart(2, '0')}:{String(seconds).padStart(2, '0')}
    </time>
  )
}

function elapsedTime(startedAt) {
  return Math.max(0, Math.floor((Date.now() - new Date(startedAt).getTime()) / 1000))
}

export default HubDirectoryPage
