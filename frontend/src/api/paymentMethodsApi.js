import { apiFetch } from './apiClient.js'

export async function getPaymentMethod(token) {
  const response = await apiFetch('/api/account/payment-method', {}, token)
  if (response.status === 204) return null
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    throw new Error(
      body.message || body.detail || 'We could not load your payment method.',
    )
  }
  return response.json()
}

/**
 * Starts a provider-hosted setup. Card data is only ever entered in the provider's iframe; the
 * backend never receives a card number or CVV.
 */
export async function createPaymentMethodSetup(token) {
  const response = await apiFetch('/api/account/payment-method/setup-intent', {
    method: 'POST',
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(
      body.message || body.detail || 'We could not start the card setup. Check your Stripe test keys.',
    )
  }
  return body
}

/**
 * Confirms a setup that the browser already completed with the provider. Only the provider
 * SetupIntent identifier is sent to the backend.
 */
export async function confirmPaymentMethodSetup(setupIntentId, token) {
  const response = await apiFetch('/api/account/payment-method', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ setupIntentId }),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(
      body.message || body.detail || 'We could not save your payment method. Try again.',
    )
  }
  return body
}
