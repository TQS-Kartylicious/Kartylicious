import { apiFetch } from './apiClient.js'

function idempotencyHeaders(idempotencyKey) {
  return idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}
}

export async function getTripHistory(token) {
  const response = await apiFetch('/api/rides', {}, token)
  if (!response.ok) throw new Error('We could not load your trip history.')
  return response.json()
}

export async function getActiveRide(token) {
  const response = await apiFetch('/api/rides/active', {}, token)
  if (response.status === 204) return null
  if (!response.ok) throw new Error('We could not load your active ride.')
  return response.json()
}

export async function getDepositQuote(amount, token) {
  const response = await apiFetch(
    `/api/rides/deposit-quote?amount=${encodeURIComponent(amount)}`,
    {},
    token,
  )
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not estimate this deposit.')
  return body
}

export async function startRide(request, token, idempotencyKey) {
  const response = await apiFetch('/api/rides', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...idempotencyHeaders(idempotencyKey),
    },
    body: JSON.stringify(request),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    const failure = new Error(
      body.message || body.detail || 'We could not start this ride. Please try again.',
    )
    failure.requiresAction = body.requiresAction === true
    failure.clientSecret = body.clientSecret || null
    failure.pending = body.pending === true
    failure.retryable = body.retryable === true
    throw failure
  }
  return body
}

export async function endRide(rideId, request, token) {
  const response = await apiFetch(`/api/rides/${rideId}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(request),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not end this ride.')
  return body
}
