import { useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { isRefused } from '../api'
import { browser } from '../browser'
import { AuthLayout } from '../components/AuthLayout'
import { productName } from '../products'

/**
 * Stands at the address of an authorization that was refused or got no answer. A page cannot read its
 * own status in every browser, so the same authorization is asked for again.
 */
export function AuthorizationPage() {
  const { search } = useLocation()
  const product = productName(search)
  const [state, setState] = useState<'checking' | 'unavailable' | 'invalid'>('checking')

  useEffect(() => {
    void isRefused(search).then(refused => setState(refused ? 'invalid' : 'unavailable'))
  }, [search])

  if (state === 'checking') {
    return <AuthLayout eyebrow="Sign in" title="One moment" description="We are checking what went wrong."><p role="status">Checking…</p></AuthLayout>
  }
  if (state === 'unavailable') {
    return (
      <AuthLayout eyebrow="Sign in" title="Temporarily unavailable" description={`Signing in${product ? ` to ${product}` : ''} is temporarily unavailable.`}>
        <div className="notice notice-error" role="alert">The sign-in service did not answer. Nothing is lost; try again in a moment.</div>
        <button className="button button-primary auth-submit" type="button" onClick={() => browser.replace(`/api/auth/authorize${search}`)}>Try again</button>
      </AuthLayout>
    )
  }
  return (
    <AuthLayout eyebrow="Sign in" title="This link is not valid" description="Open the product again to sign in.">
      <div className="notice notice-error" role="alert">The link that led here is incomplete, or it names an address that does not belong to this homeBuddy. No other site was opened.</div>
      <Link className="button button-primary auth-submit" to="/">Go to the overview</Link>
    </AuthLayout>
  )
}
