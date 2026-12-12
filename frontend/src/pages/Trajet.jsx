import { usePreferences } from '../preferences.jsx'
import { useEffect, useRef, useState } from 'react'
import { divIcon } from 'leaflet'
import { MapContainer, TileLayer, Polyline, Marker, CircleMarker, Tooltip, useMap } from 'react-leaflet'
import { getAssignedMissions } from '../missionApi.js'
import { getFeuScene, startFeuSimulation } from '../feuSimulationApi.js'

const CASABLANCA = [33.588, -7.625]
const RUNNING = new Set(['DEMARRAGE', 'ATTENTE_DEPART', 'EN_ROUTE', 'AU_POINT_DE_SOINS'])
const LABELS = { INACTIVE: 'En attente', DEMARRAGE: 'Démarrage', ATTENTE_DEPART: 'Préparation du départ',
  EN_ROUTE: 'En route', AU_POINT_DE_SOINS: 'Au point de soins', ARRIVEE: 'Terminée', ERREUR: 'Erreur' }
const EMPTY = { statut: 'INACTIVE', route: [], vehicules: [], feux: [], blocages: [] }
function emojiIcon(emoji, size) {
  return divIcon({ className: '', html: `<div style="font-size:${size}px;line-height:1;filter:drop-shadow(0 2px 2px #0005)">${emoji}</div>`,
    iconSize: [size, size], iconAnchor: [size / 2, size / 2] })
}
const ambulanceIcon = emojiIcon('🚑', 34), carIcon = emojiIcon('🚗', 22)
const hospitalIcon = emojiIcon('🏥', 30), blockageIcon = emojiIcon('⛔', 30)
function coordinates(p) { return Number.isFinite(p?.lat) && Number.isFinite(p?.lng) ? [p.lat, p.lng] : null }
function lightColor(s) { return ({ r: '#ef4444', y: '#f59e0b', g: '#22c55e' })[String(s || '').toLowerCase()] || '#64748b' }
function lightLabel(s) { return ({ r: 'Rouge', y: 'Jaune', g: 'Vert' })[String(s || '').toLowerCase()] || 'Inactif' }
function FitRoute({ points }) {
  const map = useMap(), signature = points.map(([lat, lng]) => `${lat},${lng}`).join('|')
  useEffect(() => {
    if (signature) map.fitBounds(signature.split('|').map(p => p.split(',').map(Number)), { padding: [55, 55], maxZoom: 16 })
  }, [map, signature])
  return null
}
function formatSeconds(n) {
  return `${Math.floor(n / 60)} min ${String(n % 60).padStart(2, '0')} s`
}
export default function Trajet() {
  const { preferences } = usePreferences()
  const [snapshot, setSnapshot] = useState(EMPTY), [missions, setMissions] = useState([])
  const [selectedId, setSelectedId] = useState(''), [ready, setReady] = useState(false)
  const [busy, setBusy] = useState(false), [pollError, setPollError] = useState(''), [actionError, setActionError] = useState('')
  const mounted = useRef(false), actionLock = useRef(false), revision = useRef(0)
  useEffect(() => {
    mounted.current = true
    let cancelled = false, timer, expired = false
    async function load() {
      const currentRevision = revision.current
      try {
        const [s, assigned] = await Promise.all([getFeuScene(), getAssignedMissions()])
        if (cancelled || currentRevision !== revision.current) return
        setSnapshot(s); setMissions(assigned); setReady(true); setPollError('')
        setSelectedId(current => {
          if (assigned.some(m => String(m.id) === current)) return current
          const next = assigned.find(m => m.statut === 'EN_COURS') || assigned[0]
          return next ? String(next.id) : ''
        })
      } catch (e) {
        if (!cancelled && currentRevision === revision.current) {
          setReady(false); setPollError(e.message)
          if (e.status === 401) expired = true
        }
      } finally { if (!cancelled && !expired) timer = setTimeout(load, 1000) }
    }
    load()
    return () => { cancelled = true; mounted.current = false; clearTimeout(timer) }
  }, [])
  const mission = missions.find(m => String(m.id) === selectedId)
  const scene = selectedId && snapshot.interventionId !== Number(selectedId) ? EMPTY : snapshot
  const running = busy || RUNNING.has(snapshot.statut) || missions.some(m => m.statut === 'EN_COURS')
  const canStart = ready && mission?.executable && !running && !pollError
  async function start() {
    if (!canStart || actionLock.current) return
    actionLock.current = true; revision.current += 1; setBusy(true); setActionError('')
    try {
      const result = await startFeuSimulation(mission.id)
      if (!mounted.current) return
      revision.current += 1; setSnapshot(result)
      setMissions(current => current.filter(m => m.id !== result.interventionId))
      setSelectedId(''); setPollError('')
    } catch (e) { if (mounted.current) setActionError(e.message) }
    finally { actionLock.current = false; if (mounted.current) setBusy(false) }
  }
  const route = (scene.route || []).map(coordinates).filter(Boolean)
  const initial = preferences.originalRoute && scene.detourApplique ? (scene.routeInitiale || []).map(coordinates).filter(Boolean) : []
  const ambulance = coordinates(scene.ambulance?.position), destination = route.length ? route[route.length - 1] : null
  const [prediction, setPrediction] = useState(null), [predictionError, setPredictionError] = useState('')
  const predictionMission = scene.statut === 'EN_ROUTE' && ambulance && destination ? scene.interventionId : null
  useEffect(() => {
    setPrediction(null); setPredictionError('')
    if (predictionMission == null) return
    let cancelled = false, timer
    const controller = new AbortController()
    async function refresh() {
      try {
        const res = await fetch('/api/chauffeur/travel-time', { credentials: 'include', cache: 'no-store', signal: controller.signal })
        const data = await res.json().catch(() => null)
        if (!res.ok || !Number.isFinite(data?.travelTimeInSeconds)) throw new Error(data?.message || 'Estimation TomTom indisponible.')
        if (!cancelled) { setPrediction(data); setPredictionError('') }
      } catch (e) {
        if (!cancelled) { setPrediction(null); setPredictionError(e.message) }
      } finally { if (!cancelled) timer = setTimeout(refresh, 30000) }
    }
    refresh()
    return () => { cancelled = true; clearTimeout(timer); controller.abort() }
  }, [predictionMission])
  const speed = Number.isFinite(scene.ambulance?.vitesse) ? Math.round(scene.ambulance.vitesse * 3.6) : null
  const badge = scene.statut === 'ERREUR' ? 'danger' : scene.statut === 'ARRIVEE' ? 'ok' : 'warn'
  const incident = Boolean(scene.blocages?.length)
  return <>
    <div className="row"><div><h1>Ma mission</h1><p className="muted">{mission?.destination || 'Point de soins du scénario SUMO'}</p></div>
      <span className={`pill ${badge}`}>{LABELS[scene.statut] || scene.statut}</span></div>
    <div className="card" style={{ display: 'flex', alignItems: 'center', gap: 16, flexWrap: 'wrap', marginBottom: 20, padding: 18 }}>
      <div style={{ flex: '1 1 280px' }}><label htmlFor="mission">Mission attribuée</label>
        <select id="mission" value={selectedId} disabled={!ready || running} onChange={e => setSelectedId(e.target.value)} style={{ width: '100%', marginTop: 8 }}>
          <option value="">Choisir une mission…</option>
          {missions.map(m => <option key={m.id} value={m.id}>INT-{String(m.id).padStart(3, '0')} · {m.destination || 'Destination à préciser'}</option>)}
        </select></div>
      <button type="button" className="btn" disabled={!canStart} onClick={start}>{running ? 'Mission en cours…' : 'Démarrer la mission'}</button>
    </div>
    {ready && !missions.length && !running && <p className="muted">Aucune mission à démarrer. L’administrateur doit t’attribuer une nouvelle intervention.</p>}
    {mission && !mission.executable && mission.statut === 'AFFECTEE' && <p role="alert">L’administrateur doit sélectionner une destination du scénario dans cette mission.</p>}
    {(actionError || pollError || scene.erreur) && <p role="alert">{actionError || pollError || scene.erreur}</p>}
    <div role="status" aria-live="polite" style={{ marginBottom: 16, padding: '14px 18px', borderRadius: 12,
      background: incident ? '#fff1e6' : '#e8f5f3', color: incident ? '#9a3412' : '#115e59' }}>
      <b>{incident ? (scene.detourApplique ? 'Blocage détecté · Itinéraire recalculé' : 'Blocage détecté') : 'Suivi du trafic'}</b>
      <div style={{ marginTop: 5 }}>{scene.message || 'Sélectionne une mission attribuée pour commencer.'}</div></div>
    <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
      <div style={{ padding: '16px 20px', borderBottom: '1px solid #e2e8f0' }}>
        <div style={{ display: 'flex', gap: 24, flexWrap: 'wrap' }}>
          <div style={{ flex: '1 1 150px' }}><small className="muted">Temps restant estimé</small>
            <div style={{ fontSize: 24, fontWeight: 700, color: '#15803d' }}>{predictionMission != null && prediction ? formatSeconds(prediction.travelTimeInSeconds) : '—'}</div></div>
          <div style={{ flex: '1 1 150px' }}><small className="muted">Distance estimée</small>
            <div style={{ fontSize: 24, fontWeight: 700 }}>{predictionMission != null && prediction ? `${(prediction.lengthInMeters / 1000).toFixed(2)} km` : '—'}</div></div>
          <div style={{ flex: '1 1 150px' }}><small className="muted">Vitesse simulée</small>
            <div style={{ fontSize: 24, fontWeight: 700 }}>{speed === null ? '—' : `${speed} km/h`}</div></div>
        </div>
        {predictionMission != null && !prediction && <p className="muted">{predictionError || 'Calcul de la prédiction…'}</p>}
        <small className="muted">Estimation TomTom · Actualisation toutes les 30 s · Itinéraire potentiellement différent de SUMO.</small>
      </div>
      <MapContainer center={CASABLANCA} zoom={15} style={{ height: '65vh', minHeight: 420, width: '100%' }}>
        <TileLayer attribution="&copy; OpenStreetMap" url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
        <FitRoute points={[...initial, ...route]} />
        {initial.length > 1 && <Polyline positions={initial} pathOptions={{ color: '#64748b', weight: 4, dashArray: '8 8', opacity: 0.6 }}><Tooltip>Trajet initial</Tooltip></Polyline>}
        {route.length > 1 && <Polyline positions={route} pathOptions={{ color: '#2563eb', weight: 6, opacity: 0.85 }} />}
        {preferences.vehicles && (scene.vehicules || []).map(v => { const pos = coordinates(v.position)
          return pos && <Marker key={v.id} position={pos} icon={carIcon} zIndexOffset={100}><Tooltip>Véhicule · {Math.round(v.vitesse * 3.6)} km/h</Tooltip></Marker> })}
        {preferences.lights && (scene.feux || []).map(f => { const pos = coordinates(f.position)
          return pos && <CircleMarker key={`${f.id}-${f.index}`} center={pos} radius={9} pathOptions={{ color: '#fff', weight: 3, fillColor: lightColor(f.etat), fillOpacity: 1 }}>
            <Tooltip>Feu : {lightLabel(f.etat)}{f.prioritaire ? ' · Passage prioritaire' : ''}</Tooltip></CircleMarker> })}
        {(scene.blocages || []).map(b => { const pos = coordinates(b.position)
          return pos && <Marker key={b.troncon} position={pos} icon={blockageIcon} zIndexOffset={700}><Tooltip>Blocage détecté · tronçon {b.troncon}</Tooltip></Marker> })}
        {destination && <Marker position={destination} icon={hospitalIcon}><Tooltip>Point de soins</Tooltip></Marker>}
        {ambulance && <Marker position={ambulance} icon={ambulanceIcon} zIndexOffset={1000}><Tooltip>Ambulance</Tooltip></Marker>}
      </MapContainer>
      <div style={{ padding: '14px 20px' }}><b>Simulation du trafic et des incidents</b>
        <p className="muted" style={{ marginBottom: 0 }}>Voitures et feux simulés dans SUMO. Un blocage peut être généré pendant la mission ; le système le détecte avant de recalculer le trajet.</p>
        {scene.detourApplique && <p className="muted">Gris pointillé : trajet initial · Bleu : trajet recalculé · ⛔ : blocage détecté.</p>}
      </div>
    </div>
  </>
}
