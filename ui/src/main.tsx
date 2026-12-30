import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import './index.css'
import App from './App'

// A page restored from the browser's back/forward cache may be older than the sign-in.
window.addEventListener('pageshow', event => { if (event.persisted) window.location.reload() })

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter><App /></BrowserRouter>
  </StrictMode>,
)
