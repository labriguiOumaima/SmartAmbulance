@echo off
cd /d "%~dp0"
echo Le backend doit etre demarre sur le port 8090.
curl --fail-with-body -X POST "http://localhost:8090/api/simulation/accident/executer?detour=true&gui=true&delaiMs=40" -o resultat-backend.json
if errorlevel 1 (echo Echec : consulter resultat-backend.json et le backend.) else (echo Simulation terminee.)
pause
