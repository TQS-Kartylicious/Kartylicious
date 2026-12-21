import { useEffect, useRef, useState } from 'react'
import { getBusinessKpis } from '../api/municipalApi.js'
import { useAuth } from '../auth/AuthContext.jsx'

const EMPTY_PERIOD_MESSAGE = 'No data available for this period.'

export default function MunicipalBusinessKpis() {
  const { token } = useAuth()
  const initialPeriod = useRef(defaultPeriod())
  const [startDate, setStartDate] = useState(initialPeriod.current.start)
  const [endDate, setEndDate] = useState(initialPeriod.current.end)
  const [kpis, setKpis] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let current = true
    getBusinessKpis(initialPeriod.current.start, initialPeriod.current.end, token)
      .then((result) => {
        if (current) setKpis(result)
      })
      .catch((failure) => {
        if (current) setError(failure.message)
      })
      .finally(() => {
        if (current) setLoading(false)
      })
    return () => {
      current = false
    }
  }, [token])

  async function applyFilter(event) {
    event.preventDefault()
    setLoading(true)
    setError('')
    try {
      setKpis(await getBusinessKpis(startDate, endDate, token))
    } catch (failure) {
      setKpis(null)
      setError(failure.message)
    } finally {
      setLoading(false)
    }
  }

  const slaStatus =
    kpis?.availabilityPercent == null
      ? 'SLA unavailable'
      : kpis.slaMet
        ? 'SLA met'
        : 'SLA breached'
  const slaClass =
    kpis?.availabilityPercent == null
      ? 'municipal-kpis__sla--unavailable'
      : kpis.slaMet
        ? 'municipal-kpis__sla--met'
        : 'municipal-kpis__sla--breached'

  return (
    <section className="active-trips municipal-kpis" aria-labelledby="municipal-kpis-title">
      <h2 id="municipal-kpis-title">Business KPIs</h2>
      <p className="municipal-kpis__intro">
        Review service use, maintenance performance and the fleet availability SLA for a chosen
        period.
      </p>

      <form className="booking-panel municipal-kpis__filter" onSubmit={applyFilter}>
        <label>
          Start date
          <input
            type="date"
            value={startDate}
            onChange={(event) => setStartDate(event.target.value)}
          />
        </label>
        <label>
          End date
          <input
            type="date"
            value={endDate}
            onChange={(event) => setEndDate(event.target.value)}
          />
        </label>
        <button className="booking-confirm" type="submit" disabled={loading}>
          Apply filter
        </button>
      </form>

      {loading && <p className="municipal-kpis__status" role="status">Loading business KPIs…</p>}
      {error && (
        <p className="hub-message hub-message--error" role="alert">
          {error}
        </p>
      )}

      {kpis && !loading && (
        <>
          {!kpis.hasData && (
            <p className="hub-message" role="status">
              {kpis.message || EMPTY_PERIOD_MESSAGE}
            </p>
          )}

          <div className="municipal-kpis__grid">
            <article
              className="municipal-kpis__card"
              role="group"
              aria-labelledby="kpi-utilization-label"
            >
              <p className="municipal-kpis__label" id="kpi-utilization-label">
                Utilization
              </p>
              <p className="municipal-kpis__value">{formatPercent(kpis.utilizationPercent)}</p>
              <p className="municipal-kpis__note">
                Estimated from the current non-retired fleet size and elapsed period time;
                historical fleet capacity is not tracked.
              </p>
            </article>

            <article className="municipal-kpis__card" role="group" aria-labelledby="kpi-uses-label">
              <p className="municipal-kpis__label" id="kpi-uses-label">
                Uses per day
              </p>
              <p className="municipal-kpis__value">{formatNumber(kpis.usesPerDay)}</p>
              <p className="municipal-kpis__note">
                Rides started within the selected period, divided by its inclusive calendar days.
              </p>
            </article>

            <article
              className="municipal-kpis__card"
              role="group"
              aria-labelledby="kpi-repair-label"
            >
              <p className="municipal-kpis__label" id="kpi-repair-label">
                Average time to repair
              </p>
              <p className="municipal-kpis__value">
                {kpis.averageRepairTimeHours == null
                  ? 'N/A'
                  : `${formatNumber(kpis.averageRepairTimeHours)} h`}
              </p>
              <p className="municipal-kpis__note">
                Average of maintenance tickets closed within the selected period. Open tickets are
                excluded.
              </p>
            </article>

            <article className="municipal-kpis__card" role="group" aria-labelledby="kpi-sla-label">
              <p className="municipal-kpis__label" id="kpi-sla-label">
                Fleet availability SLA
              </p>
              <div
                className="municipal-kpis__comparison"
                role="group"
                aria-label="Current availability compared with SLA target"
              >
                <div
                  className="municipal-kpis__comparison-item"
                  role="group"
                  aria-label="Current availability"
                >
                  <p className="municipal-kpis__comparison-label">Current availability</p>
                  <p className="municipal-kpis__value municipal-kpis__comparison-value">
                    {formatPercent(kpis.availabilityPercent)}
                  </p>
                </div>
                <div
                  className="municipal-kpis__comparison-item"
                  role="group"
                  aria-label="SLA target"
                >
                  <p className="municipal-kpis__comparison-label">SLA target</p>
                  <p className="municipal-kpis__value municipal-kpis__comparison-value">
                    {formatPercent(kpis.slaTargetPercent)}
                  </p>
                </div>
              </div>
              <p className={`municipal-kpis__sla ${slaClass}`}>{slaStatus}</p>
              <p className="municipal-kpis__note">
                Current fleet availability snapshot, not historical availability. Only mini-karts
                with Available status are counted. {kpis.availableKarts} of {kpis.fleetSize}{' '}
                mini-karts are available for use.
              </p>
            </article>
          </div>
        </>
      )}
    </section>
  )
}

function defaultPeriod() {
  const today = new Date()
  const end = new Date(
    Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate()),
  )
  const start = new Date(end)
  start.setUTCDate(start.getUTCDate() - 29)
  return { start: dateInputValue(start), end: dateInputValue(end) }
}

function dateInputValue(date) {
  return date.toISOString().slice(0, 10)
}

function formatNumber(value) {
  if (value === null || value === undefined) return 'N/A'
  return String(Number(Number(value).toFixed(2)))
}

function formatPercent(value) {
  return value === null || value === undefined ? 'N/A' : `${formatNumber(value)}%`
}
