import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { isUnavailable, register, waitingTime } from '../api'
import type { Answer } from '../api'
import { useContinue, useFormNeeded, useReplaceBetweenForms } from '../authorization'
import { AuthLayout } from '../components/AuthLayout'
import { ErrorNotice } from '../components/ErrorNotice'
import { invalidWhen } from '../failure'
import type { Failure } from '../failure'
import { productName } from '../products'

/** auth-service counts bytes, because BCrypt ignores everything after the 72nd. */
function checkPassword(password: string, confirm: string): Failure | null {
  const length = new TextEncoder().encode(password).length
  if (length < 8) return { message: 'The password is too short. Use at least 8 characters.', field: 'password' }
  if (length > 72) {
    return { message: 'The password is too long. Use at most 72 characters; accented letters, other alphabets, and emoji count as two to four.', field: 'password' }
  }
  return password === confirm ? null : { message: 'The passwords do not match.', field: 'confirm' }
}

export function RegisterPage({ email, setEmail }: { email: string, setEmail: (email: string) => void }) {
  const { search } = useLocation()
  const formNeeded = useFormNeeded()
  const proceed = useContinue()
  const replace = useReplaceBetweenForms()
  const product = productName(search)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [failure, setFailure] = useState<Failure | null>(null)
  const [pending, setPending] = useState(false)

  function explain(answer: Answer): Failure {
    if (answer.status === 409) {
      return { message: <>An account with this email already exists. <Link replace={replace} to={{ pathname: '/sign-in', search }}>Sign in with it</Link></> }
    }
    if (answer.status === 400) return { message: 'Check the email address, and use a password of 8 to 72 characters.' }
    if (answer.status === 403) return { message: 'Creating accounts is turned off on this homeBuddy.' }
    if (answer.status === 429) return { message: `Too many attempts. Try again ${waitingTime(answer.retryAfter)}.` }
    if (isUnavailable(answer)) return { message: 'Creating an account is temporarily unavailable. Try again in a moment.' }
    return { message: 'We could not create your account. Try again.' }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = checkPassword(password, confirm)
    setFailure(invalid)
    if (invalid) return
    setPending(true)
    const answer = await register(email, password)
    // After success the form stays disabled until the next page is there.
    if (answer.status === 201) return proceed()
    setFailure(explain(answer))
    setPending(false)
  }

  return (
    <AuthLayout
      eyebrow="Get started"
      title="Create your account"
      description={<>One homeBuddy account for your family opens all homeBuddy products.{product && <> You continue to <strong>{product}</strong> afterwards.</>}</>}
      footer={formNeeded && <>Already have an account? <Link replace={replace} to={{ pathname: '/sign-in', search }}>Sign in</Link></>}
    >
      {!formNeeded ? <p role="status">Checking your sign-in…</p> :
        <form className="form-stack" onSubmit={submit}>
          {failure && <ErrorNotice failure={failure} />}
          <label className="field"><span>Email address</span>
            <input type="email" name="email" autoComplete="username" required value={email} onChange={event => setEmail(event.target.value)} /></label>
          <label className="field"><span>Password</span>
            <input type="password" name="password" autoComplete="new-password" required value={password}
              onChange={event => setPassword(event.target.value)} {...invalidWhen(failure?.field === 'password', 'password-hint')} />
            <small id="password-hint" aria-hidden="true">8 to 72 characters</small></label>
          <label className="field"><span>Confirm password</span>
            <input type="password" name="confirm" autoComplete="new-password" required value={confirm}
              onChange={event => setConfirm(event.target.value)} {...invalidWhen(failure?.field === 'confirm')} /></label>
          <button className="button button-primary auth-submit" type="submit" disabled={pending}>{pending ? 'Creating account…' : 'Create account'}</button>
        </form>}
    </AuthLayout>
  )
}
