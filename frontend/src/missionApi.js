async function read(path) {
  const response = await fetch(path, { credentials: 'include', cache: 'no-store' })
  const data = await response.json().catch(() => null)
  if (!response.ok) {
    const error = new Error(response.status === 401 ? 'Session expirée. Reconnecte-toi.' : data?.message || `Erreur ${response.status}`)
    error.status = response.status
    throw error
  }
  if (!Array.isArray(data)) throw new Error('Liste des missions ou destinations invalide.')
  return data
}
export const getAssignedMissions = () => read('/api/chauffeur/missions')
export const getDestinations = () => read('/api/destinations')
