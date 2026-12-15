import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import RunFailures from './RunFailures';

describe('RunFailures', () => {
  it('names the steps that did not run and why', () => {
    render(<RunFailures actions={[
      { description: 'Freeze the top row', success: true },
      { description: 'Rewrite B2:B3', success: false, errorMessage: 'Unknown operation' },
    ]} />);

    expect(screen.getByRole('alert').textContent).toContain('1 of 2 steps did not run');
    expect(screen.getByText('Rewrite B2:B3: Unknown operation')).toBeTruthy();
  });

  it('stays quiet when every step ran', () => {
    const { container } = render(<RunFailures actions={[{ description: 'x', success: true }]} />);
    expect(container.firstChild).toBeNull();
  });
});
