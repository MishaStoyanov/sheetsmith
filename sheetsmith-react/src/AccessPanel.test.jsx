import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import AccessPanel from './AccessPanel';
import { getAccess, saveAccess } from './chatApi';

vi.mock('./chatApi', () => ({ getAccess: vi.fn(), saveAccess: vi.fn() }));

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

describe('AccessPanel', () => {
  beforeEach(() => vi.clearAllMocks());

  it('saves the mode, a hidden column and a hidden sheet', async () => {
    getAccess.mockResolvedValue(access());
    saveAccess.mockResolvedValue(access({
      mode: 'TOTALS',
      sheets: [{ name: 'Staff', closed: false, columns: [column('Name'), column('Salary', true)] }, { name: 'Rates', closed: true, columns: [column('Day', true)] }],
    }));
    render(<AccessPanel sessionId="s1" revision={0} />);

    fireEvent.click(await screen.findByRole('button', { name: 'Change' }));
    fireEvent.click(screen.getByLabelText(/Totals only/));
    fireEvent.click(screen.getByLabelText('Salary'));
    fireEvent.click(screen.getByLabelText('Day'));
    fireEvent.click(screen.getByLabelText('All of Rates'));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));

    // The column under a hidden sheet is covered by the sheet and not sent twice.
    await waitFor(() => expect(saveAccess).toHaveBeenCalledWith('s1', 'TOTALS', [
      { sheet: 'Staff', column: 'Salary' }, { sheet: 'Rates', column: null },
    ]));
    expect(await screen.findByText(/totals only, 2 hidden/)).toBeTruthy();
  });

  it('says so when a hidden column is gone, and keeps its sheet closed until told otherwise', async () => {
    getAccess.mockResolvedValue(access({
      missing: [{ sheet: 'Staff', column: 'Pay' }],
      sheets: [{ name: 'Staff', closed: true, columns: [column('Name', true)] }],
    }));
    render(<AccessPanel sessionId="s1" revision={1} />);

    expect((await screen.findByRole('alert')).textContent).toContain('“Pay” on Staff');
    fireEvent.click(screen.getByRole('button', { name: 'Change' }));
    expect(screen.getByLabelText('All of Staff').checked).toBe(true);
  });

  it('keeps the form open with the reason when saving fails', async () => {
    getAccess.mockResolvedValue(access());
    saveAccess.mockRejectedValue(new Error('Not in this document'));
    render(<AccessPanel sessionId="s1" revision={0} />);

    fireEvent.click(await screen.findByRole('button', { name: 'Change' }));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect((await screen.findByRole('alert')).textContent).toBe('Not in this document');
    expect(screen.getByRole('button', { name: 'Save' })).toBeTruthy();
  });
});
