/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'

const css = readFileSync('src/index.css', 'utf8')
const token = (name: string) => css.match(new RegExp(`--color-${name}:\\s*(#[0-9a-f]{6});`))![1]

/** The contrast of two colors by the WCAG 2.2 formula. */
function contrast(first: string, second: string) {
  const [light, dark] = [first, second].map(color => {
    const [r, g, b] = [1, 3, 5].map(at => {
      const channel = parseInt(color.slice(at, at + 2), 16) / 255
      return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
    })
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
  }).sort((a, b) => b - a)
  return (light + 0.05) / (dark + 0.05)
}

// The values that DESIGN_SYSTEM.md documents. Text needs 4.5, boundaries and the focus outline 3.
it.each([
  ['primary', 'surface', 7.58], ['primary', 'page', 7.07], ['primary', 'primary-soft-surface', 6.63],
  ['focus', 'surface', 7.58], ['focus', 'page', 7.07],
  ['primary-dark', 'surface', 10.35], ['primary-dark', 'primary-soft-surface', 9.06],
  ['text-muted', 'page', 5.37], ['text-muted', 'primary-soft-surface', 5.04],
  ['control-border', 'surface', 4.02], ['control-border', 'primary-soft-surface', 3.51],
  ['success', 'success-bg', 6.18], ['danger', 'danger-bg', 6.00],
])('%s on %s has the documented contrast', (first, second, expected) => {
  expect(contrast(token(first), token(second))).toBeCloseTo(expected, 1)
  expect(Math.abs(contrast(token(first), token(second)) - expected)).toBeLessThan(0.01)
})
