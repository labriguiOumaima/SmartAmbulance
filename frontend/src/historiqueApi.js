const STATUS_LABELS = {
  EN_ATTENTE: 'En attente',
  AFFECTEE: 'Attribuée',
  EN_COURS: 'En cours',
  EN_ROUTE: 'En cours',
  AU_POINT_DE_SOINS: 'Au point de soins',
  ARRIVEE: 'Terminée',
  TERMINEE: 'Terminée',
  ERREUR: 'Erreur',
}

function formatDate(value) {
  if (!value) return 'Date non renseignée'

  const date = new Date(value)

  if (Number.isNaN(date.getTime())) {
    return 'Date non renseignée'
  }

  return new Intl.DateTimeFormat('fr-MA', {
    dateStyle: 'short',
    timeStyle: 'short',
    timeZone: 'Africa/Casablanca',
  }).format(date)
}

export async function getHistory() {
  let response

  try {
    response = await fetch(
      '/api/historique/interventions',
      {
        credentials: 'include',
        cache: 'no-store',
      }
    )
  } catch {
    throw new Error('Backend inaccessible.')
  }

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    throw new Error(
      response.status === 401
        ? 'Session expirée. Reconnecte-toi.'
        : data?.message ||
          `Erreur ${response.status}`
    )
  }

  if (!Array.isArray(data)) {
    throw new Error('Historique reçu invalide.')
  }

  return data.map((intervention) => ({
    id: intervention.id,

    reference:
      'INT-' + String(intervention.id).padStart(3, '0'),

    date: formatDate(intervention.dateCreation),

    destination:
      intervention.destinationNom ||
      'Destination non renseignée',

    statut:
      STATUS_LABELS[intervention.statut] ||
      intervention.statut ||
      'Non renseigné',

    badge:
      intervention.statut === 'ERREUR'
        ? 'danger'
        : ['ARRIVEE', 'TERMINEE'].includes(
            intervention.statut
          )
          ? 'ok'
          : 'warn',
  }))
}