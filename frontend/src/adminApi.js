import { getCsrf } from './api.js'

const BASE = '/api/admin'

async function http(path, options = {}) {
  const method = (options.method || 'GET').toUpperCase()
  const headers = new Headers(options.headers || {})

  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const csrf = await getCsrf()
    headers.set(csrf.headerName, csrf.token)
  }

  let body

  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json')
    body = JSON.stringify(options.body)
  }

  let response

  try {
    response = await fetch(BASE + path, {
      ...options,
      method,
      headers,
      body,
      credentials: 'include',
      cache: 'no-store',
    })
  } catch {
    throw new Error('Backend inaccessible.')
  }

  if (response.status === 204) return null

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    if (response.status === 401) {
      throw new Error('Session expirée. Reconnecte-toi.')
    }

    if (response.status === 403) {
      throw new Error(
        'Accès administrateur requis ou jeton CSRF invalide.'
      )
    }

    throw new Error(
      data?.message ||
        `Erreur ${response.status}`
    )
  }

  return data
}

function formatDate(value) {
  const date = new Date(value)

  if (!value || Number.isNaN(date.getTime())) {
    return 'Date non renseignée'
  }

  return new Intl.DateTimeFormat('fr-MA', {
    dateStyle: 'short',
    timeStyle: 'short',
    timeZone: 'Africa/Casablanca',
  }).format(date)
}

const LABELS = {
  EN_ATTENTE: 'En attente',
  AFFECTEE: 'Attribuée',
  EN_COURS: 'En cours',
  EN_ROUTE: 'En cours',
  AU_POINT_DE_SOINS: 'Au point de soins',
  ARRIVEE: 'Terminée',
  TERMINEE: 'Terminée',
  ERREUR: 'Erreur',
}

export function getDrivers() {
  return http('/drivers')
}

export function saveDriver(driver) {
  const body = {
    nom: driver.nom.trim(),
    email: driver.email.trim(),
    actif: driver.actif ?? true,
  }

  if (!driver.id) {
    body.password = driver.password
  }

  return http(
    driver.id ? `/drivers/${driver.id}` : '/drivers',
    {
      method: driver.id ? 'PUT' : 'POST',
      body,
    }
  )
}

export function deleteDriver(id) {
  return http(`/drivers/${id}`, {
    method: 'DELETE',
  })
}

export async function getAllInterventions() {
  const data = await http('/interventions')

  return data.map((mission) => ({
    ...mission,
    reference:
      'INT-' + String(mission.id).padStart(3, '0'),
    dateLabel: formatDate(mission.date),
    statutLabel:
      LABELS[mission.statut] || mission.statut,
  }))
}

export function saveIntervention(mission) {
  return http(
    mission.id
      ? `/interventions/${mission.id}`
      : '/interventions',
    {
      method: mission.id ? 'PUT' : 'POST',
      body: {
        destinationCode: mission.destinationCode,
        description: mission.description || '',
      },
    }
  )
}

export function deleteIntervention(id) {
  return http(`/interventions/${id}`, {
    method: 'DELETE',
  })
}

export function assignIntervention(id, chauffeurId) {
  return http(`/interventions/${id}/assign`, {
    method: 'POST',
    body: {
      chauffeurId:
        chauffeurId === null
          ? null
          : Number(chauffeurId),
    },
  })
}