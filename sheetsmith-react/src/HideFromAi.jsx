import { useState } from 'react';
import Button from './components/Button.jsx';
import Checkbox from './components/Checkbox.jsx';

const key = (sheet, column) => JSON.stringify([sheet, column]);

/** The saved choice. A sheet closed because its column was lost starts out hidden whole. */
function hiddenKeys(access) {
  const keys = new Set();
  for (const sheet of access.sheets) {
    if (sheet.closed) keys.add(key(sheet.name, null));
    else sheet.columns.filter(c => c.hidden).forEach(c => keys.add(key(sheet.name, c.name)));
  }
  return keys;
}

/** Columns and sheets of this document the AI must not read. One line until it is opened. */
export default function HideFromAi({ access, onHide, style }) {
  const [open, setOpen] = useState(false);
  const lost = access?.missing ?? [];
  if (!access) return null;

  const count = hiddenKeys(access).size;
  // A hidden column that was renamed needs a decision, so this is the one time it opens by itself.
  const shown = open || lost.length > 0;

  return (
    <section aria-label="Hide from AI" style={{ fontSize: 13, ...style }}>
      <button
        type="button"
        aria-expanded={shown}
        onClick={() => setOpen(o => !o)}
        style={{ display: 'flex', alignItems: 'center', gap: 6, padding: 0, border: 'none', background: 'transparent', color: count ? 'var(--accent-text)' : 'var(--text-dim)', fontFamily: 'inherit', fontSize: 12.5, fontWeight: 500, cursor: 'pointer' }}
      >
        <span aria-hidden="true" style={{ fontSize: 11, width: 10, color: 'var(--text-dim)' }}>{shown ? '▾' : '▸'}</span>
        Hide from AI{count > 0 && ` · ${count}`}
      </button>
      {shown && (
        // Keyed by what is saved, so the boxes start again from it whenever it changes.
        <Choice key={JSON.stringify(access)} access={access} lost={lost} onHide={onHide} onDone={() => setOpen(false)} />
      )}
    </section>
  );
}

function Choice({ access, lost, onHide, onDone }) {
  const [saved] = useState(() => hiddenKeys(access));
  const [hidden, setHidden] = useState(saved);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const changed = lost.length > 0 || saved.size !== hidden.size || [...hidden].some(id => !saved.has(id));

  const toggle = id => setHidden(prev => {
    const next = new Set(prev);
    if (!next.delete(id)) next.add(id);
    return next;
  });

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      await onHide([...hidden].map(id => JSON.parse(id))
        .filter(([sheet, column]) => column === null || !hidden.has(key(sheet, null)))
        .map(([sheet, column]) => ({ sheet, column })));
      onDone();
    } catch (e) {
      setError(e.message);
      setSaving(false);
    }
  };

  return (
    <div style={{ marginTop: 8 }}>
      {lost.length > 0 && (
        <div role="alert" style={{ color: 'var(--warn)', marginBottom: 6 }}>
          {lost.map(m => (m.column ? `“${m.column}”` : m.sheet)).join(', ')} was hidden and is gone or renamed. Choose again.
        </div>
      )}
      <div style={{ position: 'relative', maxHeight: 200, overflowY: 'auto' }}>
        {access.sheets.map(sheet => {
          const whole = hidden.has(key(sheet.name, null));
          const titles = [...new Set(sheet.columns.map(c => c.name))];
          return (
            <div key={sheet.name} style={{ display: 'flex', flexWrap: 'wrap', gap: '6px 16px', padding: '4px 0' }}>
              <Checkbox checked={whole} onChange={() => toggle(key(sheet.name, null))} label={<b>{`All of ${sheet.name}`}</b>} />
              {!whole && titles.map(title => (
                <Checkbox key={title} checked={hidden.has(key(sheet.name, title))} onChange={() => toggle(key(sheet.name, title))} label={title} />
              ))}
            </div>
          );
        })}
      </div>
      {error && <div role="alert" style={{ color: 'var(--del)', marginTop: 6 }}>{error}</div>}
      {changed && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 8 }}>
          <Button variant="primary" size="sm" onClick={save} disabled={saving}>{saving ? 'Saving…' : 'Save'}</Button>
          <span style={{ color: 'var(--text-faint)', fontSize: 12 }}>The AI will forget this chat so far.</span>
        </div>
      )}
    </div>
  );
}
