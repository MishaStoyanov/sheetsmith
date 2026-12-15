import { authFetch } from './authApi.js';

async function failure(res, fallback) {
  const body = await res.json().catch(() => ({}));
  return new Error(body.message || `${fallback}: ${res.status}`);
}

const post = body => ({ method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });

// → { leftSheets, rightSheets: [{ name, columns: [{ letter, name }] }], left, right: { sheet, keys, amount } | null }
export async function suggestMatch(left, right) {
  const res = await authFetch(`/api/reconcile/suggest?left=${encodeURIComponent(left)}&right=${encodeURIComponent(right)}`);
  if (!res.ok) throw await failure(res, 'Could not read the files');
  return res.json();
}

// → { entries, counts, leftTotal, rightTotal, leftWithoutKey, rightWithoutKey }
export async function compareFiles(request) {
  const res = await authFetch('/api/reconcile', post(request));
  if (!res.ok) throw await failure(res, 'Could not compare');
  return res.json();
}

export async function downloadComparison(request) {
  const res = await authFetch('/api/reconcile/report', post(request));
  if (!res.ok) throw await failure(res, 'Could not write the report');
  return res.blob();
}
