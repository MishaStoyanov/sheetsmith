import { useEffect, useState } from 'react';
import { explainFormula, getFormulas } from './chatApi.js';
import Button from './components/Button.jsx';
import Fold from './components/Fold.jsx';

const mono = "'JetBrains Mono', monospace";

/** The sheet's formulas: what looks wrong first, then each one with what it reads and what reads it. */
export default function FormulasPanel({ sessionId, revision, onFix }) {
  const [audit, setAudit] = useState(null);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    let current = true;
    if (!sessionId) return undefined;
    getFormulas(sessionId)
      .then(result => { if (current) setAudit(result); })
      .catch(() => {});
    return () => { current = false; };
  }, [sessionId, revision]);

  if (!audit || audit.total === 0) return null;
  const wrong = audit.findings.length;

  return (
    <Fold
      label="Formulas"
      note={wrong > 0 ? `${wrong} to check` : String(audit.total)}
      noteTone={wrong > 0 ? 'var(--warn)' : 'var(--text-faint)'}
      open={open}
      onToggle={() => setOpen(o => !o)}
      style={{ padding: '10px 18px', borderTop: '1px solid var(--border)' }}
    >
      <div style={{ maxHeight: 320, overflowY: 'auto', marginTop: 8 }}>
        {audit.findings.map(f => (
          <div key={`${f.sheet}|${f.range}|${f.problem}`} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '3px 0' }}>
            <span style={{ minWidth: 0 }}>
              <Place sheet={f.sheet} range={f.range} /> {f.problem}
            </span>
            {f.instruction && <Button size="sm" style={{ marginLeft: 'auto', flexShrink: 0, height: 26 }} onClick={() => onFix(f.instruction)}>Fix</Button>}
          </div>
        ))}
        {audit.formulas.map(f => <Formula key={`${f.sheet}|${f.range}`} sessionId={sessionId} formula={f} />)}
        {audit.total > audit.formulas.length && (
          <div style={{ padding: '6px 0', color: 'var(--text-faint)', fontSize: 12 }}>{audit.total - audit.formulas.length} more not shown.</div>
        )}
      </div>
    </Fold>
  );
}

function Place({ sheet, range }) {
  return <span style={{ fontFamily: mono, fontSize: 12, color: 'var(--accent-text)' }}>{sheet}!{range}</span>;
}

function Formula({ sessionId, formula }) {
  const [text, setText] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const explain = async () => {
    setBusy(true);
    setError(null);
    try {
      setText(await explainFormula(sessionId, formula.sheet, formula.range.split(':')[0]));
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ padding: '8px 0', borderTop: '1px solid var(--border)' }}>
      <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10 }}>
        <div style={{ minWidth: 0 }}>
          <Place sheet={formula.sheet} range={formula.range} />
          <div style={{ fontFamily: mono, fontSize: 12, overflowWrap: 'anywhere' }}>{formula.formula}</div>
        </div>
        {!text && <Button size="sm" style={{ marginLeft: 'auto', flexShrink: 0, height: 26 }} disabled={busy} onClick={explain}>{busy ? 'Reading…' : 'Explain'}</Button>}
      </div>
      <Links label="Reads" places={formula.reads} />
      <Links label="Used by" places={formula.usedBy} />
      {text && <p style={{ margin: '6px 0 0', lineHeight: 1.5 }}>{text}</p>}
      {error && <div role="alert" style={{ color: 'var(--del)', marginTop: 4 }}>{error}</div>}
    </div>
  );
}

function Links({ label, places }) {
  if (places.length === 0) return null;
  const more = places.length - 6;
  return (
    <div style={{ fontSize: 12, color: 'var(--text-dim)' }} title={places.join('\n')}>
      {label} {places.slice(0, 6).join(', ')}{more > 0 && ` +${more}`}
    </div>
  );
}
