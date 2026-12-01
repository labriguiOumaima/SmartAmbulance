import { useEffect, useState } from 'react'

import {
  getDrivers,
  saveDriver,
  deleteDriver,
} from '../adminApi.js'

const Icon = ({ children }) => (
  <svg viewBox="0 0 24 24" aria-hidden="true">
    {children}
  </svg>
)

export default function Chauffeurs() {
  const [rows, setRows] = useState([])
  const [form, setForm] = useState(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [msg, setMsg] = useState('')

  const load = async () => {
    setRows(await getDrivers())
  }

  useEffect(() => {
    let alive = true

    getDrivers()
      .then((data) => alive && setRows(data))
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
      await saveDriver(form)
      setForm(null)
    }, 'Compte enregistré.')
  }

  const toggle = (driver) => {
    perform(
      () => saveDriver({
        ...driver,
        actif: !driver.actif,
      }),
      driver.actif
        ? 'Compte désactivé.'
        : 'Compte activé.'
    )
  }

  const remove = (driver) => {
    if (!window.confirm(
      `Supprimer le compte de ${driver.nom} ?`
    )) return

    perform(async () => {
      await deleteDriver(driver.id)

      if (form?.id === driver.id) {
        setForm(null)
      }
    }, 'Compte supprimé.')
  }

  return (
    <>
      <div className="row">
        <h1>Comptes des chauffeurs</h1>

        <button
          className="btn small"
          disabled={busy}
          onClick={() => setForm({
            nom: '',
            email: '',
            password: '',
            actif: true,
          })}
        >
          Créer un compte
        </button>
      </div>

      {error && <p role="alert">{error}</p>}
      {msg && <p className="ok-text">{msg}</p>}

      {form && (
        <form className="card form" onSubmit={submit}>
          <label>Nom</label>
          <input
            required
            maxLength={100}
            value={form.nom}
            onChange={(event) => setForm({
              ...form,
              nom: event.target.value,
            })}
          />

          <label>E-mail</label>
          <input
            required
            type="email"
            maxLength={254}
            value={form.email}
            onChange={(event) => setForm({
              ...form,
              email: event.target.value,
            })}
          />

          {!form.id && (
            <>
              <label>Mot de passe</label>
              <input
                required
                type="password"
                minLength={8}
                maxLength={72}
                autoComplete="new-password"
                value={form.password}
                onChange={(event) => setForm({
                  ...form,
                  password: event.target.value,
                })}
              />
            </>
          )}

          <div className="row">
            <button
              className="btn small"
              type="submit"
              disabled={busy}
            >
              {busy ? 'Enregistrement…' : 'Enregistrer'}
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

      <table>
        <thead>
          <tr>
            <th>Chauffeur</th>
            <th>Adresse e-mail</th>
            <th>Statut</th>
            <th>Actions</th>
          </tr>
        </thead>

        <tbody>
          {loading && (
            <tr>
              <td colSpan={4}>Chargement…</td>
            </tr>
          )}

          {!loading && !error && rows.length === 0 && (
            <tr>
              <td colSpan={4}>Aucun chauffeur.</td>
            </tr>
          )}

          {rows.map((driver) => (
            <tr key={driver.id}>
              <td><b>{driver.nom}</b></td>
              <td>{driver.email}</td>

              <td>
                <span className={
                  'pill ' + (driver.actif ? 'ok' : 'off')
                }>
                  {driver.actif ? 'Actif' : 'Désactivé'}
                </span>
              </td>

              <td>
                <div className="actions">
                  <button
                    className="act edit"
                    disabled={busy}
                    onClick={() => setForm({ ...driver })}
                  >
                    <Icon>
                      <path d="M12 20h9" />
                      <path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" />
                    </Icon>
                    Modifier
                  </button>

                  <button
                    className={
                      'act ' +
                      (driver.actif
                        ? 'deactivate'
                        : 'activate')
                    }
                    disabled={busy}
                    onClick={() => toggle(driver)}
                  >
                    <Icon>
                      {driver.actif
                        ? <circle cx="12" cy="12" r="9" />
                        : <path d="M20 6 9 17l-5-5" />}
                    </Icon>
                    {driver.actif ? 'Désactiver' : 'Activer'}
                  </button>

                  <button
                    className="act deactivate"
                    disabled={busy}
                    onClick={() => remove(driver)}
                  >
                    <Icon>
                      <path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7M14 10v7" />
                    </Icon>
                    Supprimer
                  </button>
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}