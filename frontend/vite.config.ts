import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const host = '127.0.0.1'
const backend = 'http://127.0.0.1:8081'
const proxy = { '/api': backend, '/oauth2': backend, '/login': backend, '/logout': backend }

export default defineConfig({
  plugins: [react()],
  server: { host, port: 5173, strictPort: true, proxy },
  preview: { host, proxy },
})
