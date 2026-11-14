import path from 'node:path'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': path.resolve(__dirname, './src') },
  },
  server: {
    // In dev, forward /api calls to Spring Boot so the browser sees one origin (no CORS).
    proxy: { '/api': process.env.BACKEND_URL ?? 'http://localhost:8081' },
  },
})
