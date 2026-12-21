import { sleep } from 'k6'
import exec from 'k6/execution'
import { Counter, Rate, Trend } from 'k6/metrics'
import { json, request, requestMetrics, summaryTrendStats, writeSummary } from './common.js'

const suite = __ENV.SUITE
const input = JSON.parse(open('/performance/input.json'))
const warmupMs = 30_000
const recordBooking = requestMetrics('booking')
const recordCleanup = requestMetrics('cleanup')
const recordHubList = requestMetrics('hub_list')
const recordHubDetail = requestMetrics('hub_detail')
const recordBrowse = requestMetrics('health')
const recordTripActivity = requestMetrics('trip_activity', 'expected_4xx')
const bookingSuccessLatency = new Trend('booking_success_latency_ms', true)
const bookingSuccessRate = new Rate('booking_success_rate')
const bookingPeakErrors = new Rate('booking_peak_http_5xx_rate')
const discoveryPeakErrors = new Rate('discovery_peak_http_5xx_rate')
const healthAvailability = new Rate('health_availability')
const healthProbeOverruns = new Counter('health_probe_overruns')
const soakFirstListLatency = new Trend('soak_first_hub_list_latency_ms', true)
const soakSecondListLatency = new Trend('soak_second_hub_list_latency_ms', true)
const soakFirstDetailLatency = new Trend('soak_first_hub_detail_latency_ms', true)
const soakSecondDetailLatency = new Trend('soak_second_hub_detail_latency_ms', true)
const soakFirstListErrors = new Rate('soak_first_hub_list_error_rate')
const soakSecondListErrors = new Rate('soak_second_hub_list_error_rate')
const soakFirstDetailErrors = new Rate('soak_first_hub_detail_error_rate')
const soakSecondDetailErrors = new Rate('soak_second_hub_detail_error_rate')

const load = { executor: 'constant-vus', vus: 50, duration: '90s', gracefulStop: '15s' }
const soakLoad = { executor: 'constant-vus', vus: 50, duration: '10m', gracefulStop: '15s' }
const probe = {
  executor: 'shared-iterations', vus: 1, iterations: 60, maxDuration: '65s', gracefulStop: '5s',
}

const thresholds = {
  booking: {
    booking_latency_ms: ['p(95)<500'],
    booking_success_latency_ms: ['p(95)<500'],
    booking_success_rate: ['rate>0.90'],
    booking_conflicts: ['count>0'],
    booking_unexpected: ['count==0'],
    cleanup_unexpected: ['count==0'],
    booking_http_5xx_rate: ['rate<0.01'],
    booking_peak_http_5xx_rate: ['rate<0.01'],
  },
  discovery: {
    hub_list_latency_ms: ['p(95)<300'],
    hub_detail_latency_ms: ['p(95)<300'],
    hub_list_unexpected: ['count==0'],
    hub_detail_unexpected: ['count==0'],
    discovery_peak_http_5xx_rate: ['rate<0.01'],
  },
  'trip-activity': {
    trip_activity_http_5xx_rate: ['rate<0.01'],
    trip_activity_successes: ['count>0'],
    trip_activity_expected_4xx: ['count>0'],
    trip_activity_unexpected: ['count==0'],
  },
  health: { health_availability: ['rate>=0.995'], health_requests: ['count==60'] },
  soak: {
    hub_list_latency_ms: ['p(95)<300'],
    hub_detail_latency_ms: ['p(95)<300'],
    hub_list_unexpected: ['count==0'],
    hub_detail_unexpected: ['count==0'],
    discovery_peak_http_5xx_rate: ['rate<0.01'],
    soak_first_hub_list_latency_ms: ['p(95)<300'],
    soak_second_hub_list_latency_ms: ['p(95)<300'],
    soak_first_hub_detail_latency_ms: ['p(95)<300'],
    soak_second_hub_detail_latency_ms: ['p(95)<300'],
    soak_first_hub_list_error_rate: ['rate<0.01'],
    soak_second_hub_list_error_rate: ['rate<0.01'],
    soak_first_hub_detail_error_rate: ['rate<0.01'],
    soak_second_hub_detail_error_rate: ['rate<0.01'],
  },
}

export const options = {
  scenarios: { [suite]: suite === 'health' ? probe : suite === 'soak' ? soakLoad : load },
  thresholds: thresholds[suite],
  summaryTrendStats,
}

if (suite === 'health') options.thresholds.health_probe_overruns = ['count==0']

if (suite === 'booking') {
  // Cancellation URLs contain a fresh booking ID. Keep one series per request outcome.
  options.systemTags = ['status', 'method', 'scenario', 'expected_response', 'error_code']
}

function countServerError(rate, response, expectedConflict = false) {
  if (response.status !== 0 && !expectedConflict) rate.add(response.status >= 500)
}

function book(token, index, measured) {
  const mode = exec.vu.iterationInScenario % 20 === 0
  const kart = mode ? { hubId: 'perf-hub-5', kartId: 'perf-conflict' } : input.karts[index]
  const response = request('POST', '/api/bookings', token, { ...kart, ...input.window })
  const payload = json(response)
  const success = !mode && response.status === 200 && typeof payload?.id === 'string' &&
    payload.status === 'ACTIVE' && payload.kartId === kart.kartId
  const conflict = mode && response.status === 409 && payload?.message === 'The kart is no longer available.'

  if (measured) {
    recordBooking(response, success, conflict)
    bookingSuccessRate.add(success)
    countServerError(bookingPeakErrors, response, conflict)
    if (success) bookingSuccessLatency.add(response.timings.duration)
  }

  if (response.status === 200 && typeof payload?.id === 'string') {
    const cancellation = request('PATCH', `/api/bookings/${payload.id}`, token, { status: 'CANCELLED' })
    const cancelled = cancellation.status === 200 && json(cancellation)?.status === 'CANCELLED'
    if (measured) {
      recordCleanup(cancellation, cancelled)
      countServerError(bookingPeakErrors, cancellation)
    } else if (!cancelled) {
      exec.test.abort(`Warm-up cancellation failed with status ${cancellation.status}`)
    }
  }
  if (!measured && !success && !conflict) {
    exec.test.abort(`Warm-up booking failed with status ${response.status}`)
  }
}

function discover(token, index, measured) {
  const hubId = input.hubs[(index + exec.vu.iterationInScenario) % input.hubs.length]
  const list = request('GET', '/api/hubs', token)
  const detail = request('GET', `/api/hubs/${hubId}`, token)
  const hubs = json(list)
  const hub = json(detail)
  const listValid = list.status === 200 && Array.isArray(hubs) &&
    input.hubs.every((id) => hubs.some((item) =>
      item.id === id && typeof item.name === 'string' && Number.isInteger(item.availableKartCount)))
  const detailValid = detail.status === 200 && hub?.id === hubId && typeof hub.address === 'string' &&
    Array.isArray(hub.karts) && hub.karts.length > 0 && hub.karts.every((kart) =>
      typeof kart.id === 'string' && Number.isInteger(kart.batteryLevel) &&
      typeof kart.status === 'string' && typeof kart.selectable === 'boolean')
  if (measured) {
    recordHubList(list, listValid)
    recordHubDetail(detail, detailValid)
    countServerError(discoveryPeakErrors, list)
    countServerError(discoveryPeakErrors, detail)
    if (suite === 'soak') {
      const firstHalf = Date.now() - exec.scenario.startTime < 5 * 60_000
      const listLatency = firstHalf ? soakFirstListLatency : soakSecondListLatency
      const detailLatency = firstHalf ? soakFirstDetailLatency : soakSecondDetailLatency
      const listErrors = firstHalf ? soakFirstListErrors : soakSecondListErrors
      const detailErrors = firstHalf ? soakFirstDetailErrors : soakSecondDetailErrors
      listLatency.add(list.timings.duration)
      detailLatency.add(detail.timings.duration)
      listErrors.add(!listValid)
      detailErrors.add(!detailValid)
    }
  } else if (!listValid || !detailValid) {
    exec.test.abort(`Warm-up discovery failed with statuses ${list.status}/${detail.status}`)
  }
}

function tripActivity(token, index) {
  const rideId = input.activeRides[index]
  const receiptId = input.completedRides[index]

  const reservations = request('GET', '/api/bookings/active', token)
  const bookings = json(reservations)
  recordTripActivity(reservations, reservations.status === 200 && Array.isArray(bookings) &&
    bookings.length === 0)

  const active = request('GET', '/api/rides/active', token)
  const ride = json(active)
  recordTripActivity(active, active.status === 200 && ride?.id === rideId &&
    typeof ride.estimatedCharge === 'number')

  const history = request('GET', '/api/rides', token)
  const trips = json(history)
  recordTripActivity(history, history.status === 200 && Array.isArray(trips) &&
    trips.length === 1 && trips[0].id === receiptId)

  const receipt = request('GET', `/api/rides/${receiptId}/receipt`, token)
  const saved = json(receipt)
  const components = [saved?.fare?.baseFare, saved?.fare?.durationCharge, saved?.fare?.overtimeFee]
  recordTripActivity(receipt, receipt.status === 200 && saved?.id === receiptId &&
    components.every((amount) => typeof amount === 'number') &&
    components.reduce((total, amount) => total + Math.round(amount * 100), 0) ===
      Math.round(saved.finalCharge * 100))

  const otherReceipt = input.completedRides[(index + 1) % input.completedRides.length]
  const forbidden = request('GET', `/api/rides/${otherReceipt}/receipt`, token)
  recordTripActivity(forbidden, false, forbidden.status === 404 &&
    json(forbidden)?.message === 'Ride not found.')
}

export default function () {
  if (suite === 'health') {
    // Sample each of the 60 one-second slots once, including the slot starting at t=0.
    const slotEnd = exec.scenario.startTime + (exec.scenario.iterationInTest + 1) * 1000
    const response = request('GET', '/actuator/health')
    const up = response.status === 200 && json(response)?.status === 'UP'
    recordBrowse(response, up)
    healthAvailability.add(up)
    const remaining = slotEnd - Date.now()
    healthProbeOverruns.add(Number(remaining < 0))
    if (remaining > 0) sleep(remaining / 1000)
    return
  }
  const index = exec.vu.idInTest - 1
  const measured = suite === 'soak' || Date.now() - exec.scenario.startTime >= warmupMs
  if (suite === 'trip-activity') tripActivity(input.tokens[index], index)
  else if (suite === 'booking') book(input.tokens[index], index, measured)
  else discover(input.tokens[index], index, measured)
  sleep(0.25)
}

export function handleSummary(data) {
  return writeSummary(suite, data)
}
