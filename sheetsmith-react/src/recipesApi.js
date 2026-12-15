import { authFetch } from './authApi.js';
// Same-origin by design, as in api.js.
const BASE = '';

async function readErrorMessage(res, fallback) {
  try {
    const body = await res.json();
    return body.message || fallback;
  } catch {
    return fallback;
  }
}

async function call(path, options, failed) {
  const res = await authFetch(`${BASE}/api/recipes${path}`, options);
  if (!res.ok) throw new Error(await readErrorMessage(res, `${failed}: ${res.status}`));
  return res.status === 204 ? null : res.json();
}

const json = body => ({
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

export const listRecipes = () => call('', undefined, 'Could not load recipes');
export const saveRecipe = (sessionId, name, steps) => call('', json({ sessionId, name, steps }), 'Could not save the recipe');
export const planRecipe = (id, sessionId) => call(`/${id}/plan`, json({ sessionId }), 'Could not apply the recipe');
export const deleteRecipe = id => call(`/${id}`, { method: 'DELETE' }, 'Could not delete the recipe');
