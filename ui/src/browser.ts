/** Leaving the application, in one place that tests can replace. */
export const browser = {
  /** Replaces the page, so the back button does not return to a form that is done. */
  replace(address: string) { window.location.replace(address) },
}
