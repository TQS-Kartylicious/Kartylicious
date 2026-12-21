import { apiFetch } from './apiClient.js'

export async function getPaymentMethod(token) {
  const response = await apiFetch('/api/me/payment-method', {}, token)
  if (response.status === 204) return { method: null, etag: null }
  if (response.status === 503) throw new Error('Payment service unavailable. Please try again later.')
  if (!response.ok) throw new Error('We could not load your payment method.')
  return { method: await response.json(), etag: response.headers.get('ETag') }
}

export async function savePaymentMethod(card, token) {
  const response = await apiFetch(
    '/api/me/payment-method',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(card),
    },
    token,
  )
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not save your payment method.')
  return { method: body, etag: response.headers.get('ETag') }
}

export async function replacePaymentMethod(card, etag, token) {
  const response = await apiFetch(
    '/api/me/payment-method',
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json', 'If-Match': etag || '' },
      body: JSON.stringify(card),
    },
    token,
  )
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not update your payment method.')
  return { method: body, etag: response.headers.get('ETag') }
}

export async function removePaymentMethod(etag, token) {
  const response = await apiFetch(
    '/api/me/payment-method',
    {
      method: 'DELETE',
      headers: { 'If-Match': etag || '' },
    },
    token,
  )
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    throw new Error(body.message || 'We could not remove your payment method.')
  }
}
