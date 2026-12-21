import { apiFetch } from './apiClient.js'

export async function getPaymentMethod(token) {
  const response = await apiFetch('/api/me/payment-method', {}, token)
  if (response.status === 204) return null
  if (!response.ok) throw new Error('We could not load your payment method.')
  return response.json()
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
  return body
}
