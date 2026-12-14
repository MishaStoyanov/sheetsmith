import { render, screen, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import HealthPanel from './HealthPanel';
import { getHealth } from './chatApi';

vi.mock('./chatApi', () => ({ getHealth: vi.fn() }));

describe('HealthPanel', () => {
  it('offers a fix only where there is an instruction', async () => {
    getHealth.mockResolvedValue([
      { sheet: 'Orders', column: 'E', problem: 'Numbers stored as text', count: 8, instruction: 'Convert E' },
      { sheet: 'Orders', column: 'F', problem: 'Formula errors', count: 1, instruction: null },
    ]);
    const onFix = vi.fn();
    render(<HealthPanel sessionId="s1" revision={0} onFix={onFix} />);

    expect(await screen.findByText(/2 things look off/)).toBeTruthy();
    expect(screen.getAllByRole('button')).toHaveLength(1);
    fireEvent.click(screen.getByRole('button', { name: 'Fix' }));
    expect(onFix).toHaveBeenCalledWith('Convert E');
  });

  it('stays out of the way when the check cannot be had', () => {
    getHealth.mockRejectedValue(new Error('nope'));
    const { container } = render(<HealthPanel sessionId="s1" revision={0} onFix={() => {}} />);
    expect(container.textContent).toBe('');
  });
});
