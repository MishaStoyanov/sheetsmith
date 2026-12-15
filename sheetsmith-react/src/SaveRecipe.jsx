import { useState } from 'react';
import { saveRecipe } from './recipesApi';

/** Keeps the steps being reviewed, without the dismissed ones, to run again on another file. */
export default function SaveRecipe({ sessionId, steps }) {
  const [name, setName] = useState('');
  const [message, setMessage] = useState(null);
  const kept = steps.filter(s => s.status !== 'dismissed');

  const save = async event => {
    event.preventDefault();
    setMessage(null);
    try {
      await saveRecipe(sessionId, name.trim(),
        kept.map(({ index, type, properties, description }) => ({ index, type, properties, description })));
      setName('');
      setMessage('Saved. It is offered the next time you open a file.');
    } catch (e) {
      setMessage(e.message);
    }
  };

  return (
    <form onSubmit={save} style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 8, margin: '14px 0' }}>
      <input
        aria-label="Recipe name"
        placeholder="Name this plan to reuse it"
        value={name}
        maxLength={120}
        onChange={e => setName(e.target.value)}
        style={{ flex: '1 1 220px', height: 32, padding: '0 10px', borderRadius: 8, border: '1px solid var(--border-strong)', background: 'transparent', color: 'var(--text)', fontFamily: 'inherit', fontSize: 13 }}
      />
      <button type="submit" disabled={!name.trim() || kept.length === 0}
        style={{ height: 32, padding: '0 14px', borderRadius: 8, border: '1px solid var(--border-strong)', background: 'transparent', color: 'var(--text-dim)', fontFamily: 'inherit', fontSize: 13, cursor: 'pointer' }}>
        Save as recipe
      </button>
      {message && <span role="status" style={{ fontSize: 12.5, color: 'var(--text-dim)' }}>{message}</span>}
    </form>
  );
}
