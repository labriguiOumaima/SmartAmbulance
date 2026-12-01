import { useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { login } from '../api.js'
import { useAuth } from '../auth.jsx'

const ROUTE = 'M30,220 L130,220 L190,140 L290,140 L340,60 L430,60'

export default function Login() {
  const location = useLocation()
  const [email, setEmail] = useState(location.state?.email || '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const { signIn } = useAuth()
  const nav = useNavigate()
  const submitLock = useRef(false)

  const submit = async (e) => {
    e.preventDefault()
    if (submitLock.current) return
    submitLock.current = true
    setError(''); setLoading(true)
    try { signIn(await login(email.trim(), password)); nav('/') }
    catch (e) { setError(e.message || 'Identifiants invalides') }
    finally { submitLock.current = false; setLoading(false) }
  }

  return (
    <div className="login">
      <div className="login-left">
        <div className="brand-row">
          <span className="logo">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="#fff" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
              <polyline points="2 12 7 12 10 5 14 19 17 12 22 12" />
            </svg>
          </span>
          SmartAmbulance
        </div>

        <div className="hero">
          <h1>Guidage des ambulances</h1>
          <p>Plateforme des interventions à Casablanca</p>
        </div>

        {/* Scène animée */}
        <svg className="scene" viewBox="0 0 460 260" fill="none">
          <path className="road" d={ROUTE} />
          <path className="road" d="M240,140 L240,208" />
          <path className="road" d="M60,60 L150,60 L190,100" />

          <path className="route" d={ROUTE} pathLength="100" />

          <circle cx="30" cy="220" r="6" fill="#0a1824" stroke="#3ec9b0" strokeWidth="3" />

          {/* feu tricolore */}
          <rect x="198" y="92" width="14" height="38" rx="4" fill="#0a1824" stroke="#ffffff" strokeOpacity="0.25" />
          <circle className="tl-r" cx="205" cy="101" r="4" fill="#ff5a5a" />
          <circle cx="205" cy="111" r="4" fill="#ffc94d" opacity="0.25" />
          <circle className="tl-g" cx="205" cy="121" r="4" fill="#3ec9b0" />

          {/* accident */}
          <circle className="ring" cx="240" cy="208" r="8" fill="#ff5a5a" />
          <circle cx="240" cy="208" r="8" fill="#ff5a5a" />
          <text x="240" y="212" textAnchor="middle" fontSize="11" fontWeight="800" fill="#fff">!</text>

          {/* hôpital */}
          <circle className="ring" cx="430" cy="60" r="10" fill="#3ec9b0" />
          <circle className="ring r2" cx="430" cy="60" r="10" fill="#3ec9b0" />
          <circle cx="430" cy="60" r="11" fill="#ffffff" />
          <text x="430" y="65" textAnchor="middle" fontSize="13" fontWeight="800" fill="#12293d">H</text>

          {/* ambulance qui roule */}
          <g>
            <circle r="16" fill="#3ec9b0" opacity="0.25" />
            <circle r="8" fill="#ffffff" />
            <circle className="siren" r="4" />
            <animateMotion dur="6s" repeatCount="indefinite" path={ROUTE} />
          </g>
        </svg>
      </div>

      <div className="login-right">
        <form className="login-box" onSubmit={submit}>
          <h2>Se connecter</h2>
          {location.state?.message && <p className="notice notice-success" role="status">{location.state.message}</p>}
          <p className="muted">Accédez à votre espace de travail.</p>
          <label htmlFor="login-email">Adresse e-mail</label>
          <input id="login-email" type="email" required autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="amine@exemple.ma" />
          <label htmlFor="login-password">Mot de passe</label>
          <input id="login-password" required autoComplete="current-password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} />
          {error && <p className="error">{error}</p>}
          <button className="btn" type="submit" disabled={loading}>{loading ? 'Connexion…' : 'Se connecter'}</button>
        </form>
      </div>
    </div>
  )
}