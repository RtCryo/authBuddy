import { useState } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthorizationPage } from './pages/AuthorizationPage'
import { OverviewPage } from './pages/OverviewPage'
import { RegisterPage } from './pages/RegisterPage'
import { SignInPage } from './pages/SignInPage'

export default function App() {
  // Both forms share the email here, in memory only: router state would end up in the browser's history.
  const [email, setEmail] = useState('')
  return (
    <Routes>
      <Route path="/" element={<OverviewPage forgetEmail={() => setEmail('')} />} />
      <Route path="/sign-in" element={<SignInPage email={email} setEmail={setEmail} />} />
      <Route path="/register" element={<RegisterPage email={email} setEmail={setEmail} />} />
      {/* nginx answers with this application when an authorization is refused or gets no answer. */}
      <Route path="/api/auth/authorize" element={<AuthorizationPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
