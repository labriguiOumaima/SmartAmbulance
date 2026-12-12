# Travel Time Prediction — TomTom Orbis v2

## Installation Windows
Conserver une copie du projet original. Copier les fichiers du ZIP correctif dans la racine du projet existant (ou utiliser le ZIP complet). Aucun changement de schéma PostgreSQL.

Dans PowerShell, depuis le dossier backend :

```powershell
$env:TOMTOM_API_KEY = "VOTRE_CLE"
docker compose up -d postgres
.\mvnw.cmd spring-boot:run
```

Conserver les variables SUMO et les paramètres de connexion habituels. La clé doit être définie dans le même terminal que le backend. Ne pas la committer. Dans un deuxième terminal, depuis frontend :

```powershell
npm ci
npm run dev
```

Se connecter en chauffeur, sélectionner une mission attribuée et la démarrer. Le bandeau TomTom apparaît au-dessus de la carte dès que l'ambulance roule. Il disparaît à l'arrivée au point de soins. Les erreurs TomTom n'interrompent pas la simulation.

## Validation
- GET `/api/chauffeur/travel-time` : session chauffeur authentifiée, mission en route. 200 : travelTimeInSeconds, trafficDelayInSeconds, lengthInMeters, estimatedAt. 409 hors trajet, 503 si clé absente ou échec récent, 502 si fournisseur indisponible. Le résultat est mis en cache pendant 30 secondes par mission.
- Tests unitaires : ` .\mvnw.cmd "-Dtest=TravelTimeServiceTest" test` depuis backend.
- Compilation front : `npm run build` depuis frontend.
- Test manuel : vérifier les valeurs et l'actualisation du bandeau, puis retirer la clé et vérifier que SUMO continue. Ne pas exposer la clé dans les captures.

## Limites
L'estimation TomTom concerne un véhicule classique et son itinéraire réel entre la position simulée actuelle et le point de soins ; elle n'est pas une prédiction de la priorité ambulance ni du trajet A* exact. Ne pas assimiler temps simulé et temps réel. Aucun appel externe ni compilation complète n'a pu être validé dans l'environnement de préparation (clé absente, dépendances Maven/npm non disponibles). Les tests fournis restent à exécuter localement. Le ZIP complet exclut les dépendances générées, l'historique Git et les résultats de simulation anciens.
