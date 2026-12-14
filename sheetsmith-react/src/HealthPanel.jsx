import { useEffect, useState } from 'react';
import { getHealth } from './chatApi';

/**
 * What looks wrong in the sheet, before anything was asked. A finding with an instruction can be
 * added to the improve box; one without needs a person to decide what is right.
 */
export default function HealthPanel({ sessionId, revision, onFix }) {
  const [findings, setFindings] = useState([]);

  useEffect(() => {
    let current = true;
    setFindings([]);
    if (!sessionId) return undefined;
    // A hint, not a step: if it cannot be had, the screen works as it did without it.
    getHealth(sessionId)
      .then(result => { if (current) setFindings(Array.isArray(result) ? result : []); })
      .catch(() => {});
    return () => { current = false; };
  }, [sessionId, revision]);

  if (findings.length === 0) return null;

  return (
    <section aria-label="Sheet health" style={{ padding: '10px 18px', borderTop: '1px solid var(--border)' }}>
      <div style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--text-dim)', marginBottom: 6 }}>
        {findings.length === 1 ? '1 thing looks off' : `${findings.length} things look off`}
      </div>
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxHeight: 180, overflowY: 'auto' }}>
        {findings.map(f => (
          <li key={`${f.sheet}|${f.column}|${f.problem}`} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '3px 0', fontSize: 13 }}>
            <span style={{ minWidth: 0 }}>
              {f.problem} — {f.sheet}{f.column ? `, column ${f.column}` : ''} ({f.count})
            </span>
            {f.instruction && (
              <button
                type="button"
                onClick={() => onFix(f.instruction)}
                style={{ marginLeft: 'auto', flexShrink: 0, height: 26, padding: '0 10px', borderRadius: 7, border: '1px solid var(--border-strong)', background: 'transparent', color: 'var(--text-dim)', fontFamily: 'inherit', fontSize: 12, cursor: 'pointer' }}
              >
                Fix
              </button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
