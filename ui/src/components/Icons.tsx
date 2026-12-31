import type { ReactNode } from 'react'

const icon = (path: ReactNode) => function Icon({ size = 20 }: { size?: number }) {
  return <svg viewBox="0 0 24 24" width={size} height={size} fill="none" stroke="currentColor" strokeWidth="2"
    strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">{path}</svg>
}

export const HomeIcon = icon(<path d="m3 11 9-8 9 8M5 9.5V21h5v-6h4v6h5V9.5" />)
export const NextIcon = icon(<path d="m9 5 7 7-7 7" />)
