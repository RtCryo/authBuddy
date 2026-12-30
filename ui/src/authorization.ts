import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { getSession } from './api'
import { browser } from './browser'

/** Continues where the user wanted to go: with the product's authorization, or to the overview. */
export function useContinue() {
  const { search } = useLocation()
  const navigate = useNavigate()
  return () => {
    if (new URLSearchParams(search).has('client_id')) browser.replace(`/api/auth/authorize${search}`)
    else navigate('/', { replace: true })
  }
}

/**
 * True once it is clear that a form is needed. A browser that is signed in already continues instead,
 * also when that happened in another tab while the form was open.
 */
export function useFormNeeded() {
  const [needed, setNeeded] = useState(false)
  const proceed = useContinue()
  useEffect(() => {
    let current = true
    const check = () => {
      if (document.visibilityState === 'hidden') return
      void getSession().then(answer => {
        if (!current) return
        if (answer.status === 200) proceed()
        else setNeeded(true)
      })
    }
    check()
    window.addEventListener('focus', check)
    document.addEventListener('visibilitychange', check)
    return () => {
      current = false
      window.removeEventListener('focus', check)
      document.removeEventListener('visibilitychange', check)
    }
    // Once for each visit of the page.
    // eslint-disable-next-line react/exhaustive-deps
  }, [])
  return needed
}
