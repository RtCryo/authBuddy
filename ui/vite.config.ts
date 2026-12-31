import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig } from 'vite'

// The pages cannot sign in from the development server: auth-service accepts only the auth host's origin.
export default defineConfig({ plugins: [react(), tailwindcss()] })
