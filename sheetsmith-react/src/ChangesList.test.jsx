import { render, screen } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import ChangesList from './ChangesList';
import { getDiff } from './chatApi';

vi.mock('./chatApi', () => ({ getDiff: vi.fn() }));

describe('ChangesList', () => {
  it('shows before and after, and says when only the look changed', async () => {
    getDiff.mockResolvedValue({
      changes: [
        { sheet: 'S', cell: 'A1', before: '"5"', after: '5', formatOnly: false },
        { sheet: 'S', cell: 'B1', before: '"x"', after: '"x"', formatOnly: true },
      ],
      contentChanged: 1, formatChanged: 1, sheetsAdded: [], sheetsRemoved: [],
    });
    render(<ChangesList sessionId="s1" from={0} to={1} />);

    expect(await screen.findByText(/1 with new content · 1 with new formatting only/)).toBeTruthy();
    expect(screen.getByText(/S!B1: formatting/)).toBeTruthy();
  });
});
