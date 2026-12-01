# SmartAmbulance

Application web de gestion des interventions d’ambulance et de simulation du trafic à Casablanca. Le projet associe une interface React, une API Spring Boot, une base PostgreSQL et le simulateur SUMO. Le suivi cartographique permet de visualiser les véhicules, les feux et le trajet de l’ambulance, avec détection des blocages simulés et recalcul d’itinéraire par A*.

## Fonctionnalités réalisées

### Espace administrateur

- Tableau de bord alimenté par les données du backend : interventions, répartition par statut et chauffeurs actifs.
- Gestion des comptes chauffeurs : création, consultation, modification, activation/désactivation et suppression lorsque les liens avec l’historique le permettent.
- Recherche, filtres et pagination de la liste des chauffeurs.
- Création et modification des interventions avant leur démarrage.
- Attribution, réattribution et retrait de l’attribution d’une mission.
- Consultation des interventions en cours, terminées ou en erreur et de leur détail.

### Espace chauffeur

- Consultation des missions attribuées au compte connecté.
- Démarrage d’une mission et suivi de la simulation sur une carte Leaflet.
- Affichage de l’ambulance, des autres véhicules et des feux issus de SUMO.
- Visualisation du trajet initial et du détour lorsqu’un blocage est détecté.
- Historique personnel avec recherche, filtres par statut et dates, tri chronologique et pagination.

### Compte et simulation

- Connexion par session, contrôle des rôles administrateur/chauffeur et protection CSRF.
- Modification du nom, de l’e-mail et du mot de passe depuis les paramètres.
- Vérification du mot de passe actuel pour modifier les identifiants, puis reconnexion.
- Préférences locales d’affichage, notamment les véhicules, les feux et le trajet initial sur la carte.
- Persistance des utilisateurs et des interventions dans PostgreSQL.
- Simulation du trafic et d’incidents, détection des blocages et réaction par recalcul A*.
- Pilotage des feux via TraCI pour la priorité de passage, puis retour au cycle normal.

## Technologies et structure

| Dossier | Contenu |
| --- | --- |
| `frontend/` | React, Vite, React Router et Leaflet |
| `backend/` | Java, Spring Boot, Spring Security, JPA et client TraCI |
| `simulation/` | Réseau SUMO de Casablanca, véhicules et scénarios |

PostgreSQL s’exécute dans Docker. Le backend et le frontend sont démarrés séparément.

## Prérequis

Les commandes ci-dessous sont prévues pour Windows PowerShell.

- Git.
- JDK complet 17 ou supérieur.
- Node.js 20 ou supérieur et npm.
- Docker Desktop avec Docker Compose.
- SUMO installé et accessible par la commande `sumo`, ou via `SUMO_BINARY`.

Le wrapper Maven est inclus dans `backend`.

## Installation et démarrage

### 1. Récupérer les sources

```powershell
git clone https://github.com/labriguiOumaima/SmartAmbulance.git
cd SmartAmbulance
```

Sélectionner la branche contenant la version à tester. Pour les corrections d’intégration présentes sur `oumaima-integration` :

```powershell
git switch oumaima-integration
```

Conserver `backend`, `frontend` et `simulation` au même niveau.

### 2. Démarrer la base de données

Démarrer Docker Desktop, puis ouvrir un terminal dans `backend` :

```powershell
cd backend
docker compose up -d postgres
docker compose ps
```

Attendre l’état `healthy`. PostgreSQL utilise le port local **5432**. Sa configuration de développement est définie dans `compose.yaml` et correspond aux valeurs par défaut de `application.properties`.

Les données sont conservées dans un volume Docker. Chaque installation possède sa propre base : GitHub ne transfère ni les comptes ni les interventions enregistrées.

### 3. Configurer SUMO et lancer le backend

Dans le terminal `backend` :

```powershell
sumo --version
```

Si SUMO n’est pas dans le PATH, renseigner le chemin réel de son exécutable :

```powershell
$env:SUMO_BINARY = 'C:\Program Files (x86)\Eclipse\Sumo\bin\sumo.exe'
& $env:SUMO_BINARY --version
```

Adapter ce chemin à l’installation locale. Le dossier `simulation`, placé à côté de `backend`, est détecté automatiquement. Pour un autre emplacement, définir `SUMO_DIRECTORY` avec son chemin absolu.

Sur une base neuve, initialiser le premier administrateur dans ce même terminal. L’e-mail et le mot de passe sont saisis localement :

```powershell
$env:BOOTSTRAP_ADMIN_EMAIL = Read-Host 'Adresse e-mail du premier administrateur'
$secretAdmin = Read-Host 'Mot de passe initial (minimum 8 caractères)' -AsSecureString
$env:BOOTSTRAP_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secretAdmin).Password
.\mvnw.cmd spring-boot:run
```

Le mot de passe est limité à 72 octets UTF-8. L’initialisation crée un administrateur absent ; elle ne réinitialise pas le mot de passe d’un compte existant.

Après la création initiale, arrêter une fois le backend avec `Ctrl+C`, retirer les variables d’initialisation, puis relancer :

```powershell
Remove-Item Env:BOOTSTRAP_ADMIN_EMAIL -ErrorAction SilentlyContinue
Remove-Item Env:BOOTSTRAP_ADMIN_PASSWORD -ErrorAction SilentlyContinue
Remove-Variable secretAdmin -ErrorAction SilentlyContinue
.\mvnw.cmd spring-boot:run
```

Pour les démarrages suivants, seule la dernière commande est nécessaire. Le backend écoute sur **http://localhost:8090**. Laisser son terminal ouvert.

### 4. Lancer le frontend

Dans un deuxième terminal, depuis la racine du projet :

```powershell
cd frontend
npm ci
npm run dev
```

Ouvrir **http://localhost:5173**. Le proxy Vite transmet les requêtes `/api` au backend sur le port **8090**.

## Parcours de test manuel

### Administration

1. Se connecter avec le compte administrateur initialisé localement.
2. Vérifier les compteurs et la répartition des statuts sur le tableau de bord.
3. Créer un chauffeur, puis vérifier la recherche, les filtres et la modification de son compte.
4. Désactiver puis réactiver le compte pour vérifier le contrôle de son accès.
5. Créer une intervention avec la destination disponible dans le scénario.
6. Attribuer la mission à ce chauffeur, puis vérifier la réattribution ou le retrait avant démarrage.

### Mission et historique

1. Se déconnecter, puis se connecter avec le compte chauffeur créé.
2. Vérifier que les missions proposées correspondent à ce compte.
3. Sélectionner une mission et démarrer la simulation.
4. Observer les déplacements et les états des feux. Lorsqu’un blocage pertinent apparaît, vérifier sa détection et le recalcul du trajet.
5. Vérifier l’arrivée, puis retrouver l’intervention dans l’historique.
6. Tester la recherche par référence/destination, les filtres de statut et de dates, le tri et la consultation du détail.
7. Avec l’administrateur, vérifier également la présence du résultat dans l’historique global.

### Paramètres

1. Modifier le nom et vérifier sa mise à jour dans l’interface.
2. Modifier l’e-mail ou le mot de passe en saisissant le mot de passe actuel.
3. Vérifier la déconnexion de la session courante et la connexion avec les nouveaux identifiants.
4. Vérifier les messages d’erreur pour un e-mail déjà utilisé ou une confirmation de mot de passe différente.
5. Modifier les préférences d’affichage et vérifier leur conservation dans le navigateur.

## Tests automatisés et compilation

Depuis `backend`, exécuter les tests du compte :

```powershell
.\mvnw.cmd '-Dtest=MonCompteApiTest' test
```

Pour la suite de tests :

```powershell
.\mvnw.cmd test
```

Les tests applicatifs utilisent H2 en mémoire. Les tests d’intégration SUMO sont activés lorsque `SUMO_BINARY` est défini et nécessitent le simulateur et ses fichiers.

Depuis `frontend`, vérifier la compilation :

```powershell
npm run build
```

## Périmètre de la démonstration

- Le trafic, les véhicules et les incidents sont simulés dans SUMO ; il ne s’agit pas de données routières en direct.
- Le recalcul réagit à un blocage détecté. Il ne constitue pas une prédiction d’accident.
- Les destinations et le réseau utilisables restent ceux pris en charge par le scénario fourni.
- Une seule simulation s’exécute à la fois. Créer une nouvelle intervention pour un nouvel essai.
- Les missions commencées ou terminées ne sont plus modifiables comme des missions en attente.
- Les préférences d’affichage sont propres au navigateur courant.

## Arrêt et dépannage

Arrêter frontend et backend avec `Ctrl+C`. Pour arrêter PostgreSQL sans effacer les données, exécuter depuis `backend` :

```powershell
docker compose stop postgres
```

| Problème | Vérification |
| --- | --- |
| Port 8090 occupé | Arrêter l’ancienne instance du backend. |
| PostgreSQL inaccessible | Vérifier Docker Desktop, l’état healthy et le port 5432. |
| SUMO introuvable | Vérifier le PATH ou `SUMO_BINARY` dans le terminal backend. |
| Erreur de simulation | Consulter le message affiché et `simulation/resultats_backend/.../sumo.log`. |
| Session expirée | Se reconnecter avec les identifiants locaux du compte. |
| Affichage ancien | Redémarrer Vite et actualiser avec `Ctrl+F5`. |

Ne pas utiliser `docker compose down -v` pour un arrêt ordinaire : cette commande supprime le volume de données.

## Configuration et publication

Les chemins, accès à la base et informations d’initialisation peuvent être définis par les variables `SUMO_BINARY`, `SUMO_DIRECTORY`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `BOOTSTRAP_ADMIN_EMAIL` et `BOOTSTRAP_ADMIN_PASSWORD`.

Ne pas publier les identifiants personnels ni les fichiers `.env` privés. Le `.gitignore` exclut les dépendances, les fichiers compilés et les résultats de simulation. Les sources, le fichier de verrouillage npm et le wrapper Maven doivent rester versionnés.
