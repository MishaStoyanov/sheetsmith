import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import HideFromAi from './HideFromAi';

const column = (name, hidden = false) => ({ name, letter: 'A', hidden });
const access = (over = {}) => ({
  mode: 'FULL',
  missing: [],
  sheets: [
    { name: 'Staff', closed: false, columns: [column('Name'), column('Salary')] },
    { name: 'Rates', closed: false, columns: [column('Day')] },
  ],
  ...over,
});

describe('HideFromAi', () => {
  it('is one line until opened, then saves a column and a sheet', async () => {
    const onHide = vi.fn().mockResolvedValue();
    render(<HideFromAi access={access()} onHide={onHide} />);
    expect(screen.queryByRole('checkbox')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: /Hide from AI/ }));
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
    fireEvent.click(screen.getByLabelText('Salary'));
    fireEvent.click(screen.getByLabelText('Day'));
    fireEvent.click(screen.getByLabelText('All of Rates'));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));

    // The column under a hidden sheet is covered by the sheet and not sent twice.
    expect(onHide).toHaveBeenCalledWith([{ sheet: 'Staff', column: 'Salary' }, { sheet: 'Rates', column: null }]);
    await waitFor(() => expect(screen.queryByRole('checkbox')).toBeNull());
  });

  it('counts what is hidden', () => {
    render(<HideFromAi access={access({ sheets: [{ name: 'Staff', closed: false, columns: [column('Name', true), column('Salary', true)] }] })} />);
    expect(screen.getByRole('button').textContent).toContain('Hide from AI · 2');
  });

  it('opens by itself when a hidden column is gone, with its sheet still hidden', () => {
    render(<HideFromAi access={access({
      missing: [{ sheet: 'Staff', column: 'Pay' }],
      sheets: [{ name: 'Staff', closed: true, columns: [column('Name', true)] }],
    })} />);
    expect(screen.getByRole('alert').textContent).toContain('“Pay”');
    expect(screen.getByLabelText('All of Staff').checked).toBe(true);
  });

  it('points out personal data, and shows what the instance already keeps back', async () => {
    const onHide = vi.fn().mockResolvedValue();
    render(<HideFromAi onHide={onHide} access={access({ sheets: [{ name: 'Staff', closed: false, columns: [
      column('Name'),
      { ...column('Mail'), personal: 'EMAIL', locked: true },
      { ...column('Phone'), personal: 'PHONE', locked: false },
    ] }] })} />);
    expect(screen.getByRole('button').textContent).toContain('1');
    fireEvent.click(screen.getByRole('button', { name: /Hide from AI/ }));

    expect(screen.getByLabelText('Mail').checked).toBe(true);
    expect(screen.getByLabelText('Mail').disabled).toBe(true);
    fireEvent.click(screen.getByRole('button', { name: 'Select personal data (1)' }));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    // What the instance hides by itself is not saved as the person's own choice.
    expect(onHide).toHaveBeenCalledWith([{ sheet: 'Staff', column: 'Phone' }]);
  });

  it('stays open with the reason when saving fails', async () => {
    render(<HideFromAi access={access()} onHide={vi.fn().mockRejectedValue(new Error('Not in this document'))} />);
    fireEvent.click(screen.getByRole('button', { name: /Hide from AI/ }));
    fireEvent.click(screen.getByLabelText('Salary'));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect((await screen.findByRole('alert')).textContent).toBe('Not in this document');
  });
});
