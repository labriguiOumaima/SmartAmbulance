import { useEffect, useState } from 'react'
import { MapContainer, TileLayer, Polyline, CircleMarker, Tooltip, useMap } from 'react-leaflet'
import { getActiveIntervention, setMockScenario } from '../api.js'

const CASABLANCA = [33.5731, -7.5898]

function FitRoute({ points, scenario }) {
  const map = useMap()
  useEffect(() => {
    if (points.length) map.fitBounds(points, { padding: [40, 40] })
  }, [scenario])
  return null
}

export default function Trajet() {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    let alive = true
    const load = () =>
      getActiveIntervention()
        .then((d) => alive && (setData(d), setError('')))
        .catch(() => alive && (setData(null), setError('Serveur indisponible : le trajet s’affichera dès que le backend répond.')))
    load()
    const t = setInterval(load, 2000)
    return () => { alive = false; clearInterval(t) }
  }, [])

  return (
    <>
      <div className="row">
        <div>
          <h1>Intervention {data ? data.id : ''}</h1>
          <p className="muted">
            {data ? 'Destination · Centre hospitalier Al Amal' : error || 'Chargement…'}
          </p>
        </div>
        {data && <span className="pill ok">En cours</span>}
      </div>

      <div className="demo">
        Scénario :
        {[['normal', 'Normal'], ['accident', 'Accident'], ['feu', 'Feu rouge']].map(([k, l]) => (
          <button key={k} className={'chip' + (data && data.scenario === k ? ' on' : '')} onClick={() => setMockScenario(k)}>{l}</button>
        ))}
      </div>

      <div className="grid">
        <div className="mapbox">
          <MapContainer center={data ? data.destination : CASABLANCA} zoom={14} style={{ height: '100%', width: '100%' }}>
            <TileLayer attribution="&copy; OpenStreetMap" url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
            {data && (
              <>
                <FitRoute points={[...(data.trajetInitial || []), ...data.trajet]} scenario={data.scenario} />
                {data.trajetInitial && <Polyline positions={data.trajetInitial} pathOptions={{ color: '#6b7280', dashArray: '8 8', weight: 4 }} />}
                <Polyline positions={data.trajet} pathOptions={{ color: '#1d63d6', weight: 6 }} />
                <CircleMarker center={data.ambulance} radius={9} pathOptions={{ color: '#fff', fillColor: '#1d63d6', fillOpacity: 1, weight: 3 }}><Tooltip>Ambulance</Tooltip></CircleMarker>
                <CircleMarker center={data.destination} radius={9} pathOptions={{ color: '#fff', fillColor: '#10263b', fillOpacity: 1, weight: 3 }}><Tooltip>Destination</Tooltip></CircleMarker>
                {data.accident && <CircleMarker center={data.accident} radius={10} pathOptions={{ color: '#fff', fillColor: '#b42323', fillOpacity: 1, weight: 3 }}><Tooltip>Accident</Tooltip></CircleMarker>}
                {data.feu && <CircleMarker center={data.feu} radius={10} pathOptions={{ color: '#fff', fillColor: '#e0a100', fillOpacity: 1, weight: 3 }}><Tooltip>Feu rouge</Tooltip></CircleMarker>}
              </>
            )}
          </MapContainer>
        </div>

        <aside className="card">
          <p className="muted">Temps restant estimé</p>
          <div className="big">{data ? `${data.tempsRestantMin} min` : '—'}</div>
          <p className="muted">{data ? `${data.distanceKm} km restants` : ''}</p>
          <hr />
          <b>État du trajet</b><br />
          {data && <span className={'pill ' + data.badge}>{data.etat}</span>}
          <p className="muted">{data ? data.message : 'En attente des données du backend.'}</p>
        </aside>
      </div>
    </>
  )
}