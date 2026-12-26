import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // scripts/bundle-size.mjs reads the manifest
  build: { manifest: true },
})
