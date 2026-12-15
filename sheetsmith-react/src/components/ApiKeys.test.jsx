import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

vi.mock('../authApi.js', () => ({ authFetch: vi.fn() }));

import { authFetch } from '../authApi.js';
import ApiKeys from './ApiKeys.jsx';

const answer = (body, status = 200) => ({ ok: status < 400, status, json: async () => body });
const stored = { id: 7, name: 'n8n', prefix: 'ssk_abcde', lastUsedAt: null };

beforeEach(() => vi.clearAllMocks());

describe('ApiKeys', () => {
  it('shows a new key once, until it is dismissed', async () => {
    authFetch
      .mockResolvedValueOnce(answer([]))
      .mockResolvedValueOnce(answer({ ...stored, key: 'ssk_abcdefull' }))
      .mockResolvedValueOnce(answer([stored]));
    render(<ApiKeys />);

    await userEvent.type(screen.getByLabelText('Name of the new key'), 'n8n');
    await userEvent.click(screen.getByRole('button', { name: 'Create key' }));

    expect(await screen.findByText('ssk_abcdefull')).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: 'Done' }));
    expect(screen.queryByText('ssk_abcdefull')).toBeNull();
  });

  it('asks before a key is deleted', async () => {
    authFetch.mockResolvedValueOnce(answer([stored])).mockResolvedValueOnce(answer(null, 204));
    render(<ApiKeys />);

    await userEvent.click(await screen.findByRole('button', { name: 'Delete' }));
    expect(authFetch).toHaveBeenCalledTimes(1);
    await userEvent.click(screen.getByRole('button', { name: 'Stop this key?' }));
    expect(authFetch).toHaveBeenLastCalledWith('/api/keys/7', { method: 'DELETE' });
    expect(screen.queryByText('n8n')).toBeNull();
  });
});
