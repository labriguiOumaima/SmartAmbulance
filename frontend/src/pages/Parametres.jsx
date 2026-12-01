import { useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../auth.jsx'
import { updateMyAccount } from '../api.js'
import { usePreferences } from '../preferences.jsx'
import { Alert, Avatar, Icon, PageHeader } from '../components/ui.jsx'

export default function Parametres() {
  const { user, signIn, clearAccount } = useAuth()
  const { preferences, update, reset, storageError } = usePreferences()
  const navigate = useNavigate()
  const [form, setForm] = useState({ nom: user.nom, email: user.email, currentPassword: '', newPassword: '', confirmPassword: '' })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const lock = useRef(false)
  const emailChanged = form.email.trim().toLowerCase() !== user.email.toLowerCase()
  const sensitive = emailChanged || !!form.newPassword
  const changed = form.nom.trim() !== user.nom || emailChanged || !!form.newPassword
  const field = (key) => (e) => setForm((previous) => ({ ...previous, [key]: e.target.value }))

  async function submit(e) {
    e.preventDefault()
    if (lock.current || !changed) return
    setError(''); setMessage('')
    if (form.newPassword !== form.confirmPassword) { setError('Les deux nouveaux mots de passe ne correspondent pas.'); return }
    if (form.newPassword && new TextEncoder().encode(form.newPassword).length > 72) { setError('Le nouveau mot de passe dépasse 72 octets. Choisissez un mot de passe plus court.'); return }
    lock.current = true; setBusy(true)
    try {
      const result = await updateMyAccount({ nom: form.nom.trim(), email: form.email.trim(), currentPassword: sensitive ? form.currentPassword : undefined, newPassword: form.newPassword || undefined })
      if (result.reconnexionRequise) {
        clearAccount()
        navigate('/login', { replace: true, state: { email: result.compte.email, message: 'Votre compte a été mis à jour. Reconnectez-vous avec vos nouveaux identifiants.' } })
      } else {
        signIn(result.compte)
        setForm({ nom: result.compte.nom, email: result.compte.email, currentPassword: '', newPassword: '', confirmPassword: '' })
        setMessage('Les informations de votre compte ont été enregistrées.')
      }
    } catch (e) { setError(e.message) }
    finally { lock.current = false; setBusy(false) }
  }

  return <>
    <PageHeader eyebrow="VOTRE ESPACE" title="Paramètres" description="Votre compte et vos préférences d’affichage." />
    <div className="settings-grid">
      <section className="panel">
        <div className="panel-heading"><h2>Mon compte</h2><span className="badge badge-blue">{user.role === 'ADMIN' ? 'Administrateur' : 'Chauffeur'}</span></div>
        <div className="account-summary"><Avatar name={user.nom} /><div><h3>{user.nom}</h3><p>{user.email}</p></div></div>
        <form onSubmit={submit} className="account-form">
          <Alert>{error}</Alert><Alert success>{message}</Alert>
          <fieldset disabled={busy}>
            <label className="field"><span>Nom complet</span><input required maxLength={100} autoComplete="name" value={form.nom} onChange={field('nom')} /></label>
            <label className="field"><span>Adresse e-mail</span><input required type="email" maxLength={254} autoComplete="username" value={form.email} onChange={field('email')} /></label>
            <h3 className="settings-subtitle">Mot de passe</h3>
            <p className="help-text">Laissez le nouveau mot de passe vide pour conserver l’actuel.</p>
            <label className="field"><span>Nouveau mot de passe</span><input type="password" minLength={8} maxLength={72} autoComplete="new-password" value={form.newPassword} onChange={field('newPassword')} /><small>Au moins 8 caractères, au maximum 72 octets.</small></label>
            {form.newPassword && <label className="field"><span>Confirmer le nouveau mot de passe</span><input required type="password" autoComplete="new-password" value={form.confirmPassword} onChange={field('confirmPassword')} /></label>}
            {sensitive && <><label className="field"><span>Mot de passe actuel</span><input required type="password" autoComplete="current-password" value={form.currentPassword} onChange={field('currentPassword')} /></label><p className="help-text">Une reconnexion sera demandée après la modification de l’e-mail ou du mot de passe.</p></>}
          </fieldset>
          <button className="button button-primary" type="submit" disabled={busy || !changed}>{busy ? 'Enregistrement…' : 'Enregistrer les modifications'}</button>
        </form>
      </section>
      <section className="panel">
        <div className="panel-heading"><h2>Affichage</h2><Icon name="settings" /></div>
        <p className="muted">Enregistrement automatique sur cet appareil.</p><Alert>{storageError}</Alert>
        <label className="field"><span>Résultats par page</span><select value={preferences.pageSize} onChange={e => update({ pageSize: Number(e.target.value) })}>{[10, 20, 50].map(n => <option key={n} value={n}>{n} résultats</option>)}</select></label>
        <label className="field"><span>Tri par défaut de l’historique</span><select value={preferences.sort} onChange={e => update({ sort: e.target.value })}><option value="desc">Les plus récentes d’abord</option><option value="asc">Les plus anciennes d’abord</option></select></label>
        <h3 className="settings-subtitle">Carte du chauffeur</h3>
        {[['vehicles', 'Afficher les autres véhicules'], ['lights', 'Afficher les feux'], ['originalRoute', 'Afficher le trajet initial après un détour']].map(([key, text]) => <label className="toggle-row" key={key}><span>{text}</span><input type="checkbox" role="switch" checked={preferences[key]} onChange={e => update({ [key]: e.target.checked })} /></label>)}
        <button className="button button-secondary reset-preferences" onClick={reset}>Rétablir les valeurs par défaut</button>
      </section>
    </div>
  </>
}
