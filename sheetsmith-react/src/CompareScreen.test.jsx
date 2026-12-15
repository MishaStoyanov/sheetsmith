import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('./chatApi.js', () => ({ createChatSession: vi.fn(), getChatSession: vi.fn() }));
vi.mock('./reconcileApi.js', () => ({ suggestMatch: vi.fn(), compareFiles: vi.fn(), downloadComparison: vi.fn() }));

import CompareScreen from './CompareScreen.jsx';
import { createChatSession, getChatSession } from './chatApi.js';
import { compareFiles, suggestMatch } from './reconcileApi.js';

const sheet = (name, ...titles) => ({ name, columns: titles.map((title, i) => ({ letter: 'ABC'[i], name: title })) });
const found = {
  leftSheets: [sheet('Orders', 'ID', 'Total')],
  rightSheets: [sheet('Bank', 'Ref', 'Paid')],
  left: { sheet: 'Orders', keys: ['A'], amount: 'B' },
  right: { sheet: 'Bank', keys: ['A'], amount: 'B' },
};
const answer = {
  entries: [
    { status: 'DIFFERENT', key: '103', leftRows: [4], rightRows: [5], leftAmount: 300, rightAmount: 290, difference: 10, unreadable: false },
    { status: 'ONLY_RIGHT', key: '999', leftRows: [], rightRows: [6], leftAmount: null, rightAmount: 7, difference: null, unreadable: false },
  ],
  counts: { DIFFERENT: 1, ONLY_LEFT: 0, ONLY_RIGHT: 1, MATCHED: 250 },
  leftTotal: 1000, rightTotal: 997, leftWithoutKey: 1, rightWithoutKey: 0,
};

beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  suggestMatch.mockResolvedValue(found);
  compareFiles.mockResolvedValue(answer);
});

describe('CompareScreen', () => {
  it('compares as soon as both files are there, and again when the choice changes', async () => {
    createChatSession.mockResolvedValueOnce({ sessionId: 'a', filename: 'orders.xlsx' })
      .mockResolvedValueOnce({ sessionId: 'b', filename: 'bank.xlsx' });
    render(<CompareScreen />);
    for (const label of ['First file', 'Second file']) {
      fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), { target: { files: [new File(['x'], 'x.xlsx')] } });
      await waitFor(() => expect(sessionStorage.length).toBe(label === 'First file' ? 1 : 2));
    }

    expect(await screen.findByText('103')).toBeTruthy();
    expect(compareFiles).toHaveBeenCalledWith(expect.objectContaining({ left: { sessionId: 'a', sheet: 'Orders', keys: ['A'], amount: 'B' }, tolerance: null }));
    expect(screen.getByText('1 row without a key left out')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: /Only in the second/ }));
    expect(screen.getByText('999')).toBeTruthy();
    expect(screen.queryByText('103')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: /Matched/ }));
    expect(screen.getByText('250 more in the report.')).toBeTruthy();

    fireEvent.change(screen.getByLabelText('Tolerance'), { target: { value: '0,5' } });
    await waitFor(() => expect(compareFiles).toHaveBeenLastCalledWith(expect.objectContaining({ tolerance: 0.5 })));
  });

  it('asks for a column when nothing in the files matches, and starts with the open document', async () => {
    sessionStorage.setItem('ss-open-document', 'a');
    sessionStorage.setItem('ss-open-document:right', 'b');
    getChatSession.mockImplementation(async id => ({ sessionId: id, filename: `${id}.xlsx` }));
    suggestMatch.mockResolvedValue({ ...found, left: null, right: null });
    render(<CompareScreen />);

    const left = await screen.findByLabelText('Match by 1, left file');
    expect(left.value).toBe('');
    fireEvent.change(left, { target: { value: 'A' } });
    expect(compareFiles).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Match by 1, right file'), { target: { value: 'A' } });
    await waitFor(() => expect(compareFiles).toHaveBeenCalledTimes(1));
  });
});
