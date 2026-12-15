import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import FormulasPanel from './FormulasPanel';
import { explainFormula, getFormulas } from './chatApi.js';

vi.mock('./chatApi.js', () => ({ getFormulas: vi.fn(), explainFormula: vi.fn() }));

const formula = { sheet: 'Orders', range: 'C2:C9', formula: '=A2*B2', cells: 8, reads: ['A2:A9'], usedBy: ['C11'] };

describe('FormulasPanel', () => {
  beforeEach(() => vi.clearAllMocks());

  it('is a line with a count until opened, then offers a fix and an explanation', async () => {
    getFormulas.mockResolvedValue({
      formulas: [formula], total: 1,
      findings: [{ sheet: 'Orders', range: 'C4', problem: 'Unlike the other formulas in its column', instruction: 'Make C4 like the rest' }],
    });
    explainFormula.mockResolvedValue('Quantity times price.');
    const onFix = vi.fn();
    render(<FormulasPanel sessionId="s1" revision={0} onFix={onFix} />);

    const line = await screen.findByRole('button', { name: /Formulas.*1 to check/ });
    expect(screen.queryByText('=A2*B2')).toBeNull();
    fireEvent.click(line);
    fireEvent.click(screen.getByRole('button', { name: 'Fix' }));
    expect(onFix).toHaveBeenCalledWith('Make C4 like the rest');

    fireEvent.click(screen.getByRole('button', { name: 'Explain' }));
    expect(await screen.findByText('Quantity times price.')).toBeTruthy();
    expect(explainFormula).toHaveBeenCalledWith('s1', 'Orders', 'C2');
    expect(screen.getByText('Used by C11')).toBeTruthy();
  });

  it('is not there when the sheet has no formulas', async () => {
    getFormulas.mockResolvedValue({ formulas: [], total: 0, findings: [] });
    const { container } = render(<FormulasPanel sessionId="s1" revision={0} onFix={() => {}} />);
    await Promise.resolve();
    expect(container.textContent).toBe('');
  });
});
