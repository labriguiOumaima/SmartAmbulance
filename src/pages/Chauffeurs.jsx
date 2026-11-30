import { useEffect, useState } from 'react'
import { getDrivers, saveDriver } from '../api.js'

const Icon = ({ children }) => (
  <svg viewBox="0 0 24 24" aria-hidden="true">{children}</svg>
)

export default function Chauffeurs() {
  const [rows, setRows] = useState([])
  const [form, setForm] = useState(null) // null = fermé
  const load = () => getDrivers().then(setRows)
  useEffect(() => { load() }, [])

  const submit = async () => { await saveDriver(form); setForm(null); load() }
  const toggle = async (d) => { await saveDriver({ ...d, actif: !d.actif }); load() }

  return (
    <>
      <div className="row">
        <h1>Comptes des chauffeurs</h1>
        <button className="btn small" onClick={() => setForm({ nom: '', email: '', password: '' })}>Créer un compte</button>
      </div>

      {form && (
        <div className="card form">
          <label>Nom</label><input value={form.nom} onChange={(e) => setForm({ ...form, nom: e.target.value })} />
          <label>E-mail</label><input value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
          {!form.id && (<><label>Mot de passe</label><input type="password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} /></>)}
          <div className="row"><button className="btn small" onClick={submit}>Enregistrer</button>
            <button className="link" onClick={() => setForm(null)}>Annuler</button></div>
        </div>
      )}

      <table>
        <thead><tr><th>Chauffeur</th><th>Adresse e-mail</th><th>Statut</th><th>Actions</th></tr></thead>
        <tbody>
          {rows.map((d) => (
            <tr key={d.id}>
              <td><b>{d.nom}</b></td><td>{d.email}</td>
              <td><span className={'pill ' + (d.actif ? 'ok' : 'off')}>{d.actif ? 'Actif' : 'Désactivé'}</span></td>
              <td>
                <div className="actions">
                  <button className="act edit" onClick={() => setForm(d)}>
                    <Icon><path d="M12 20h9" /><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" /></Icon>
                    Modifier
                  </button>
                  {d.actif ? (
                    <button className="act deactivate" onClick={() => toggle(d)}>
                      <Icon><circle cx="12" cy="12" r="9" /><path d="M5.6 5.6l12.8 12.8" /></Icon>
                      Désactiver
                    </button>
                  ) : (
                    <button className="act activate" onClick={() => toggle(d)}>
                      <Icon><path d="M20 6 9 17l-5-5" /></Icon>
                      Activer
                    </button>
                  )}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}