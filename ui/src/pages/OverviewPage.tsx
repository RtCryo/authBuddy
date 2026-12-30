import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { getSession, signOut } from '../api'
import type { Answer } from '../api'
import { AuthLayout } from '../components/AuthLayout'
import { ErrorNotice } from '../components/ErrorNotice'
import { NextIcon } from '../components/Icons'
import type { Failure } from '../failure'
import { productAddress, products } from '../products'

export function OverviewPage({ forgetEmail }: { forgetEmail: () => void }) {
  const navigate = useNavigate()
  const [session, setSession] = useState<Answer | null>(null)
  const [failure, setFailure] = useState<Failure | null>(null)
  const [pending, setPending] = useState(false)

  useEffect(() => { void getSession().then(setSession) }, [])
  useEffect(() => { if (session?.status === 401) navigate('/sign-in', { replace: true }) }, [session, navigate])

  function retry() {
    setSession(null)
    void getSession().then(setSession)
  }

  async function leave() {
    setFailure(null)
    setPending(true)
    const answer = await signOut()
    if (answer.status === 204) {
      forgetEmail()
      return navigate('/sign-in', { replace: true, state: { signedOut: true } })
    }
    setFailure({ message: 'Signing out did not succeed. You are still signed in. Try again in a moment.' })
    setPending(false)
  }

  if (!session || session.status === 401) {
    return <AuthLayout eyebrow="Your account" title="homeBuddy" description="One account opens all homeBuddy products."><p role="status">Checking your sign-in…</p></AuthLayout>
  }
  if (session.status !== 200) {
    return (
      <AuthLayout eyebrow="Your account" title="homeBuddy" description="One account opens all homeBuddy products.">
        <div className="notice notice-error" role="alert">
          The sign-in service is temporarily unavailable.
          <button className="button button-secondary" type="button" onClick={retry}>Retry</button>
        </div>
      </AuthLayout>
    )
  }
  return (
    <AuthLayout eyebrow="Your account" title="You are signed in" description={<>As <strong>{session.email}</strong>. Choose a product to open.</>}>
      <nav aria-label="Products">
        <ul className="product-list">
          {products.map(product => (
            <li key={product.client}>
              <a className="product-link" href={productAddress(product, window.location.hostname)}>
                <span><strong>{product.name}</strong><small>{product.purpose}</small></span><NextIcon />
              </a>
            </li>
          ))}
        </ul>
      </nav>
      <div className="sign-out">
        {failure && <ErrorNotice failure={failure} />}
        <button className="button button-secondary auth-submit" type="button" disabled={pending} aria-describedby="sign-out-hint" onClick={leave}>
          {pending ? 'Signing out…' : 'Sign out of all products'}
        </button>
        <p id="sign-out-hint">This applies to this browser. Products that are already open follow within 15 minutes. Other devices stay signed in. A product that still shows its own sign-in form is signed out separately.</p>
      </div>
    </AuthLayout>
  )
}
