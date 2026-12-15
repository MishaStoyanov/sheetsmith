import { useEffect, useState } from 'react';
import { getAccess, saveAccess } from './chatApi';
import Button from './components/Button.jsx';
import Checkbox from './components/Checkbox.jsx';

const MODES = [
  { id: 'FULL', label: 'Values', hint: 'What each step returns. The chat can quote cells and run queries.' },
  { id: 'TOTALS', label: 'Totals only', hint: 'Sums, averages and counts over at least five values. No single cell.' },
  { id: 'STRUCTURE', label: 'Structure only', hint: 'Sheet names, column titles, types and formulas. No values.' },
];

const key = (sheet, column) => JSON.stringify([sheet, column]);

/** The saved choice as a set of hidden sheets and columns. A sheet closed by a lost column stays closed. */
function hiddenKeys(access) {
  const keys = new Set();
  for (const sheet of access.sheets) {
    if (sheet.closed) keys.add(key(sheet.name, null));
    else sheet.columns.filter(c => c.hidden).forEach(c => keys.add(key(sheet.name, c.name)));
  }
  return keys;
}

/** What the AI may read of this document, in the chat and in Improve. */
export default function AccessPanel({ sessionId, revision }) {
  const [access, setAccess] = useState(null);
  const [open, setOpen] = useState(false);
  const [mode, setMode] = useState('FULL');
  const [hidden, setHidden] = useState(new Set());
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const show = result => {
    setAccess(result);
    setMode(result.mode);
    setHidden(hiddenKeys(result));
  };

  useEffect(() => {
    let current = true;
    if (!sessionId) return undefined;
    getAccess(sessionId)
      .then(result => { if (current) { show(result); setError(null); } })
      .catch(e => { if (current) setError(e.message); });
    return () => { current = false; };
  }, [sessionId, revision]);

  if (!sessionId || (!access && !error)) return null;

  const toggle = id => setHidden(prev => {
    const next = new Set(prev);
    if (!next.delete(id)) next.add(id);
    return next;
  });

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      const chosen = [...hidden].map(id => JSON.parse(id))
        .filter(([sheet, column]) => column === null || !hidden.has(key(sheet, null)))
        .map(([sheet, column]) => ({ sheet, column }));
      show(await saveAccess(sessionId, mode, chosen));
      setOpen(false);
    } catch (e) {
      setError(e.message);
    } finally {
      setSaving(false);
    }
  };

  const lost = access?.missing ?? [];
  const saved = access ? hiddenKeys(access).size : 0;

  return (
    <section aria-label="What the AI can read" style={{ padding: '10px 18px', borderTop: '1px solid var(--border)', fontSize: 13 }}>
      {access && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <span>
            <span style={{ color: 'var(--text-dim)' }}>The AI can read: </span>
            {MODES.find(m => m.id === access.mode).label.toLowerCase()}
            {saved > 0 && `, ${saved} hidden`}
          </span>
          <Button size="sm" style={{ marginLeft: 'auto' }} onClick={() => { show(access); setOpen(o => !o); }}>
            {open ? 'Cancel' : 'Change'}
          </Button>
        </div>
      )}

      {lost.length > 0 && (
        <div role="alert" style={{ color: 'var(--del)', marginTop: 6 }}>
          {lost.map(m => (m.column ? `“${m.column}” on ${m.sheet}` : m.sheet)).join(', ')} {lost.length === 1 ? 'was' : 'were'} hidden
          and {lost.length === 1 ? 'is' : 'are'} no longer there, so the AI is kept out of everything it could have moved to.
          Choose again what to hide.
        </div>
      )}
      {error && <div role="alert" style={{ color: 'var(--del)', marginTop: 6 }}>{error}</div>}

      {open && (
        <div style={{ marginTop: 10 }}>
          <fieldset style={{ border: 'none', margin: 0, padding: 0 }}>
            <legend style={{ padding: 0, color: 'var(--text-dim)', marginBottom: 4 }}>How much</legend>
            {MODES.map(m => (
              <label key={m.id} style={{ display: 'flex', gap: 8, padding: '3px 0', cursor: 'pointer' }}>
                <input type="radio" name="ai-access" checked={mode === m.id} onChange={() => setMode(m.id)} />
                <span>{m.label} <span style={{ color: 'var(--text-dim)' }}>— {m.hint}</span></span>
              </label>
            ))}
          </fieldset>

          <div style={{ color: 'var(--text-dim)', margin: '10px 0 4px' }}>Hide from the AI, whatever is chosen above</div>
          <div style={{ position: 'relative', maxHeight: 220, overflowY: 'auto' }}>
            {access.sheets.map(sheet => {
              const whole = hidden.has(key(sheet.name, null));
              const titles = [...new Set(sheet.columns.map(c => c.name))];
              return (
                <div key={sheet.name} style={{ padding: '4px 0' }}>
                  <Checkbox checked={whole} onChange={() => toggle(key(sheet.name, null))} label={`All of ${sheet.name}`} />
                  {!whole && (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px 16px', padding: '4px 0 0 24px' }}>
                      {titles.map(title => (
                        <Checkbox key={title} checked={hidden.has(key(sheet.name, title))} onChange={() => toggle(key(sheet.name, title))} label={title} />
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 10 }}>
            <Button variant="primary" size="sm" onClick={save} disabled={saving}>{saving ? 'Saving…' : 'Save'}</Button>
            <span style={{ color: 'var(--text-dim)', fontSize: 12 }}>The AI also forgets the chat so far, since earlier answers may hold these values.</span>
          </div>
        </div>
      )}
    </section>
  );
}
