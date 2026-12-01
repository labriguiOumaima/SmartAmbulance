import { useEffect, useState } from 'react'
import { getHistory } from '../historiqueApi.js'

export default function Historique() {
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let alive = true

    getHistory()
      .then((data) => {
        if (alive) {
          setRows(data)
          setError('')
        }
      })
      .catch((err) => {
        if (alive) {
          setError(err.message)
        }
      })
      .finally(() => {
        if (alive) {
          setLoading(false)
        }
      })

    return () => {
      alive = false
    }
  }, [])

  return (
    <>
      <h1>Mes interventions</h1>

      <p className="muted">
        Consultez vos interventions enregistrées.
      </p>

      {error && (
        <p role="alert">{error}</p>
      )}

      <table>
        <thead>
          <tr>
            <th>Référence</th>
            <th>Date</th>
            <th>Destination</th>
            <th>Statut</th>
          </tr>
        </thead>

        <tbody>
          {loading && (
            <tr>
              <td colSpan={4}>
                Chargement de l’historique…
              </td>
            </tr>
          )}

          {!loading && !error && rows.length === 0 && (
            <tr>
              <td colSpan={4}>
                Aucune intervention enregistrée
                pour votre compte.
              </td>
            </tr>
          )}

          {!loading &&
            !error &&
            rows.map((row) => (
              <tr key={row.id}>
                <td>
                  <b>{row.reference}</b>
                </td>

                <td>{row.date}</td>

                <td>{row.destination}</td>

                <td>
                  <span
                    className={`pill ${row.badge}`}
                  >
                    {row.statut}
                  </span>
                </td>
              </tr>
            ))}
        </tbody>
      </table>
    </>
  )
}