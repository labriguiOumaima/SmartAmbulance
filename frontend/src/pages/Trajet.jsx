import { useEffect, useRef, useState } from 'react'

import {
  MapContainer,
  TileLayer,
  Polyline,
  CircleMarker,
  Tooltip,
  useMap,
} from 'react-leaflet'

import {
  getSimulationState,
  startSimulation,
} from '../simulationApi.js'

const CASABLANCA = [33.5731, -7.5898]

const RUNNING_STATUSES = new Set([
  'DEMARRAGE',
  'ATTENTE_DEPART',
  'EN_ROUTE',
  'AU_POINT_DE_SOINS',
])

const STATUS_LABELS = {
  INACTIVE: 'En attente',
  DEMARRAGE: 'Démarrage',
  ATTENTE_DEPART: 'Préparation du départ',
  EN_ROUTE: 'En route',
  AU_POINT_DE_SOINS: 'Au point de soins',
  ARRIVEE: 'Terminée',
  ERREUR: 'Erreur',
}

function toLatLng(point) {
  if (
    !point ||
    !Number.isFinite(point.lat) ||
    !Number.isFinite(point.lng)
  ) {
    return null
  }

  return [point.lat, point.lng]
}

function FitRoute({ points }) {
  const map = useMap()

  // Cette signature reste identique pendant le déplacement.
  // La carte ne se recentre donc pas à chaque actualisation.
  const signature = points
    .map(([lat, lng]) => `${lat},${lng}`)
    .join('|')

  useEffect(() => {
    if (!signature) return

    const bounds = signature.split('|').map((point) =>
      point.split(',').map(Number)
    )

    map.fitBounds(bounds, {
      padding: [40, 40],
      maxZoom: 16,
    })
  }, [map, signature])

  return null
}

function distanceKm(points) {
  if (points.length < 2) return null

  const radius = 6371
  const rad = (value) => (value * Math.PI) / 180

  let total = 0

  for (let i = 1; i < points.length; i++) {
    const [lat1, lng1] = points[i - 1]
    const [lat2, lng2] = points[i]

    const a =
      Math.sin(rad(lat2 - lat1) / 2) ** 2 +
      Math.cos(rad(lat1)) *
        Math.cos(rad(lat2)) *
        Math.sin(rad(lng2 - lng1) / 2) ** 2

    const bounded = Math.max(0, Math.min(1, a))

    total +=
      2 * radius * Math.asin(Math.sqrt(bounded))
  }

  return total
}

function formatDuration(seconds) {
  if (seconds === null) return '—'

  const minutes = Math.floor(seconds / 60)
  const remaining = seconds % 60

  if (minutes === 0) {
    return `${remaining} s`
  }

  return `${minutes} min ${String(remaining).padStart(2, '0')} s`
}

function statusMessage(state) {
  if (!state) {
    return 'Chargement du dernier état de la simulation.'
  }

  if (state.erreur) {
    return state.statut === 'ARRIVEE'
      ? 'Le trajet est terminé, mais son enregistrement doit être vérifié.'
      : 'La simulation a rencontré une erreur.'
  }

  switch (state.statut) {
    case 'INACTIVE':
      return 'Choisis un essai pour démarrer la simulation.'

    case 'DEMARRAGE':
    case 'ATTENTE_DEPART':
      return 'La simulation prépare le départ de l’ambulance.'

    case 'EN_ROUTE':
      return state.detourApplique
        ? 'L’ambulance suit le détour calculé par A*.'
        : 'L’ambulance suit le trajet sans détour.'

    case 'AU_POINT_DE_SOINS':
      return 'L’ambulance effectue son arrêt au point de soins.'

    case 'ARRIVEE':
      return 'L’ambulance a terminé son trajet.'

    default:
      return 'État transmis par la simulation.'
  }
}

export default function Trajet() {
  const [state, setState] = useState(null)
  const [pollError, setPollError] = useState('')
  const [actionError, setActionError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const mounted = useRef(false)
  const startLock = useRef(false)
  const revision = useRef(0)

  useEffect(() => {
    mounted.current = true

    let cancelled = false
    let timer
    let sessionExpired = false

    async function load() {
      const requestRevision = revision.current

      try {
        const snapshot = await getSimulationState()

        if (
          !cancelled &&
          requestRevision === revision.current
        ) {
          setState(snapshot)
          setPollError('')
        }
      } catch (error) {
        if (
          !cancelled &&
          requestRevision === revision.current
        ) {
          setPollError(error.message)

          if (error.status === 401) {
            sessionExpired = true
          }
        }
      } finally {
        if (!cancelled && !sessionExpired) {
          timer = setTimeout(load, 500)
        }
      }
    }

    load()

    return () => {
      cancelled = true
      mounted.current = false
      clearTimeout(timer)
    }
  }, [])

  async function launch(detour) {
    if (startLock.current) return

    startLock.current = true
    revision.current += 1

    setSubmitting(true)
    setActionError('')

    try {
      const result = await startSimulation(detour)

      if (mounted.current) {
        // Évite qu'une ancienne lecture remplace le résultat final.
        revision.current += 1

        if (result.etat) {
          setState(result.etat)
          setPollError('')
        }
      }
    } catch (error) {
      if (mounted.current) {
        setActionError(error.message)
      }
    } finally {
      startLock.current = false

      if (mounted.current) {
        setSubmitting(false)
      }
    }
  }

  const route = Array.isArray(state?.route)
    ? state.route.map(toLatLng).filter(Boolean)
    : []

  const ambulance = toLatLng(state?.position)

  const destination =
    route.length > 0 ? route[route.length - 1] : null

  const distance = distanceKm(route)

  const elapsed =
    Number.isFinite(state?.depart) &&
    Number.isFinite(state?.tempsSimulation)
      ? Math.max(
          0,
          Math.floor(
            state.tempsSimulation - state.depart
          )
        )
      : null

  const speed =
    ambulance && Number.isFinite(state?.vitesse)
      ? Math.round(state.vitesse * 3.6)
      : null

  const running =
    submitting || RUNNING_STATUSES.has(state?.statut)

  const badge =
    state?.statut === 'ERREUR' || state?.erreur
      ? 'danger'
      : state?.statut === 'ARRIVEE'
        ? 'ok'
        : 'warn'

  const label =
    STATUS_LABELS[state?.statut] || 'Chargement'

  return (
    <>
      <div className="row">
        <div>
          <h1>Trajet de l’ambulance</h1>

          <p className="muted">
            Destination · Point de soins du scénario
          </p>
        </div>

        {state && (
          <span className={`pill ${badge}`}>
            {label}
          </span>
        )}
      </div>

      <div className="demo">
        Essai :

        <button
          type="button"
          className={
            'chip' +
            (route.length > 0 &&
            !state?.detourApplique
              ? ' on'
              : '')
          }
          disabled={running || !state}
          onClick={() => launch(false)}
        >
          Sans détour
        </button>

        <button
          type="button"
          className={
            'chip' +
            (state?.detourApplique ? ' on' : '')
          }
          disabled={running || !state}
          onClick={() => launch(true)}
        >
          Avec détour A*
        </button>

        {submitting && (
          <span>Simulation en cours…</span>
        )}
      </div>

      <p className="muted">
        Simulation accélérée. La priorité aux feux
        est activée dans les deux essais.
      </p>

      {(actionError || pollError) && (
        <p role="alert">
          {actionError || pollError}
        </p>
      )}

      <div className="grid">
        <div className="mapbox">
          <MapContainer
            center={CASABLANCA}
            zoom={14}
            style={{
              height: '100%',
              width: '100%',
            }}
          >
            <TileLayer
              attribution="&copy; OpenStreetMap"
              url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
            />

            <FitRoute points={route} />

            {route.length > 1 && (
              <Polyline
                positions={route}
                pathOptions={{
                  color: '#1d63d6',
                  weight: 6,
                }}
              />
            )}

            {ambulance && (
              <CircleMarker
                center={ambulance}
                radius={9}
                pathOptions={{
                  color: '#fff',
                  fillColor: '#1d63d6',
                  fillOpacity: 1,
                  weight: 3,
                }}
              >
                <Tooltip>Ambulance</Tooltip>
              </CircleMarker>
            )}

            {destination && (
              <CircleMarker
                center={destination}
                radius={9}
                pathOptions={{
                  color: '#fff',
                  fillColor: '#10263b',
                  fillOpacity: 1,
                  weight: 3,
                }}
              >
                <Tooltip>
                  Fin du trajet du scénario
                </Tooltip>
              </CircleMarker>
            )}
          </MapContainer>
        </div>

        <aside className="card">
          <p className="muted">
            Durée simulée depuis le départ
          </p>

          <div className="big">
            {formatDuration(elapsed)}
          </div>

          <p className="muted">
            Longueur du trajet :{' '}
            {distance === null
              ? '—'
              : `${distance.toFixed(2)} km`}
          </p>

          <p className="muted">
            Vitesse :{' '}
            {speed === null ? '—' : `${speed} km/h`}
          </p>

          <hr />

          <b>État du trajet</b>
          <br />

          {state && (
            <span className={`pill ${badge}`}>
              {label}
            </span>
          )}

          <p className="muted">
            {statusMessage(state)}
          </p>
        </aside>
      </div>
    </>
  )
}