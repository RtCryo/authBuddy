import { useEffect, useRef } from 'react'
import type { ReactNode } from 'react'
import { useNavigationType } from 'react-router-dom'
import { HomeIcon } from './Icons'

type AuthLayoutProps = {
  eyebrow: string
  title: string
  description: ReactNode
  children: ReactNode
  footer?: ReactNode
}

export function AuthLayout({ eyebrow, title, description, children, footer }: AuthLayoutProps) {
  const heading = useRef<HTMLHeadingElement>(null)
  const navigation = useNavigationType()

  useEffect(() => { document.title = `${title} · homeBuddy` }, [title])
  // The link that led here is gone, so the focus continues at the heading of the new page.
  useEffect(() => { if (navigation !== 'POP') heading.current?.focus() }, [navigation])

  return (
    <div className="auth-page">
      <div className="auth-card">
        <main className="auth-form-panel">
          <div className="brand">
            <span className="brand-mark"><HomeIcon /></span>
            <span className="brand-name">home<span>Buddy</span></span>
          </div>
          <div className="auth-form-content">
            <p className="auth-eyebrow">{eyebrow}</p>
            <h1 ref={heading} tabIndex={-1}>{title}</h1>
            <p className="auth-description">{description}</p>
            {children}
            {footer && <div className="auth-footer">{footer}</div>}
          </div>
          <p className="auth-privacy">Your password goes only to the sign-in service of this homeBuddy, never to a product.</p>
        </main>
        <aside className="auth-story" aria-label="About homeBuddy">
          <div className="story-orbit" aria-hidden="true"><div className="story-card">One account for your household</div></div>
          <div className="story-copy"><h2>Sign in once.</h2><p>Every homeBuddy product then opens in this browser.</p></div>
        </aside>
      </div>
    </div>
  )
}
