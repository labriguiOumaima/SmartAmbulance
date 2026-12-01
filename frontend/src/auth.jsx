import {
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
} from 'react'

import { Navigate } from 'react-router-dom'
import { getCurrentUser, logout } from './api.js'

const AuthCtx = createContext(null)

export const useAuth = () => useContext(AuthCtx)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)
  const [authError, setAuthError] = useState(null)

  const revision = useRef(0)

  useEffect(() => {
    let active = true
    const initialRevision = revision.current

    // Supprime les anciennes informations de connexion fictives.
    sessionStorage.removeItem('token')
    sessionStorage.removeItem('user')

    const canUpdate = () =>
      active && revision.current === initialRevision

    getCurrentUser()
      .then((account) => {
        if (canUpdate()) {
          setUser(account)
        }
      })
      .catch((error) => {
        if (canUpdate()) {
          setAuthError(error.message)
        }
      })
      .finally(() => {
        if (canUpdate()) {
          setLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [])

  const signIn = (account) => {
    if (
      !account ||
      !['ADMIN', 'CHAUFFEUR'].includes(account.role)
    ) {
      throw new Error('Réponse de connexion invalide.')
    }

    revision.current += 1

    sessionStorage.removeItem('token')
    sessionStorage.removeItem('user')

    setAuthError(null)
    setUser(account)
    setLoading(false)
  }

  const signOut = async () => {
    revision.current += 1
    setAuthError(null)

    try {
      await logout()

      sessionStorage.removeItem('token')
      sessionStorage.removeItem('user')

      setUser(null)
      setLoading(false)

      return true
    } catch (error) {
      setAuthError(
        `La déconnexion n’a pas été confirmée : ${error.message}`
      )

      return false
    }
  }

  return (
    <AuthCtx.Provider
      value={{
        user,
        loading,
        authError,
        signIn,
        signOut,
        clearAccount: () => { revision.current += 1; setUser(null); setAuthError(null) },
      }}
    >
      {authError && <p role="alert">{authError}</p>}
      {children}
    </AuthCtx.Provider>
  )
}

export function Protected({ role, children }) {
  const { user, loading } = useAuth()

  if (loading) {
    return <p>Vérification de la connexion…</p>
  }

  if (!user) {
    return <Navigate to="/login" replace />
  }

  if (role && user.role !== role) {
    return <Navigate to="/" replace />
  }

  return children
}