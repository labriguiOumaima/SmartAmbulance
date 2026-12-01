// ============================================================
// AUTHENTIFICATION : backend réel.
// AUTRES ÉCRANS : maquettes conservées pour cette étape.
// ============================================================

export const USE_MOCK = true

// L'ancien trajet de démonstration est désactivé.
// Le suivi SUMO sera branché dans une prochaine étape.
export const USE_REAL_TRAJET = false

const BASE = '/api'

const wait = (ms = 250) =>
  new Promise((resolve) => setTimeout(resolve, ms))

class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

// ============================================================
// 1. COMMUNICATION AVEC SPRING BOOT
// ============================================================

async function request(path, options = {}) {
  const {
    headers: suppliedHeaders,
    body,
    ...otherOptions
  } = options

  const headers = new Headers(suppliedHeaders || {})
  let payload

  if (body !== undefined && body !== null) {
    if (body instanceof URLSearchParams) {
      headers.set(
        'Content-Type',
        'application/x-www-form-urlencoded;charset=UTF-8'
      )

      payload = body.toString()
    } else {
      headers.set('Content-Type', 'application/json')
      payload = JSON.stringify(body)
    }
  }

  let response

  try {
    response = await fetch(BASE + path, {
      ...otherOptions,
      headers,
      body: payload,
      credentials: 'include',
      cache: 'no-store',
    })
  } catch {
    throw new Error(
      'Impossible de joindre le backend. Vérifie qu’il tourne sur le port 8090.'
    )
  }

  if (response.status === 204) {
    return null
  }

  const text = await response.text()
  let data = null

  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      if (response.ok) {
        throw new Error('Réponse inattendue du serveur.')
      }
    }
  }

  if (!response.ok) {
    throw new ApiError(
      data?.message ||
        data?.detail ||
        data?.error ||
        `Erreur ${response.status}`,
      response.status
    )
  }

  return data
}

export async function getCsrf() {
  const data = await request('/auth/csrf')

  if (!data?.headerName || !data?.token) {
    throw new Error('Jeton CSRF absent de la réponse du serveur.')
  }

  return data
}

async function http(path, options = {}) {
  const method = (options.method || 'GET').toUpperCase()
  const headers = new Headers(options.headers || {})

  // Récupère automatiquement un jeton pour les actions
  // qui modifient des données ou la session.
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const csrf = await getCsrf()
    headers.set(csrf.headerName, csrf.token)
  }

  return request(path, {
    ...options,
    method,
    headers,
  })
}

// ============================================================
// 2. AUTHENTIFICATION RÉELLE
// ============================================================

export async function getCurrentUser() {
  try {
    return await http('/auth/me')
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      return null
    }

    throw error
  }
}

export async function login(email, password) {
  if (!email?.trim() || !password) {
    throw new Error('Renseigne ton email et ton mot de passe.')
  }

  const form = new URLSearchParams()

  form.set('email', email.trim())
  form.set('password', password)

  await http('/auth/login', {
    method: 'POST',
    body: form,
  })

  const account = await getCurrentUser()

  if (!account) {
    throw new Error(
      'Connexion reçue, mais la session n’a pas été retrouvée.'
    )
  }

  return account
}

export async function logout() {
  return http('/auth/logout', {
    method: 'POST',
  })
}

// ============================================================
// 3. DONNÉES DES MAQUETTES
// Ces données ne sont pas enregistrées dans PostgreSQL.
// ============================================================

function requireMock() {
  if (!USE_MOCK) {
    throw new Error(
      'Cet écran doit encore être branché sur les API réelles.'
    )
  }
}

const DEST = [33.5902, -7.6032]
const AMB = [33.5731, -7.6298]

const initial = [
  AMB,
  [33.5760, -7.6230],
  [33.5790, -7.6170],
  [33.5830, -7.6110],
  [33.5870, -7.6070],
  DEST,
]

const detour = [
  AMB,
  [33.5700, -7.6200],
  [33.5740, -7.6120],
  [33.5800, -7.6050],
  [33.5860, -7.5990],
  [33.5890, -7.6000],
  DEST,
]

const redLightRoute = [
  AMB,
  [33.5770, -7.6210],
  [33.5810, -7.6140],
  [33.5850, -7.6090],
  DEST,
]

const SCENARIOS = {
  normal: {
    scenario: 'normal',
    etat: 'Trajet nominal',
    badge: 'ok',
    message: 'Aucun incident sur le trajet.',
    tempsRestantMin: 9,
    distanceKm: 3.4,
    ambulance: AMB,
    destination: DEST,
    trajet: initial,
    trajetInitial: null,
    accident: null,
    feu: null,
  },

  accident: {
    scenario: 'accident',
    etat: 'Détour recommandé',
    badge: 'danger',
    message:
      'Un accident bloque le trajet initial. La carte affiche le détour calculé.',
    tempsRestantMin: 8,
    distanceKm: 3.1,
    ambulance: AMB,
    destination: DEST,
    trajet: detour,
    trajetInitial: initial,
    accident: [33.5810, -7.6140],
    feu: null,
  },

  feu: {
    scenario: 'feu',
    etat: 'Priorité en cours',
    badge: 'warn',
    message:
      'Le feu simulé est adapté pour faciliter le passage. Le cycle normal reprend après l’ambulance.',
    tempsRestantMin: 7,
    distanceKm: 2.8,
    ambulance: AMB,
    destination: DEST,
    trajet: redLightRoute,
    trajetInitial: null,
    accident: null,
    feu: [33.5810, -7.6140],
  },
}

let mockScenario = 'normal'

export const setMockScenario = (scenario) => {
  if (SCENARIOS[scenario]) {
    mockScenario = scenario
  }
}

let drivers = [
  {
    id: 'd1',
    nom: 'Amine S.',
    email: 'amine@exemple.ma',
    actif: true,
  },
  {
    id: 'd2',
    nom: 'Nadia L.',
    email: 'nadia@exemple.ma',
    actif: true,
  },
  {
    id: 'd3',
    nom: 'Yassine B.',
    email: 'yassine@exemple.ma',
    actif: false,
  },
]

let interventions = [
  {
    id: 'INT-024',
    destination: 'Centre hospitalier Al Amal',
    date: '17/11/2026 · 10 h 42',
    statut: 'En cours',
    chauffeurId: null,
  },
  {
    id: 'INT-021',
    destination: 'Centre hospitalier Al Amal',
    date: '16/11/2026',
    statut: 'Terminée',
    chauffeurId: 'd1',
  },
  {
    id: 'INT-018',
    destination: 'Clinique An Nour',
    date: '14/11/2026',
    statut: 'Terminée',
    chauffeurId: 'd1',
  },
  {
    id: 'INT-015',
    destination: 'Centre hospitalier Al Amal',
    date: '12/11/2026',
    statut: 'Terminée',
    chauffeurId: 'd1',
  },
]

// ============================================================
// 4. FONCTIONS DES ÉCRANS ENCORE EN MODE MAQUETTE
// ============================================================

export async function getActiveIntervention() {
  requireMock()
  await wait(100)

  return {
    id: 'INT-024',
    ...SCENARIOS[mockScenario],
  }
}

export async function getHistory() {
  requireMock()
  await wait()

  return interventions.filter(
    (intervention) => intervention.chauffeurId === 'd1'
  )
}

export async function getDrivers() {
  requireMock()
  await wait()

  return drivers.map((driver) => ({ ...driver }))
}

export async function saveDriver(driver) {
  requireMock()
  await wait()

  if (driver.id) {
    drivers = drivers.map((current) =>
      current.id === driver.id
        ? { ...current, ...driver }
        : current
    )

    return drivers.find(
      (current) => current.id === driver.id
    )
  }

  const created = {
    ...driver,
    id: 'd' + Date.now(),
    actif: true,
  }

  drivers = [...drivers, created]

  return created
}

export async function getAllInterventions() {
  requireMock()
  await wait()

  return interventions.map(
    (intervention) => ({ ...intervention })
  )
}

export async function assignIntervention(
  interventionId,
  chauffeurId
) {
  requireMock()
  await wait()

  interventions = interventions.map((intervention) =>
    intervention.id === interventionId
      ? { ...intervention, chauffeurId }
      : intervention
  )

  return null
}
// Modification du compte connecté, avec session et jeton CSRF.
export const updateMyAccount = (body) => http('/auth/me', { method: 'PATCH', body })
