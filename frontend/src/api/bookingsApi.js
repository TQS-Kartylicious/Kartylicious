import { apiFetch } from './apiClient.js'

function idempotencyHeaders(idempotencyKey) {
  return idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}
}

export async function createBooking(request, token, idempotencyKey) {
  const response = await apiFetch('/api/bookings', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...idempotencyHeaders(idempotencyKey),
    },
    body: JSON.stringify(request),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    const failure = new Error(body.message || 'We could not confirm this booking.')
    failure.requiresAction = body.requiresAction === true
    failure.pending = body.pending === true
    failure.clientSecret = body.clientSecret || null
    throw failure
  }
  return body
}

export async function getActiveBookings(token) {
  const response = await apiFetch('/api/bookings/active', {}, token)
  if (!response.ok) throw new Error('We could not load your active trips.')
  return response.json()
}

export async function cancelBooking(bookingId, token) {
  const response = await apiFetch(`/api/bookings/${bookingId}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status: 'CANCELLED' }),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not cancel this reservation.')
  return body
}
