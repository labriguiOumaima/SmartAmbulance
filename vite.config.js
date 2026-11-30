import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
// Le proxy évite les problèmes CORS quand le backend Spring Boot tourne sur :8080
export default defineConfig({
  plugins: [react()],
  server: { port: 5173, proxy: { '/api': 'http://localhost:8080' } },
})
