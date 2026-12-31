import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { isUnavailable, signIn, waitingTime } from '../api'
import type { Answer } from '../api'
import { useContinue, useFormNeeded, useReplaceBetweenForms } from '../authorization'
import { AuthLayout } from '../components/AuthLayout'
import { ErrorNotice } from '../components/ErrorNotice'
import { invalidWhen } from '../failure'
import type { Failure } from '../failure'
import { productName } from '../products'

function explain(answer: Answer): Failure {
  if (answer.status === 401) return { message: 'Email or password is wrong.', field: 'credentials' }
  if (answer.status === 429) return { message: `Too many attempts. Try again ${waitingTime(answer.retryAfter)}.` }
  if (isUnavailable(answer)) return { message: 'Signing in is temporarily unavailable. Try again in a moment.' }
  return { message: 'We could not sign you in. Check your email and password and try again.' }
}

export function SignInPage({ email, setEmail }: { email: string, setEmail: (email: string) => void }) {
  const { search, state } = useLocation() as { search: string, state: { signedOut?: boolean } | null }
  const formNeeded = useFormNeeded()
  const proceed = useContinue()
  const replace = useReplaceBetweenForms()
  const product = productName(search)
  const [password, setPassword] = useState('')
  const [failure, setFailure] = useState<Failure | null>(null)
  const [pending, setPending] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setFailure(null)
    setPending(true)
    const answer = await signIn(email, password)
    // After success the form stays disabled until the next page is there.
    if (answer.status === 200) return proceed()
    setFailure(explain(answer))
    setPending(false)
  }

  return (
    <AuthLayout
      eyebrow="Welcome back"
      title="Sign in"
      description={product
        ? <>Continue to <strong>{product}</strong> with your homeBuddy account. It opens all homeBuddy products.</>
        : 'Use your homeBuddy account. It opens all homeBuddy products.'}
      footer={formNeeded && <>New to homeBuddy? <Link replace={replace} to={{ pathname: '/register', search }}>Create an account</Link></>}
    >
      {!formNeeded ? <p role="status">Checking your sign-in…</p> :
        <form className="form-stack" onSubmit={submit}>
          {state?.signedOut && !failure && <div className="notice notice-success" role="status">You are signed out of homeBuddy in this browser.</div>}
          {failure && <ErrorNotice failure={failure} />}
          <label className="field"><span>Email address</span>
            <input type="email" name="email" autoComplete="username" required value={email}
              onChange={event => setEmail(event.target.value)} {...invalidWhen(failure?.field === 'credentials')} /></label>
          <label className="field"><span>Password</span>
            <input type="password" name="password" autoComplete="current-password" required value={password}
              onChange={event => setPassword(event.target.value)} {...invalidWhen(failure?.field === 'credentials')} /></label>
          <button className="button button-primary auth-submit" type="submit" disabled={pending}>{pending ? 'Signing in…' : 'Sign in'}</button>
        </form>}
    </AuthLayout>
  )
}
