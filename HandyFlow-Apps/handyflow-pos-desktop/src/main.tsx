import React from 'react'
import ReactDOM from 'react-dom/client'
import { App } from './App'
import { initStorage } from './lib/shared'
import './styles.css'

const root = ReactDOM.createRoot(document.getElementById('root') as HTMLElement)

// The till's data must be open before any screen can sell. If it cannot be, say so instead of selling into a store that cannot save.
initStorage().then(
  () => root.render(<React.StrictMode><App /></React.StrictMode>),
  (e) => root.render(<div role="alert" style={{ padding: 24 }}><h2>The till could not open its data</h2><p>{e instanceof Error ? e.message : String(e)}</p><p>Do not sell on this till. Close the app and start it again; if this stays, call support. Nothing was deleted.</p></div>),
)
