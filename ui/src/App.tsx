import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthorizationPage } from './pages/AuthorizationPage'
import { OverviewPage } from './pages/OverviewPage'
import { RegisterPage } from './pages/RegisterPage'
import { SignInPage } from './pages/SignInPage'

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<OverviewPage />} />
      <Route path="/sign-in" element={<SignInPage />} />
      <Route path="/register" element={<RegisterPage />} />
      {/* nginx answers with this application when an authorization is refused or gets no answer. */}
      <Route path="/api/auth/authorize" element={<AuthorizationPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
