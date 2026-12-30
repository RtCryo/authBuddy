export type Product = { client: string, label: string, name: string, purpose: string }

// The same clients as in auth-service's enum Product.
export const products: Product[] = [
  { client: 'finanzbuddy', label: 'finanz', name: 'finanzBuddy', purpose: 'Bank statements and spending' },
  { client: 'calendarbuddy', label: 'calendar', name: 'calendarBuddy', purpose: 'Family calendar' },
  { client: 'voicebuddy', label: 'voice', name: 'voiceBuddy', purpose: 'Voice control and its settings' },
]

/** The name of the product the user came from. Nothing from the address is ever shown itself. */
export function productName(search: string) {
  const client = new URLSearchParams(search).get('client_id')
  return products.find(product => product.client === client)?.name
}

/** The product's address in the same group of hosts as the given auth host. */
export function productAddress(product: Product, authHost: string) {
  return `https://${product.label}.${authHost.replace(/^auth\./, '')}/`
}
