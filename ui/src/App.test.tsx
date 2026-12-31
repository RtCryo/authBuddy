import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { BrowserRouter, MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { waitingTime } from './api'
import { browser } from './browser'
import { productAddress, products } from './products'

const authorization = '?client_id=calendarbuddy&redirect_uri=https%3A%2F%2Fcalendar.localhost%2Fauth%2Fcallback&state=a%20b&code_challenge=c&code_challenge_method=S256'
const email = 'family@example.com'
const password = 'correct horse'
// On the page for a new account the label also holds the hint, which is hidden from the name.
const passwordField = /^Password/

type Reply = { status: number, body?: object, headers?: Record<string, string> } | 'none'
type Route = 'authorize' | 'session' | 'login' | 'register' | 'logout'
let replies: Record<Route, Reply[]>
let requests: { path: string, method: string, body?: unknown }[]
let left: ReturnType<typeof vi.spyOn>

/** Answers from auth-service in order; the last one repeats. */
function answers(route: Route, ...list: Reply[]) { replies[route] = list }
const sent = (route: Route) => requests.filter(request => request.path === `/api/auth/${route}`)

beforeEach(() => {
  requests = []
  replies = { authorize: [], session: [{ status: 401 }], login: [], register: [], logout: [] }
  vi.stubGlobal('fetch', async (path: string, init: RequestInit) => {
    requests.push({ path, method: init.method ?? 'GET', body: init.body ? JSON.parse(init.body as string) : undefined })
    const list = replies[path.replace('/api/auth/', '').replace(/\?.*/, '') as Route]
    const reply = list.length > 1 ? list.shift()! : list[0]
    if (!reply || reply === 'none') throw new TypeError('Failed to fetch')
    return new Response(reply.status === 204 ? null : JSON.stringify(reply.body ?? {}), { status: reply.status, headers: reply.headers })
  })
  left = vi.spyOn(browser, 'replace').mockImplementation(() => {})
})
afterEach(() => { cleanup(); vi.unstubAllGlobals(); vi.restoreAllMocks() })

const open = (address: string) => render(<MemoryRouter initialEntries={[address]}><App /></MemoryRouter>)
const button = (name: string) => screen.getByRole('button', { name })

async function signIn() {
  await userEvent.type(await screen.findByLabelText('Email address'), email)
  await userEvent.type(screen.getByLabelText(passwordField), password)
  await userEvent.click(button('Sign in'))
}

async function createAccount(first = password, second = first) {
  const field = await screen.findByLabelText('Email address')
  await userEvent.clear(field)
  await userEvent.type(field, email)
  // Pasted, because typing 73 characters is slow and says nothing more.
  for (const [label, value] of [[passwordField, first], ['Confirm password', second]] as const) {
    await userEvent.clear(screen.getByLabelText(label))
    await userEvent.click(screen.getByLabelText(label))
    await userEvent.paste(value)
  }
  await userEvent.click(button('Create account'))
}

describe('signing in', () => {
  it('names the product and continues with its authorization unchanged', async () => {
    answers('login', { status: 200, body: { email } })
    open(`/sign-in${authorization}`)
    expect(screen.getByText('calendarBuddy')).toBeInTheDocument()
    await signIn()
    expect(sent('login')).toEqual([{ path: '/api/auth/login', method: 'POST', body: { email, password } }])
    expect(left).toHaveBeenCalledExactlyOnceWith(`/api/auth/authorize${authorization}`)
  })

  it('opens the overview without a product', async () => {
    answers('session', { status: 401 }, { status: 200, body: { email } })
    answers('login', { status: 200, body: { email } })
    open('/sign-in')
    await signIn()
    expect(await screen.findByRole('heading', { name: 'You are signed in' })).toBeInTheDocument()
    expect(left).not.toHaveBeenCalled()
  })

  it('says that the account opens all products', async () => {
    open('/sign-in')
    expect(await screen.findByText(/opens all homeBuddy products/)).toBeInTheDocument()
  })

  it.each([
    '?client_id=evilbuddy&message=Call+us',
    '?client_id=%3Cb%3Eevilbuddy%3C%2Fb%3E',
    '?product=evilbuddy',
  ])('shows nothing from an unknown address %s', async search => {
    open(`/sign-in${search}`)
    await screen.findByLabelText('Email address')
    expect(document.body).not.toHaveTextContent(/evil|Call us/)
    expect(screen.getByText('Use your homeBuddy account. It opens all homeBuddy products.')).toBeInTheDocument()
  })

  it('continues without a form when the browser is signed in already', async () => {
    answers('session', { status: 200, body: { email } })
    open(`/sign-in${authorization}`)
    await vi.waitFor(() => expect(left).toHaveBeenCalledWith(`/api/auth/authorize${authorization}`))
    expect(screen.queryByLabelText(passwordField)).not.toBeInTheDocument()
    cleanup()
    open('/sign-in')
    expect(await screen.findByRole('heading', { name: 'You are signed in' })).toBeInTheDocument()
  })

  it('continues when the user signed in in another tab meanwhile', async () => {
    answers('session', { status: 401 }, { status: 401 }, { status: 200, body: { email } })
    open(`/sign-in${authorization}`)
    await userEvent.type(await screen.findByLabelText('Email address'), email)
    await act(async () => { window.dispatchEvent(new Event('focus')) })
    expect(left).not.toHaveBeenCalled()
    expect(screen.getByLabelText('Email address')).toHaveValue(email)
    await act(async () => { document.dispatchEvent(new Event('visibilitychange')) })
    await vi.waitFor(() => expect(left).toHaveBeenCalledExactlyOnceWith(`/api/auth/authorize${authorization}`))
  })

  it('links to creating an account and back without losing the product', async () => {
    answers('register', { status: 201, body: { email } })
    open(`/sign-in${authorization}`)
    await userEvent.click(await screen.findByRole('link', { name: 'Create an account' }))
    expect(screen.getByRole('heading', { name: 'Create your account' })).toHaveFocus()
    expect(screen.getByText('calendarBuddy')).toBeInTheDocument()
    await userEvent.click(await screen.findByRole('link', { name: 'Sign in' }))
    expect(screen.getByText('calendarBuddy')).toBeInTheDocument()
    await userEvent.click(await screen.findByRole('link', { name: 'Create an account' }))
    await createAccount()
    expect(left).toHaveBeenCalledExactlyOnceWith(`/api/auth/authorize${authorization}`)
  })

  // Back after registering would otherwise open the other form, which continues to a second callback.
  it('keeps one history entry for both forms within an authorization', async () => {
    window.history.replaceState(null, '', `/sign-in${authorization}`)
    render(<BrowserRouter><App /></BrowserRouter>)
    const entries = window.history.length
    await userEvent.click(await screen.findByRole('link', { name: 'Create an account' }))
    expect(window.location.pathname + window.location.search).toBe(`/register${authorization}`)
    await userEvent.click(await screen.findByRole('link', { name: 'Sign in' }))
    expect(window.location.pathname + window.location.search).toBe(`/sign-in${authorization}`)
    expect(window.history.length).toBe(entries)
  })

  it('keeps one history entry when an existing account leads to signing in', async () => {
    answers('register', { status: 409 })
    window.history.replaceState(null, '', `/register${authorization}`)
    render(<BrowserRouter><App /></BrowserRouter>)
    const entries = window.history.length
    await createAccount()
    await userEvent.click(await screen.findByRole('link', { name: 'Sign in with it' }))
    expect(window.location.pathname).toBe('/sign-in')
    expect(window.history.length).toBe(entries)
  })

  it('returns with Back from creating an account when the auth host was opened directly', async () => {
    window.history.replaceState(null, '', '/sign-in')
    render(<BrowserRouter><App /></BrowserRouter>)
    await userEvent.click(await screen.findByRole('link', { name: 'Create an account' }))
    expect(screen.getByRole('heading', { name: 'Create your account' })).toBeInTheDocument()
    await act(async () => window.history.back())
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('has labelled fields that password managers know', async () => {
    open('/sign-in')
    expect(await screen.findByLabelText('Email address')).toHaveAttribute('autocomplete', 'username')
    expect(screen.getByLabelText(passwordField)).toHaveAttribute('autocomplete', 'current-password')
    cleanup()
    open('/register')
    expect(await screen.findByLabelText(passwordField)).toHaveAttribute('autocomplete', 'new-password')
    expect(screen.getByLabelText(passwordField)).toHaveAccessibleDescription('8 to 72 characters')
  })

  it('submits once per request', async () => {
    let finish: (reply: Response) => void
    const answer = new Promise<Response>(resolve => { finish = resolve })
    const post = vi.fn(() => answer)
    vi.stubGlobal('fetch', (path: string) => path.endsWith('login') ? post() : Promise.resolve(new Response('{}', { status: 401 })))
    open('/sign-in')
    await signIn()
    expect(button('Signing in…')).toBeDisabled()
    await userEvent.type(screen.getByLabelText(passwordField), '{Enter}')
    await userEvent.click(button('Signing in…'))
    expect(post).toHaveBeenCalledTimes(1)
    await act(async () => finish(new Response('{}', { status: 401 })))
    expect(button('Sign in')).toBeEnabled()
  })

  it('works by keyboard in a logical order', async () => {
    answers('login', { status: 200, body: { email } })
    open(`/sign-in${authorization}`)
    await screen.findByLabelText('Email address')
    await userEvent.tab()
    expect(screen.getByLabelText('Email address')).toHaveFocus()
    await userEvent.keyboard(email)
    await userEvent.tab()
    expect(screen.getByLabelText(passwordField)).toHaveFocus()
    await userEvent.keyboard(password)
    await userEvent.tab()
    expect(button('Sign in')).toHaveFocus()
    await userEvent.tab()
    expect(screen.getByRole('link', { name: 'Create an account' })).toHaveFocus()
    await userEvent.tab({ shift: true })
    await userEvent.keyboard('{Enter}')
    await vi.waitFor(() => expect(left).toHaveBeenCalled())
  })
})

describe('failures of signing in', () => {
  it.each<[string, Reply, string]>([
    ['a wrong password', { status: 401 }, 'Email or password is wrong.'],
    ['too many attempts', { status: 429, headers: { 'Retry-After': '42' } }, 'Too many attempts. Try again in 42 seconds.'],
    ['too many attempts at the edge', { status: 429 }, 'Too many attempts. Try again in a minute.'],
    ['no answer', 'none', 'Signing in is temporarily unavailable.'],
    ['a stopped auth-service', { status: 502 }, 'Signing in is temporarily unavailable.'],
    ['input that is not valid', { status: 400 }, 'We could not sign you in.'],
  ])('explains %s, keeps the email, and moves the focus', async (_, reply, text) => {
    answers('login', reply)
    open(`/sign-in${authorization}`)
    await signIn()
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent(text)
    expect(alert).toHaveFocus()
    expect(screen.getByLabelText('Email address')).toHaveValue(email)
    expect(button('Sign in')).toBeEnabled()
    expect(left).not.toHaveBeenCalled()
  })

  it('announces the same failure again', async () => {
    answers('login', { status: 401 })
    open('/sign-in')
    await signIn()
    expect(await screen.findByRole('alert')).toHaveFocus()
    expect(screen.getByLabelText(passwordField)).toHaveAccessibleDescription('Email or password is wrong.')
    await userEvent.click(button('Sign in'))
    await vi.waitFor(() => expect(sent('login')).toHaveLength(2))
    await vi.waitFor(() => expect(screen.getByRole('alert')).toHaveFocus())
  })

  it('shows the form while auth-service is unavailable', async () => {
    answers('session', { status: 502 })
    open('/sign-in')
    expect(await screen.findByLabelText(passwordField)).toBeInTheDocument()
  })

  it('formats the time to wait', () => {
    expect(waitingTime('0')).toBe('in 1 second')
    expect(waitingTime('1')).toBe('in 1 second')
    expect(waitingTime('59')).toBe('in 59 seconds')
    expect(waitingTime('60')).toBe('in 1 minute')
    expect(waitingTime('61')).toBe('in 2 minutes')
    expect(waitingTime('Wed, 21 Oct 2026 07:28:00 GMT')).toBe('in a minute')
    expect(waitingTime(null)).toBe('in a minute')
  })
})

describe('creating an account', () => {
  it('signs in and continues to the product', async () => {
    answers('register', { status: 201, body: { email } })
    open(`/register${authorization}`)
    await createAccount()
    expect(sent('register')[0].body).toEqual({ email, password })
    expect(left).toHaveBeenCalledExactlyOnceWith(`/api/auth/authorize${authorization}`)
  })

  it.each([
    ['7 bytes', '1234567', 'too short'],
    ['73 bytes', 'x'.repeat(73), 'too long'],
    ['73 bytes in 37 characters', `${'ü'.repeat(36)}x`, 'too long'],
  ])('refuses a password of %s without asking', async (_, value, text) => {
    open('/register')
    await createAccount(value)
    expect(await screen.findByRole('alert')).toHaveTextContent(text)
    expect(screen.getByRole('alert')).toHaveFocus()
    expect(screen.getByLabelText(passwordField)).toBeInvalid()
    expect(screen.getByLabelText('Email address')).toHaveValue(email)
    expect(sent('register')).toHaveLength(0)
  })

  it.each([['8 bytes', '12345678'], ['8 bytes in 4 characters', 'üüüü'], ['72 bytes', 'x'.repeat(72)]])(
    'accepts a password of %s', async (_, value) => {
      answers('register', { status: 201, body: { email } })
      open('/register')
      await createAccount(value)
      expect(sent('register')).toHaveLength(1)
    })

  it('refuses passwords that do not match, also a second time', async () => {
    open('/register')
    await createAccount(password, 'something else')
    expect(await screen.findByRole('alert')).toHaveTextContent('do not match')
    expect(screen.getByLabelText('Confirm password')).toBeInvalid()
    await userEvent.click(button('Create account'))
    expect(screen.getByRole('alert')).toHaveFocus()
    expect(sent('register')).toHaveLength(0)
  })

  it('leads an existing account to signing in with the email and the product', async () => {
    answers('register', { status: 409 })
    open(`/register${authorization}`)
    await createAccount()
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('An account with this email already exists.')
    await userEvent.click(within(alert).getByRole('link', { name: 'Sign in with it' }))
    expect(await screen.findByLabelText('Email address')).toHaveValue(email)
    expect(screen.getByText('calendarBuddy')).toBeInTheDocument()
  })

  it('keeps the email out of the browser history', async () => {
    answers('register', { status: 409 })
    window.history.replaceState(null, '', '/register')
    render(<BrowserRouter><App /></BrowserRouter>)
    await createAccount()
    await userEvent.click(await screen.findByRole('link', { name: 'Sign in with it' }))
    expect(await screen.findByLabelText('Email address')).toHaveValue(email)
    expect(window.location.pathname).toBe('/sign-in')
    expect(JSON.stringify(window.history.state) + window.location.href).not.toContain(email)
  })

  it.each<[string, Reply, string]>([
    ['disabled registration', { status: 403 }, 'Creating accounts is turned off'],
    ['input that is not valid', { status: 400 }, 'Check the email address'],
    ['too many attempts', { status: 429, headers: { 'Retry-After': '120' } }, 'Try again in 2 minutes.'],
    ['too many attempts without a time', { status: 429 }, 'Try again in a minute.'],
    ['no answer', 'none', 'temporarily unavailable'],
  ])('explains %s and keeps the email', async (_, reply, text) => {
    answers('register', reply)
    open('/register')
    await createAccount()
    expect(await screen.findByRole('alert')).toHaveTextContent(text)
    expect(screen.getByLabelText('Email address')).toHaveValue(email)
  })
})

describe('the overview', () => {
  const signedIn: Reply = { status: 200, body: { email } }

  it('shows the email and links to every product', async () => {
    answers('session', signedIn)
    open('/')
    expect(await screen.findByText(email)).toBeInTheDocument()
    const links = within(screen.getByRole('navigation', { name: 'Products' })).getAllByRole('link')
    expect(links.map(link => link.getAttribute('href')))
      .toEqual(['https://finanz.localhost/', 'https://calendar.localhost/', 'https://voice.localhost/'])
    expect(screen.getByText(/follow within 15 minutes.*Other devices stay signed in/)).toBeInTheDocument()
    expect(screen.queryByLabelText(passwordField)).not.toBeInTheDocument()
  })

  it('links to the hosts of the same base', () => {
    const addresses = (host: string) => products.map(product => productAddress(product, host))
    expect(addresses('auth.localhost')).toEqual(['https://finanz.localhost/', 'https://calendar.localhost/', 'https://voice.localhost/'])
    expect(addresses('auth.homebuddy.home.arpa')).toEqual([
      'https://finanz.homebuddy.home.arpa/', 'https://calendar.homebuddy.home.arpa/', 'https://voice.homebuddy.home.arpa/'])
  })

  it('leads to the sign-in page without a session', async () => {
    open('/')
    expect(await screen.findByLabelText(passwordField)).toBeInTheDocument()
  })

  it('signs out and says so on the sign-in page', async () => {
    answers('session', signedIn, { status: 401 })
    answers('logout', { status: 204 })
    open('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out of all products' }))
    expect(await screen.findByText(/You are signed out/)).toHaveAttribute('role', 'status')
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(sent('logout')).toEqual([{ path: '/api/auth/logout', method: 'POST', body: undefined }])
  })

  it('does not offer the email to the next person after signing out', async () => {
    answers('session', { status: 401 }, signedIn, { status: 401 })
    answers('login', { status: 200, body: { email } })
    answers('logout', { status: 204 })
    open('/sign-in')
    await signIn()
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out of all products' }))
    expect(await screen.findByLabelText('Email address')).toHaveValue('')
  })

  it.each<[string, Reply]>([['no answer', 'none'], ['a server error', { status: 503 }], ['a refusal', { status: 403 }]])(
    'says that the user is still signed in after %s', async (_, reply) => {
      answers('session', signedIn)
      answers('logout', reply)
      open('/')
      await userEvent.click(await screen.findByRole('button', { name: 'Sign out of all products' }))
      expect(await screen.findByRole('alert')).toHaveTextContent('You are still signed in.')
      expect(screen.getByRole('alert')).toHaveFocus()
      expect(button('Sign out of all products')).toBeEnabled()
    })

  it('offers to retry while auth-service is unavailable', async () => {
    answers('session', { status: 502 }, signedIn)
    open('/')
    expect(await screen.findByRole('alert')).toHaveTextContent('temporarily unavailable')
    await userEvent.click(button('Retry'))
    expect(await screen.findByText(email)).toBeInTheDocument()
  })
})

describe('an authorization that shows the application', () => {
  it.each<[string, Reply]>([['signed out', { status: 401 }], ['signed in', { status: 200, body: { email } }]])(
    'explains a link that is not valid while %s', async (_, reply) => {
      answers('session', reply)
      answers('authorize', { status: 400 })
      open('/api/auth/authorize?client_id=calendarbuddy&redirect_uri=https%3A%2F%2Fexample.com%2F')
      expect(await screen.findByRole('heading', { name: 'This link is not valid' })).toBeInTheDocument()
      expect(document.body).not.toHaveTextContent('example.com')
      expect(screen.getByRole('link', { name: 'Go to the overview' })).toHaveAttribute('href', '/')
      expect(left).not.toHaveBeenCalled()
    })

  it.each<[string, Reply]>([['does not answer', 'none'], ['is stopped', { status: 502 }], ['has no database', { status: 500 }], ['is back already', { status: 303 }]])(
    'offers the same authorization again when auth-service %s', async (_, reply) => {
      answers('authorize', reply)
      open(`/api/auth/authorize${authorization}`)
      expect(await screen.findByText('Signing in to calendarBuddy is temporarily unavailable.')).toBeInTheDocument()
      await userEvent.click(button('Try again'))
      expect(left).toHaveBeenCalledExactlyOnceWith(`/api/auth/authorize${authorization}`)
    })
})
