import { apiFetch } from './apiClient.js'

export async function submitFault(report, token) {
  const response = await apiFetch('/api/fault-reports', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(report),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'We could not submit this report.')
  return body
}

export async function getFaults(path, token) {
  const response = await apiFetch(path, {}, token)
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    throw new Error(body.message || 'We could not load the maintenance records.')
  }
  return response.json()
}

export async function createMaintenanceTicket(ticket, token) {
  return ticketRequest('/api/maintenance-tickets', token, 'POST', ticket)
}

export async function assignMaintenanceTicket(ticketId, technicianId, token) {
  return ticketRequest(`/api/maintenance-tickets/${encodeURIComponent(ticketId)}/assignment`, token, 'PUT', {
    technicianId,
  })
}

export async function closeMaintenanceTicket(ticketId, resolutionDescription, token) {
  return ticketRequest(`/api/maintenance-tickets/${encodeURIComponent(ticketId)}`, token, 'PATCH', {
    resolutionDescription,
  })
}

async function ticketRequest(path, token, method, data) {
  const response = await apiFetch(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  }, token)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(body.message || 'The maintenance ticket could not be saved.')
  return body
}
