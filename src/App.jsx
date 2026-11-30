import { Routes, Route, Navigate } from 'react-router-dom'
import { AuthProvider, Protected, useAuth } from './auth.jsx'
import Layout from './Layout.jsx'
import Login from './pages/Login.jsx'
import Trajet from './pages/Trajet.jsx'
import Historique from './pages/Historique.jsx'
import Chauffeurs from './pages/Chauffeurs.jsx'
import Interventions from './pages/Interventions.jsx'

function Home() {
  const { user } = useAuth()
  if (!user) return <Navigate to="/login" replace />
  return <Navigate to={user.role === 'ADMIN' ? '/admin/chauffeurs' : '/chauffeur/trajet'} replace />
}

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/" element={<Home />} />
        <Route path="/login" element={<Login />} />
        <Route element={<Protected role="CHAUFFEUR"><Layout /></Protected>}>
          <Route path="/chauffeur/trajet" element={<Trajet />} />
          <Route path="/chauffeur/historique" element={<Historique />} />
        </Route>
        <Route element={<Protected role="ADMIN"><Layout /></Protected>}>
          <Route path="/admin/chauffeurs" element={<Chauffeurs />} />
          <Route path="/admin/interventions" element={<Interventions />} />
        </Route>
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AuthProvider>
  )
}
