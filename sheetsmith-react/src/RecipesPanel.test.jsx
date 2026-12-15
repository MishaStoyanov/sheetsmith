import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import RecipesPanel from './RecipesPanel';
import SaveRecipe from './SaveRecipe';
import { listRecipes, planRecipe, saveRecipe } from './recipesApi';

vi.mock('./recipesApi', () => ({ listRecipes: vi.fn(), planRecipe: vi.fn(), deleteRecipe: vi.fn(), saveRecipe: vi.fn() }));

describe('recipes', () => {
  it('hands the plan on, and says why when a file does not fit', async () => {
    listRecipes.mockResolvedValue([{ id: 3, name: 'Monthly', steps: ['Freeze the top row'] }]);
    planRecipe.mockResolvedValueOnce({ planToken: 't', steps: [] })
      .mockRejectedValueOnce(new Error('This file has no column called "Amount".'));
    const onPlan = vi.fn();
    render(<RecipesPanel sessionId="s1" onPlan={onPlan} />);

    fireEvent.click(await screen.findByRole('button', { name: 'Apply' }));
    await waitFor(() => expect(onPlan).toHaveBeenCalledWith({ planToken: 't', steps: [] }, 'Monthly'));
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }));
    expect((await screen.findByRole('alert')).textContent).toContain('Amount');
  });

  it('saves only the steps that were not dismissed', async () => {
    saveRecipe.mockResolvedValue({});
    render(<SaveRecipe sessionId="s1" steps={[
      { index: 0, type: 'A', properties: {}, description: 'a', status: 'applied' },
      { index: 1, type: 'B', properties: {}, description: 'b', status: 'dismissed' },
    ]} />);

    fireEvent.change(screen.getByLabelText('Recipe name'), { target: { value: ' Weekly ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save as recipe' }));

    await waitFor(() => expect(saveRecipe).toHaveBeenCalledWith('s1', 'Weekly',
      [{ index: 0, type: 'A', properties: {}, description: 'a' }]));
  });
});
