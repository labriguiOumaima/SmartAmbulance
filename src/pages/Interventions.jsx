import { useEffect, useState } from 'react'
import { getAllInterventions, getDrivers, assignIntervention } from '../api.js'

export default function Interventions() {
  const [list, setList] = useState([])
  const [drivers, setDrivers] = useState([])
  const [choice, setChoice] = useState({})
  const [msg, setMsg] = useState('')

  const load = () => { getAllInterventions().then(setList); getDrivers().then(setDrivers) }
  useEffect(() => { load() }, [])

  const confirm = async (id) => {
    if (!choice[id]) return
    await assignIntervention(id, choice[id])
    setMsg(`${id} attribuée.`); load()
  }
  const nameOf = (id) => drivers.find((d) => d.id === id)?.nom

  return (
    <>
      <h1>Interventions</h1>
      {msg && <p className="ok-text">{msg}</p>}
      <div className="cards">
        {list.map((i) => (
          <div className="card" key={i.id}>
            <div className="row"><b>{i.id}</b>
              <span className={'pill ' + (i.chauffeurId ? 'ok' : 'warn')}>{i.chauffeurId ? `Attribuée à ${nameOf(i.chauffeurId) || '…'}` : 'Non attribuée'}</span></div>
            <hr />
            <p className="muted">Destination</p><b>{i.destination}</b>
            <p className="muted">Date</p><span>{i.date}</span>
            <hr />
            <select value={choice[i.id] || ''} onChange={(e) => setChoice({ ...choice, [i.id]: e.target.value })}>
              <option value="">Choisir un chauffeur…</option>
              {drivers.filter((d) => d.actif).map((d) => <option key={d.id} value={d.id}>{d.nom}</option>)}
            </select>
            <button className="btn" onClick={() => confirm(i.id)}>Confirmer l’attribution</button>
          </div>
        ))}
      </div>
    </>
  )
}
