import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// The iped-web server (.\manage.ps1 web -Output <case>). Override with IPED_API.
const api = process.env.IPED_API ?? 'http://127.0.0.1:8080'

// Paths served by iped-web: the new /api endpoints and the original web API
// ones still used by the viewers (text, thumbnails, bookmarks, check boxes).
const proxy = Object.fromEntries(
  ['/api', '/sources', '/bookmarks', '/selection', '/swagger.json'].map((path) => [path, api]),
)

export default defineConfig({
  plugins: [react()],
  server: { proxy },
  preview: { proxy },
})
