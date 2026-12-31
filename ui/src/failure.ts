import type { ReactNode } from 'react'

/** A failure to show above a form, and the fields that caused it. */
export type Failure = { message: ReactNode, field?: 'credentials' | 'password' | 'confirm' }

export const failureId = 'failure'

/** Marks a field as the cause of the failure and connects it with the text. */
export function invalidWhen(invalid: boolean, hintId?: string) {
  const description = [invalid && failureId, hintId].filter(Boolean).join(' ')
  return { 'aria-invalid': invalid || undefined, 'aria-describedby': description || undefined }
}
