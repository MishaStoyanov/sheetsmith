import { useEffect, useState } from 'react';
import { getDiff } from './chatApi';

const shown = value => (value === '' ? 'empty' : value);

/** What a run actually changed, next to what its plan said it would. */
export default function ChangesList({ sessionId, from, to }) {
  const [diff, setDiff] = useState(null);

  useEffect(() => {
    let current = true;
    setDiff(null);
    if (!sessionId || from < 0) return undefined;
    getDiff(sessionId, from, to)
      .then(result => { if (current) setDiff(result); })
      .catch(() => {});
    return () => { current = false; };
  }, [sessionId, from, to]);

  if (!diff?.changes) return null;
  const { changes, contentChanged, formatChanged, sheetsAdded, sheetsRemoved } = diff;
  const summary = [
    `${contentChanged} with new content`,
    `${formatChanged} with new formatting only`,
    sheetsAdded.length && `added sheets: ${sheetsAdded.join(', ')}`,
    sheetsRemoved.length && `removed sheets: ${sheetsRemoved.join(', ')}`,
  ].filter(Boolean).join(' · ');

  return (
    <details style={{ margin: '12px 0', fontSize: 13 }}>
      <summary style={{ cursor: 'pointer', color: 'var(--text-dim)' }}>What changed: {summary}</summary>
      <ul style={{ listStyle: 'none', margin: '8px 0 0', padding: 0, maxHeight: 260, overflowY: 'auto', fontFamily: 'monospace', fontSize: 12 }}>
        {changes.map(c => (
          <li key={`${c.sheet}!${c.cell}`} style={{ padding: '2px 0' }}>
            {c.sheet}!{c.cell}: {c.formatOnly ? 'formatting' : <><del>{shown(c.before)}</del> → {shown(c.after)}</>}
          </li>
        ))}
      </ul>
      {contentChanged + formatChanged > changes.length && (
        <div style={{ color: 'var(--text-faint)' }}>Showing the first {changes.length}.</div>
      )}
    </details>
  );
}
