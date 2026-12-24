import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import '@/i18n'
import { HiddenItems } from '@/components/hidden-items'
import { Arrange } from './controls'

const items = [{ id: 'A', label: 'Alpha', fixed: true }, { id: 'B', label: 'Beta' }, { id: 'C', label: 'Gamma' }]

it('hides and shows items, which stay in the list', async () => {
  const onHidden = vi.fn()
  const { rerender } = render(<Arrange label="Items" items={items} hidden={[]} onOrder={() => {}} onHidden={onHidden} />)
  expect(screen.getByRole('switch', { name: 'Show Alpha' })).toBeDisabled()
  await userEvent.click(screen.getByRole('switch', { name: 'Show Beta' }))
  expect(onHidden).toHaveBeenLastCalledWith(['B'])

  rerender(<Arrange label="Items" items={items} hidden={['B']} onOrder={() => {}} onHidden={onHidden} />)
  expect(screen.getByText('Beta')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('switch', { name: 'Show Beta' }))
  expect(onHidden).toHaveBeenLastCalledWith([])
})

it('keeps the last visible item', () => {
  render(<Arrange label="Items" items={items.slice(1)} hidden={['B']} onHidden={() => {}} />)
  expect(screen.getByRole('switch', { name: 'Show Gamma' })).toBeDisabled()
  expect(screen.getByRole('switch', { name: 'Show Beta' })).toBeEnabled()
})

it('names what a page hides and offers to show it', async () => {
  const onToggle = vi.fn()
  render(<HiddenItems labels={['Metadata', 'Summary']} revealed={false} onToggle={onToggle} />)
  await userEvent.click(screen.getByRole('button', { name: 'Show hidden: Metadata, Summary' }))
  expect(onToggle).toHaveBeenCalled()
})
