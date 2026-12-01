import { useEffect, useState } from 'react'

import {
  getAllInterventions,
  getDrivers,
  saveIntervention,
  deleteIntervention,
  assignIntervention,
} from '../adminApi.js'

export default function Interventions() {
  const [list, setList] = useState([])
  const [drivers, setDrivers] = useState([])
  const [choice, setChoice] = useState({})
  const [form, setForm] = useState(null)
  const [filter, setFilter] = useState('all')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const [error, setError] = useState('')

  const load = async () => {
    const [missions, chauffeurs] = await Promise.all([
      getAllInterventions(),
      getDrivers(),
    ])

    setList(missions)
    setDrivers(chauffeurs)
  }

  useEffect(() => {
    let alive = true

    Promise.all([
      getAllInterventions(),
      getDrivers(),
    ])
      .then(([missions, chauffeurs]) => {
        if (alive) {
          setList(missions)
          setDrivers(chauffeurs)
        }
      })
      .catch((err) => alive && setError(err.message))
      .finally(() => alive && setLoading(false))

    return () => {
      alive = false
    }
  }, [])

  const perform = async (action, message) => {
    if (busy) return

    setBusy(true)
    setError('')
    setMsg('')

    try {
      await action()
      await load()
      setMsg(message)
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  const submit = (event) => {
    event.preventDefault()

    perform(async () => {
      await saveIntervention(form)
      setForm(null)
    }, 'Intervention enregistrée.')
  }

  const confirm = (mission) => {
    if (!choice[mission.id]) return

    perform(async () => {
      await assignIntervention(
        mission.id,
        choice[mission.id]
      )

      setChoice((current) => ({
        ...current,
        [mission.id]: '',
      }))
    }, `${mission.reference} attribuée.`)
  }

  const unassign = (mission) => {
    perform(
      () => assignIntervention(mission.id, null),
      `${mission.reference} n’est plus attribuée.`
    )
  }

  const remove = (mission) => {
    if (!window.confirm(
      `Supprimer ${mission.reference} ?`
    )) return

    perform(async () => {
      await deleteIntervention(mission.id)

      if (form?.id === mission.id) {
        setForm(null)
      }
    }, 'Intervention supprimée.')
  }

  const visible = list.filter((mission) => {
    if (filter === 'pending') return mission.modifiable
    if (filter === 'history') return !mission.modifiable
    return true
  })

  return (
    <>
      <div className="row">
        <h1>Interventions et historique</h1>

        <button
          className="btn small"
          disabled={busy}
          onClick={() => setForm({
            destination: '',
            description: '',
          })}
        >
          Créer une intervention
        </button>
      </div>

      {msg && <p className="ok-text">{msg}</p>}
      {error && <p role="alert">{error}</p>}

      <div className="demo">
        {[
          ['all', 'Toutes'],
          ['pending', 'À préparer'],
          ['history', 'Historique'],
        ].map(([value, label]) => (
          <button
            key={value}
            className={
              'chip' + (filter === value ? ' on' : '')
            }
            onClick={() => setFilter(value)}
          >
            {label}
          </button>
        ))}
      </div>

      {form && (
        <form className="card form" onSubmit={submit}>
          <label>Destination</label>
          <input
            required
            maxLength={150}
            value={form.destination}
            onChange={(event) => setForm({
              ...form,
              destination: event.target.value,
            })}
          />

          <label>Description</label>
          <textarea
            rows={3}
            maxLength={1000}
            value={form.description || ''}
            onChange={(event) => setForm({
              ...form,
              description: event.target.value,
            })}
          />

          <div className="row">
            <button
              className="btn small"
              type="submit"
              disabled={busy}
            >
              Enregistrer
            </button>

            <button
              className="link"
              type="button"
              disabled={busy}
              onClick={() => setForm(null)}
            >
              Annuler
            </button>
          </div>
        </form>
      )}

      {loading && <p>Chargement…</p>}

      {!loading && !error && visible.length === 0 && (
        <p>Aucune intervention dans cette catégorie.</p>
      )}

      <div className="cards">
        {visible.map((mission) => (
          <div className="card" key={mission.id}>
            <div className="row">
              <b>{mission.reference}</b>

              <span className={
                'pill ' +
                (mission.modifiable
                  ? 'warn'
                  : mission.statut === 'ERREUR'
                    ? 'danger'
                    : 'ok')
              }>
                {mission.statutLabel}
              </span>
            </div>

            <hr />

            <p className="muted">Destination</p>
            <b>{mission.destination}</b>

            {mission.description && (
              <p>{mission.description}</p>
            )}

            <p className="muted">Enregistrée le</p>
            <span>{mission.dateLabel}</span>

            <p className="muted">Chauffeur</p>
            <b>
              {mission.chauffeurNom ||
                (mission.modifiable
                  ? 'Non attribuée'
                  : 'Non renseigné')}
            </b>

            <hr />

            {mission.modifiable ? (
              <>
                <select
                  disabled={busy}
                  value={choice[mission.id] || ''}
                  onChange={(event) => setChoice({
                    ...choice,
                    [mission.id]: event.target.value,
                  })}
                >
                  <option value="">
                    Choisir un chauffeur actif…
                  </option>

                  {drivers
                    .filter((driver) => driver.actif)
                    .map((driver) => (
                      <option
                        key={driver.id}
                        value={driver.id}
                      >
                        {driver.nom}
                      </option>
                    ))}
                </select>

                <button
                  className="btn"
                  disabled={
                    busy || !choice[mission.id]
                  }
                  onClick={() => confirm(mission)}
                >
                  Confirmer l’attribution
                </button>

                {mission.chauffeurId && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() => unassign(mission)}
                  >
                    Retirer l’attribution
                  </button>
                )}

                <div className="actions">
                  <button
                    className="act edit"
                    disabled={busy}
                    onClick={() => setForm({
                      id: mission.id,
                      destination: mission.destination,
                      description:
                        mission.description || '',
                    })}
                  >
                    Modifier
                  </button>

                  <button
                    className="act deactivate"
                    disabled={busy}
                    onClick={() => remove(mission)}
                  >
                    Supprimer
                  </button>
                </div>
              </>
            ) : (
              <p className="muted">
                Historique — lecture seule.
              </p>
            )}
          </div>
        ))}
      </div>
    </>
  )
}