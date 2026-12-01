import { getCsrf } from './api.js'
const BASE = '/api/simulation/feu'
async function request(path, options = {}) {
  let response
  try {
    response = await fetch(BASE + path, { ...options, credentials: 'include', cache: 'no-store' })
  } catch {
    throw new Error('Backend inaccessible. Vérifie qu’il est démarré sur le port 8090.')
  }
  const data = await response.json().catch(() => null)
  if (!response.ok) {
    const error = new Error(response.status === 401 ? 'Session expirée. Reconnecte-toi.'
      : data?.message || data?.detail || `Erreur ${response.status}`)
    error.status = response.status
    throw error
  }
  if (!data) throw new Error('Réponse de la simulation invalide.')
  return data
}
export const getFeuScene = () => request('/scene')
export async function startFeuSimulation(interventionId) {
  const csrf = await getCsrf()
  const params = new URLSearchParams({ interventionId: String(interventionId), priorite: 'true', delaiMs: '500' })
  return request(`/executer?${params}`, { method: 'POST', headers: { [csrf.headerName]: csrf.token } })
}
