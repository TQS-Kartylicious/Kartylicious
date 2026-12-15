import { useEffect, useState } from 'react'
import { getTechnicalMetrics } from '../api/municipalApi.js'
import { useAuth } from '../auth/AuthContext.jsx'

const REFRESH_INTERVAL_MS = 5000

export default function MunicipalTechnicalMetrics() {
  const { token } = useAuth()
  const [snapshotState, setSnapshotState] = useState(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState('')
  const snapshot = snapshotState?.token === token ? snapshotState.value : null

  useEffect(() => {
    let active = true
    let inFlight = false
    let hasSnapshot = false
    const controller = new AbortController()

    setSnapshotState(null)
    setLoading(true)
    setRefreshing(false)
    setError('')

    async function refresh() {
      if (!active || inFlight) return
      inFlight = true
      if (hasSnapshot) {
        setRefreshing(true)
      } else {
        setLoading(true)
      }

      try {
        const result = await getTechnicalMetrics(token, controller.signal)
        if (active) {
          hasSnapshot = true
          setSnapshotState({ token, value: result })
          setError('')
          setLoading(false)
        }
      } catch (failure) {
        if (active && failure.name !== 'AbortError') {
          setError(failure.message)
          setLoading(false)
        }
      } finally {
        inFlight = false
        if (active) setRefreshing(false)
      }
    }

    void refresh()
    const intervalId = window.setInterval(() => {
      void refresh()
    }, REFRESH_INTERVAL_MS)

    return () => {
      active = false
      window.clearInterval(intervalId)
      controller.abort()
    }
  }, [token])

  return (
    <section
      className="active-trips municipal-technical-metrics"
      aria-labelledby="municipal-technical-metrics-title"
    >
      <h3 id="municipal-technical-metrics-title">Technical Metrics</h3>
      {loading && !snapshot && (
        <p className="municipal-technical-metrics__status" role="status">
          Loading technical metrics…
        </p>
      )}
      {refreshing && snapshot && (
        <p className="municipal-technical-metrics__refreshing" role="status">
          Refreshing technical metrics…
        </p>
      )}
      {error && (
        <p className="hub-message hub-message--error" role="alert">
          {error}
        </p>
      )}

      {snapshot && (
        <>
          <div className="municipal-technical-metrics__grid">
            <MetricCard
              label="Booking API latency (p95)"
              value={formatMilliseconds(snapshot.bookingApiLatencyP95Millis)}
            />
            <MetricCard
              label="Hub list API latency (p95)"
              value={formatMilliseconds(snapshot.hubListApiLatencyP95Millis)}
            />
            <MetricCard
              label="Hub detail API latency (p95)"
              value={formatMilliseconds(snapshot.hubDetailApiLatencyP95Millis)}
            />
            <MetricCard
              label="API error rate"
              value={formatPercent(snapshot.apiErrorRatePercent)}
            />
            <MetricCard
              label="Telemetry processing lag"
              value={formatSeconds(snapshot.telemetryProcessingLagSeconds)}
              status={
                snapshot.telemetryDelayed
                  ? { text: 'Delayed', className: 'municipal-technical-metrics__delayed' }
                  : null
              }
            />
          </div>
          {snapshot.telemetryFreshnessMessage && (
            <p className="municipal-technical-metrics__freshness" role="status">
              {snapshot.telemetryFreshnessMessage}
            </p>
          )}
        </>
      )}
    </section>
  )
}

function MetricCard({ label, value, status }) {
  return (
    <article
      className="municipal-technical-metrics__card"
      role="group"
      aria-label={label}
    >
      <p className="municipal-technical-metrics__label">{label}</p>
      <p className="municipal-technical-metrics__value">{value}</p>
      {status && <p className={status.className}>{status.text}</p>}
    </article>
  )
}

function formatNumber(value) {
  return value == null ? 'N/A' : String(Number(Number(value).toFixed(2)))
}

function formatMilliseconds(value) {
  return value == null ? 'N/A' : `${formatNumber(value)} ms`
}

function formatPercent(value) {
  return value == null ? 'N/A' : `${formatNumber(value)}%`
}

function formatSeconds(value) {
  return value == null ? 'N/A' : `${formatNumber(value)} s`
}
