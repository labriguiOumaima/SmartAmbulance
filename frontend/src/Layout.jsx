import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from './auth.jsx'

export default function Layout() {
  const { user, signOut } = useAuth()
  const nav = useNavigate()
  const admin = user.role === 'ADMIN'
  const links = admin
    ? [['/admin/chauffeurs', 'Chauffeurs'], ['/admin/interventions', 'Interventions']]
    : [['/chauffeur/trajet', 'Trajet en cours'], ['/chauffeur/historique', 'Historique']]

  return (
    <div className="shell">
      <aside className="side">
        <div className="brand">Ambulance</div>
        <nav>{links.map(([to, label]) => <NavLink key={to} to={to}>{label}</NavLink>)}</nav>
        <div className="me"><b>{user.nom}</b><br />{admin ? 'Administrateur' : 'Chauffeur'}</div>
      </aside>
      <main className="main">
        <header className="top">
          <span>{admin ? 'Espace administrateur' : 'Espace chauffeur'}</span>
          <button className="logout" onClick={() => { signOut(); nav('/login') }}>
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
              <polyline points="16 17 21 12 16 7" />
              <line x1="21" y1="12" x2="9" y2="12" />
            </svg>
            Se déconnecter
          </button>
        </header>
        <section className="content"><Outlet /></section>
      </main>
    </div>
  )
}