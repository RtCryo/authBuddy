/** What a page needs to know of an answer. Status 0 means that none arrived. */
export type Answer = { status: number, email: string, retryAfter: string | null }

async function request(path: string, init: RequestInit = {}): Promise<Answer> {
  try {
    const response = await fetch(`/api/auth/${path}`, {
      cache: 'no-store',
      signal: AbortSignal.timeout(15_000),
      ...init,
      headers: { Accept: 'application/json', ...init.headers },
    })
    const body = await response.json().catch(() => null) as { email?: string } | null
    return { status: response.status, email: body?.email ?? '', retryAfter: response.headers.get('Retry-After') }
  } catch {
    return { status: 0, email: '', retryAfter: null }
  }
}

function sendCredentials(path: string, email: string, password: string) {
  return request(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })
}

export const getSession = () => request('session', { signal: AbortSignal.timeout(5_000) })

/** Asks for an authorization again without following it. Only 400 says that it is not valid. */
export async function isRefused(search: string) {
  try {
    const response = await fetch(`/api/auth/authorize${search}`, { cache: 'no-store', redirect: 'manual', signal: AbortSignal.timeout(5_000) })
    return response.status === 400
  } catch {
    return false
  }
}

export const signIn = (email: string, password: string) => sendCredentials('login', email, password)
export const register = (email: string, password: string) => sendCredentials('register', email, password)
export const signOut = () => request('logout', { method: 'POST' })

/** auth-service did not answer, or could not do its work. */
export const isUnavailable = (answer: Answer) => answer.status === 0 || answer.status >= 500

/** "in 40 seconds", "in 3 minutes", or "in a minute" when the answer gives no time. */
export function waitingTime(retryAfter: string | null) {
  if (!retryAfter || !/^\d+$/.test(retryAfter)) return 'in a minute'
  const seconds = Math.max(1, Number(retryAfter))
  const [count, unit] = seconds < 60 ? [seconds, 'second'] : [Math.ceil(seconds / 60), 'minute']
  return `in ${count} ${unit}${count === 1 ? '' : 's'}`
}
