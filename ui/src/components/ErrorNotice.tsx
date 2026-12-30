import { useEffect, useRef } from 'react'
import { failureId } from '../failure'
import type { Failure } from '../failure'

/** Takes the focus for every new failure, also when its text is the same as before. */
export function ErrorNotice({ failure }: { failure: Failure }) {
  const notice = useRef<HTMLDivElement>(null)
  useEffect(() => notice.current?.focus(), [failure])
  return <div className="notice notice-error" role="alert" id={failureId} tabIndex={-1} ref={notice}>{failure.message}</div>
}
