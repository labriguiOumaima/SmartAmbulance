import { getCsrf } from './api.js'

const BASE = '/api/simulation/accident'

async function send(path, options = {}) {
  let response

  try {
    response = await fetch(BASE + path, {
      ...options,
      credentials: 'include',
      cache: 'no-store',
    })
  } catch {
    throw new Error(
      'Backend inaccessible. Vérifie qu’il est démarré sur le port 8090.'
    )
  }

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    const error = new Error(
      response.status === 401
        ? 'Session expirée. Reconnecte-toi.'
        : data?.message ||
          data?.detail ||
          `Erreur ${response.status}`
    )

    error.status = response.status
    throw error
  }

  if (!data) {
    throw new Error('Réponse du backend invalide.')
  }

  return data
}

export async function getSimulationState() {
  return send('/etat')
}

export async function startSimulation(interventionId, detour) {
  const csrf = await getCsrf()

  const params = new URLSearchParams({
    interventionId: String(interventionId),
    detour: String(detour),
    gui: 'false',
    delaiMs: '250',
  })

  return send(`/executer?${params}`, {
    method: 'POST',
    headers: {
      [csrf.headerName]: csrf.token,
    },
  })
}