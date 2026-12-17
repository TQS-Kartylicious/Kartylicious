import { apiFetch } from './apiClient.js'

async function request(path, token, method = 'GET', data, signal) {
  const options = { method }
  if (signal) options.signal = signal
  if (data !== undefined) {
    options.headers = { 'Content-Type': 'application/json' }
    options.body = JSON.stringify(data)
  }
  const response = await apiFetch(`/api/municipal${path}`, options, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'The municipal rule operation failed.')
  return body
}

export const getMunicipalRules = (token) => request('/rules', token)

export const updateMaximumReservationDuration = (minutes, token) =>
  request('/rules', token, 'PUT', { maximumReservationDurationMinutes: minutes })

export const getMunicipalHubs = (token) => request('/hubs', token)

export const updateHubCapacity = (hubId, capacity, token) =>
  request(`/hubs/${encodeURIComponent(hubId)}/capacity`, token, 'PUT', { capacity })

export function getBusinessKpis(startDate, endDate, token) {
  const query = new URLSearchParams({ startDate, endDate })
  return request(`/business-kpis?${query.toString()}`, token)
}

export const getTechnicalMetrics = (token, signal) =>
  request('/technical-metrics', token, 'GET', undefined, signal)
