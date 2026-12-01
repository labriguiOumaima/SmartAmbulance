import{Routes,Route,Navigate}from'react-router-dom'
import{AuthProvider,Protected,useAuth}from'./auth.jsx'
import{PreferencesProvider}from'./preferences.jsx'
import Layout from'./Layout.jsx'
import Login from'./pages/Login.jsx'
import Trajet from'./pages/Trajet.jsx'
import Historique from'./pages/Historique.jsx'
import Chauffeurs from'./pages/Chauffeurs.jsx'
import Interventions from'./pages/Interventions.jsx'
import Dashboard from'./pages/Dashboard.jsx'
import Parametres from'./pages/Parametres.jsx'
function Home(){const{user,loading}=useAuth();if(loading)return <div className="page-loading">Vérification de la connexion…</div>;return <Navigate to={!user?'/login':user.role==='ADMIN'?'/admin/dashboard':'/chauffeur/trajet'} replace/>}
export default function App(){return <AuthProvider><PreferencesProvider><Routes><Route path="/" element={<Home/>}/><Route path="/login" element={<Login/>}/><Route element={<Protected><Layout/></Protected>}><Route path="/parametres" element={<Parametres/>}/></Route><Route element={<Protected role="ADMIN"><Layout/></Protected>}><Route path="/admin" element={<Navigate to="/admin/dashboard" replace/>}/><Route path="/admin/dashboard" element={<Dashboard/>}/><Route path="/admin/chauffeurs" element={<Chauffeurs/>}/><Route path="/admin/interventions" element={<Interventions/>}/><Route path="/admin/historique" element={<Historique admin/>}/></Route><Route element={<Protected role="CHAUFFEUR"><Layout/></Protected>}><Route path="/chauffeur/trajet" element={<Trajet/>}/><Route path="/chauffeur/historique" element={<Historique/>}/></Route><Route path="*" element={<Navigate to="/" replace/>}/></Routes></PreferencesProvider></AuthProvider>}
