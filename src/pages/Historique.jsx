import { useEffect, useState } from 'react'
import { getHistory } from '../api.js'

export default function Historique() {
  const [rows, setRows] = useState([])
  useEffect(() => { getHistory().then(setRows).catch(() => setRows([])) }, [])
  return (
    <>
      <h1>Mes interventions</h1>
      <p className="muted">Consultez les interventions qui vous ont été attribuées.</p>
      <table>
        <thead><tr><th>Référence</th><th>Date</th><th>Destination</th><th>Statut</th></tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id}><td><b>{r.id}</b></td><td>{r.date}</td><td>{r.destination}</td>
              <td><span className="pill ok">{r.statut}</span></td></tr>
          ))}
        </tbody>
      </table>
    </>
  )
}
