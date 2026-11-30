// ============================================================
// api.js : seul fichier qui parle au backend (Spring Boot).
// ============================================================
export const USE_MOCK = true


export const USE_REAL_TRAJET = true

const BASE = '/api' // le proxy Vite envoie /api vers http://localhost:8080

const wait = (ms = 250) => new Promise((r) => setTimeout(r, ms))

async function http(path, options = {}) {
  const token = sessionStorage.getItem('token')
  const res = await fetch(BASE + path, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: options.body ? JSON.stringify(options.body) : undefined,
  })
  if (!res.ok) throw new Error(`Erreur ${res.status}`)
  return res.status === 204 ? null : res.json()
}

// ============================================================
// 1) TRAJET RÉEL : GET /api/interventions/1?accident=true|false
//    Réponse : { id, ambulance:{lat,lng}, destination:{lat,lng},
//                etaSeconds, route:[{lat,lng}, ...] }
// ============================================================
const toLatLng = (p) => [p.lat, p.lng]

function distanceKm(points) {
  const R = 6371
  const rad = (x) => (x * Math.PI) / 180
  let total = 0
  for (let i = 1; i < points.length; i++) {
    const [la1, lo1] = points[i - 1]
    const [la2, lo2] = points[i]
    const a =
      Math.sin(rad(la2 - la1) / 2) ** 2 +
      Math.cos(rad(la1)) * Math.cos(rad(la2)) * Math.sin(rad(lo2 - lo1) / 2) ** 2
    total += 2 * R * Math.asin(Math.sqrt(a))
  }
  return Math.round(total * 10) / 10
}

async function fetchReal(accident) {
  const res = await fetch(`${BASE}/interventions/1?accident=${accident}`)
  if (!res.ok) throw new Error('Erreur ' + res.status)
  return res.json()
}

async function getRealTrajet() {
  const normal = await fetchReal(false)
  const accident = mockScenario === 'accident'
  const data = accident ? await fetchReal(true) : normal

  const trajet = data.route.map(toLatLng)
  const initial = normal.route.map(toLatLng)

  return {
    id: 'INT-' + String(data.id).padStart(3, '0'),
    scenario: accident ? 'accident' : 'normal',
    etat: accident ? 'Détour recommandé' : 'Trajet nominal',
    badge: accident ? 'danger' : 'ok',
    message: accident
      ? 'Un accident bloque le trajet initial. La carte affiche le détour calculé.'
      : 'Aucun incident sur le trajet.',
    tempsRestantMin: Math.ceil(data.etaSeconds / 60),
    distanceKm: distanceKm(trajet),
    ambulance: toLatLng(data.ambulance),
    destination: toLatLng(data.destination),
    trajet,
    trajetInitial: accident ? initial : null,
    // Le tronçon bloqué est le 1er du trajet initial : accident placé à son milieu
    accident: accident
      ? [(initial[0][0] + initial[1][0]) / 2, (initial[0][1] + initial[1][1]) / 2]
      : null,
    feu: null,
  }
}

// ============================================================
// 2) DONNÉES FICTIVES (pour ce qui n'existe pas encore au backend)
// ============================================================
const DEST = [33.5902, -7.6032]
const AMB = [33.5731, -7.6298]
const initial = [AMB, [33.5760, -7.6230], [33.5790, -7.6170], [33.5830, -7.6110], [33.5870, -7.6070], DEST]
const detour = [AMB, [33.5700, -7.6200], [33.5740, -7.6120], [33.5800, -7.6050], [33.5860, -7.5990], [33.5890, -7.6000], DEST]
const redLightRoute = [AMB, [33.5770, -7.6210], [33.5810, -7.6140], [33.5850, -7.6090], DEST]

const SCENARIOS = {
  normal: {
    scenario: 'normal', etat: 'Trajet nominal', badge: 'ok',
    message: 'Aucun incident sur le trajet.',
    tempsRestantMin: 9, distanceKm: 3.4,
    ambulance: AMB, destination: DEST, trajet: initial, trajetInitial: null,
    accident: null, feu: null,
  },
  accident: {
    scenario: 'accident', etat: 'Détour recommandé', badge: 'danger',
    message: 'Un accident bloque le trajet initial. La carte affiche le détour calculé.',
    tempsRestantMin: 8, distanceKm: 3.1,
    ambulance: AMB, destination: DEST, trajet: detour, trajetInitial: initial,
    accident: [33.5810, -7.6140], feu: null,
  },
  feu: {
    scenario: 'feu', etat: 'Priorité en cours', badge: 'warn',
    message: 'Le feu simulé est adapté pour faciliter le passage. Le cycle normal reprend après l’ambulance.',
    tempsRestantMin: 7, distanceKm: 2.8,
    ambulance: AMB, destination: DEST, trajet: redLightRoute, trajetInitial: null,
    accident: null, feu: [33.5810, -7.6140],
  },
}

let mockScenario = 'normal'
export const setMockScenario = (s) => { mockScenario = s }

let drivers = [
  { id: 'd1', nom: 'Amine S.', email: 'amine@exemple.ma', actif: true },
  { id: 'd2', nom: 'Nadia L.', email: 'nadia@exemple.ma', actif: true },
  { id: 'd3', nom: 'Yassine B.', email: 'yassine@exemple.ma', actif: false },
]
let interventions = [
  { id: 'INT-024', destination: 'Centre hospitalier Al Amal', date: '17/11/2026 · 10 h 42', statut: 'En cours', chauffeurId: null },
  { id: 'INT-021', destination: 'Centre hospitalier Al Amal', date: '16/11/2026', statut: 'Terminée', chauffeurId: 'd1' },
  { id: 'INT-018', destination: 'Clinique An Nour', date: '14/11/2026', statut: 'Terminée', chauffeurId: 'd1' },
  { id: 'INT-015', destination: 'Centre hospitalier Al Amal', date: '12/11/2026', statut: 'Terminée', chauffeurId: 'd1' },
]

// ============================================================
// 3) FONCTIONS UTILISÉES PAR LES PAGES
// ============================================================
export async function login(email, password) {
  if (USE_MOCK) {
    await wait()
    if (!email || !password) throw new Error('Identifiants invalides')
    const isAdmin = email.startsWith('sara') || email.startsWith('admin')
    return { token: 'fake-token', nom: isAdmin ? 'Sara E.' : 'Amine S.', role: isAdmin ? 'ADMIN' : 'CHAUFFEUR' }
  }
  return http('/auth/login', { method: 'POST', body: { email, password } }) // -> { token, nom, role }
}

// Page "Trajet en cours" (rafraîchie toutes les 2 s)
export async function getActiveIntervention() {
 
  if (USE_REAL_TRAJET && mockScenario !== 'feu') {
    try {
      return await getRealTrajet()
    } catch {
      
    }
  }
  if (USE_MOCK) { await wait(100); return { id: 'INT-024', ...SCENARIOS[mockScenario] } }
  return http('/interventions/active')
}

export async function getHistory() {
  if (USE_MOCK) { await wait(); return interventions.filter((i) => i.chauffeurId === 'd1') }
  return http('/interventions/history')
}

export async function getDrivers() {
  if (USE_MOCK) { await wait(); return [...drivers] }
  return http('/admin/drivers')
}

export async function saveDriver(d) {
  if (USE_MOCK) {
    await wait()
    if (d.id) drivers = drivers.map((x) => (x.id === d.id ? { ...x, ...d } : x))
    else drivers = [...drivers, { ...d, id: 'd' + Date.now(), actif: true }]
    return d
  }
  return d.id
    ? http(`/admin/drivers/${d.id}`, { method: 'PUT', body: d })
    : http('/admin/drivers', { method: 'POST', body: d })
}

export async function getAllInterventions() {
  if (USE_MOCK) { await wait(); return [...interventions] }
  return http('/admin/interventions')
}

export async function assignIntervention(interventionId, chauffeurId) {
  if (USE_MOCK) {
    await wait()
    interventions = interventions.map((i) => (i.id === interventionId ? { ...i, chauffeurId } : i))
    return null
  }
  return http(`/admin/interventions/${interventionId}/assign`, { method: 'POST', body: { chauffeurId } })
}