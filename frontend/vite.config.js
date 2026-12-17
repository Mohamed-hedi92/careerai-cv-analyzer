import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // The app calls /api on its own origin; forward it to the backend.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
