import { useEffect, useState } from 'react';
import { deleteRecipe, listRecipes, planRecipe } from './recipesApi';

const button = { height: 26, padding: '0 10px', borderRadius: 7, border: '1px solid var(--border-strong)', background: 'transparent', color: 'var(--text-dim)', fontFamily: 'inherit', fontSize: 12, cursor: 'pointer', flexShrink: 0 };

/**
 * Saved plans, offered for the file that is open. Applying one asks no model: it comes back as a
 * plan to review, or says why this file does not fit it.
 */
export default function RecipesPanel({ sessionId, onPlan }) {
  const [recipes, setRecipes] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    let current = true;
    if (!sessionId) return undefined;
    listRecipes()
      .then(result => { if (current) setRecipes(Array.isArray(result) ? result : []); })
      .catch(() => {});
    return () => { current = false; };
  }, [sessionId]);

  if (!sessionId || recipes.length === 0) return null;

  const run = async action => {
    setError(null);
    try {
      await action();
    } catch (e) {
      setError(e.message);
    }
  };

  return (
    <section aria-label="Recipes" style={{ padding: '10px 18px', borderTop: '1px solid var(--border)' }}>
      <div style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--text-dim)', marginBottom: 6 }}>Recipes</div>
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxHeight: 160, overflowY: 'auto' }}>
        {recipes.map(recipe => (
          <li key={recipe.id} style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '3px 0', fontSize: 13 }}>
            <span title={recipe.steps.join('\n')} style={{ minWidth: 0, marginRight: 'auto' }}>
              {recipe.name} ({recipe.steps.length === 1 ? '1 step' : `${recipe.steps.length} steps`})
            </span>
            <button type="button" style={button} onClick={() => run(async () => onPlan(await planRecipe(recipe.id, sessionId), recipe.name))}>
              Apply
            </button>
            <button type="button" style={button} aria-label={`Delete ${recipe.name}`} onClick={() => run(async () => {
              await deleteRecipe(recipe.id);
              setRecipes(all => all.filter(r => r.id !== recipe.id));
            })}>
              Delete
            </button>
          </li>
        ))}
      </ul>
      {error && <div role="alert" style={{ fontSize: 12.5, color: 'var(--del)', marginTop: 6 }}>{error}</div>}
    </section>
  );
}
