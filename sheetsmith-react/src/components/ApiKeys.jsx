import { useEffect, useState } from 'react';
import Tooltip from './Tooltip.jsx';
import { authFetch } from '../authApi.js';

async function request(path, init, failure) {
  const res = await authFetch(`/api/keys${path}`, init);
  if (!res.ok) {
    const body = await res.json().catch(() => null);
    throw new Error(body?.message || failure);
  }
  return res.status === 204 ? null : res.json();
}

const button = {
  height: 34, padding: '0 14px', borderRadius: 8, border: '1px solid var(--border-strong)',
  background: 'transparent', color: 'var(--text-dim)', fontFamily: 'inherit', fontSize: 12.5,
  fontWeight: 500, cursor: 'pointer', flexShrink: 0,
};

/** Keys for programs. The key itself is in one answer only, so it stays on screen until dismissed. */
export default function ApiKeys() {
  const [keys, setKeys] = useState(null);
  const [name, setName] = useState('');
  const [fresh, setFresh] = useState(null);
  const [copied, setCopied] = useState(false);
  const [doomed, setDoomed] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    request('', {}, 'Could not load the keys').then(setKeys).catch(e => setError(e.message));
  }, []);

  const run = async (work) => {
    setError(null);
    try {
      await work();
    } catch (e) {
      setError(e.message);
    }
  };

  const create = () => run(async () => {
    const made = await request('', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: name.trim() }),
    }, 'Could not create the key');
    setFresh(made.key);
    setCopied(false);
    setName('');
    setKeys(await request('', {}, 'Could not load the keys'));
  });

  const remove = (id) => run(async () => {
    await request(`/${id}`, { method: 'DELETE' }, 'Could not delete the key');
    setDoomed(null);
    setKeys(list => list.filter(k => k.id !== id));
  });

  const copy = () => run(async () => {
    await navigator.clipboard.writeText(fresh);
    setCopied(true);
  });

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      <Tooltip text="For MCP clients, n8n and scripts. A key opens your documents, recipes and comparisons, and nothing of the settings or accounts.">
        <span style={{ fontSize: 13, color: 'var(--text-dim)' }}>Keys for programs ⓘ</span>
      </Tooltip>

      {fresh && (
        <div style={{ padding: '10px 12px', borderRadius: 10, border: '1px solid var(--accent)', background: 'var(--accent-soft)' }}>
          <div style={{ fontSize: 12, color: 'var(--accent-text)', marginBottom: 6 }}>Copy it now, it is not shown again</div>
          <code style={{ display: 'block', fontSize: 12, wordBreak: 'break-all', userSelect: 'all', marginBottom: 8 }}>{fresh}</code>
          <div style={{ display: 'flex', gap: 8 }}>
            <button style={button} onClick={copy}>{copied ? 'Copied' : 'Copy'}</button>
            <button style={button} onClick={() => setFresh(null)}>Done</button>
          </div>
        </div>
      )}

      {keys?.map(k => (
        <div key={k.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 10px 8px 12px', borderRadius: 10, border: '1px solid var(--border)', background: 'var(--surface-2)' }}>
          <div style={{ minWidth: 0, flex: 1 }}>
            <div style={{ fontSize: 13, fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{k.name}</div>
            <div style={{ fontSize: 11.5, color: 'var(--text-faint)' }}>
              <code>{k.prefix}…</code> · {k.lastUsedAt ? `used ${k.lastUsedAt.slice(0, 10)}` : 'never used'}
            </div>
          </div>
          {doomed === k.id
            ? <button style={{ ...button, color: 'var(--warn)' }} onClick={() => remove(k.id)}>Stop this key?</button>
            : <button style={button} onClick={() => setDoomed(k.id)}>Delete</button>}
        </div>
      ))}

      <form onSubmit={e => { e.preventDefault(); if (name.trim()) create(); }} style={{ display: 'flex', gap: 8 }}>
        <input
          value={name}
          onChange={e => setName(e.target.value)}
          aria-label="Name of the new key"
          placeholder="Claude Desktop"
          maxLength={100}
          style={{ flex: 1, minWidth: 0, height: 34, padding: '0 10px', borderRadius: 8, border: '1px solid var(--border-strong)', background: 'var(--surface-2)', color: 'inherit', fontFamily: 'inherit', fontSize: 13 }}
        />
        <button type="submit" style={button} disabled={!name.trim()}>Create key</button>
      </form>

      {error && <div role="alert" style={{ fontSize: 12, color: 'var(--warn)' }}>{error}</div>}
    </div>
  );
}
