import { useEffect, useRef, useState } from 'react';
import { createChatSession, getChatSession } from './chatApi.js';
import { rememberDocument, rememberedDocument } from './openDocument.js';
import { compareFiles, downloadComparison, suggestMatch } from './reconcileApi.js';
import Button from './components/Button.jsx';
import Checkbox from './components/Checkbox.jsx';
import Tooltip from './components/Tooltip.jsx';
import { inputStyle } from './components/inputStyle.js';

const mono = "'JetBrains Mono', monospace";
const SIDES = ['left', 'right'];

const KINDS = [
  { id: 'DIFFERENT', label: 'Different', tone: 'var(--del)' },
  { id: 'ONLY_LEFT', label: 'Only in the first', tone: 'var(--warn)' },
  { id: 'ONLY_RIGHT', label: 'Only in the second', tone: 'var(--warn)' },
  { id: 'MATCHED', label: 'Matched', tone: 'var(--accent-text)' },
];

/** Two files against each other: what agrees, what is missing, where the sums differ. No AI in it. */
export default function CompareScreen() {
  const [files, setFiles] = useState({ left: null, right: null });
  const [sheets, setSheets] = useState(null);
  const [choice, setChoice] = useState(null);
  const [result, setResult] = useState(null);
  const [shown, setShown] = useState('DIFFERENT');
  const [error, setError] = useState(null);

  const place = (side, session) => {
    rememberDocument(session?.sessionId ?? null, side);
    setFiles(current => ({ ...current, [side]: session }));
    setSheets(null);
    setChoice(null);
    setResult(null);
    setError(null);
  };

  // Back from a reload. The first file defaults to the one already open in Improve.
  useEffect(() => {
    let live = true;
    SIDES.forEach(side => {
      const id = rememberedDocument(side) ?? (side === 'left' ? rememberedDocument() : null);
      if (id) {
        getChatSession(id)
          .then(session => { if (live) setFiles(current => (current[side] ? current : { ...current, [side]: session })); })
          .catch(() => { if (live) rememberDocument(null, side); });
      }
    });
    return () => { live = false; };
  }, []);

  const leftId = files.left?.sessionId;
  const rightId = files.right?.sessionId;

  useEffect(() => {
    if (!leftId || !rightId) return undefined;
    let live = true;
    suggestMatch(leftId, rightId)
      .then(found => {
        if (!live) return;
        setSheets({ left: found.leftSheets, right: found.rightSheets });
        const first = list => ({ sheet: list[0]?.name ?? '', keys: [''], amount: '' });
        const side = (suggested, list) => (suggested ? { ...suggested, amount: suggested.amount ?? '' } : first(list));
        setChoice({ left: side(found.left, found.leftSheets), right: side(found.right, found.rightSheets), ignoreSign: false, tolerance: '' });
      })
      .catch(e => { if (live) setError(e.message); });
    return () => { live = false; };
  }, [leftId, rightId]);

  const request = choice && complete(choice) ? toRequest(choice, leftId, rightId) : null;
  const asked = request && JSON.stringify(request);

  useEffect(() => {
    if (!asked) return undefined;
    let live = true;
    // A short wait, so typing a tolerance asks once.
    const timer = setTimeout(() => {
      compareFiles(JSON.parse(asked))
        .then(answer => {
          if (!live) return;
          setResult(answer);
          setError(null);
          setShown(current => (answer.counts[current] ? current : KINDS.find(k => answer.counts[k.id])?.id ?? current));
        })
        .catch(e => { if (live) { setError(e.message); setResult(null); } });
    }, 250);
    return () => { live = false; clearTimeout(timer); };
  }, [asked]);

  const change = (side, patch) => setChoice(current => ({ ...current, [side]: { ...current[side], ...patch } }));
  const changeKey = (side, index, letter) =>
    change(side, { keys: choice[side].keys.map((key, i) => (i === index ? letter : key)) });
  const eachKeys = edit => setChoice(current => ({
    ...current,
    left: { ...current.left, keys: edit(current.left.keys) },
    right: { ...current.right, keys: edit(current.right.keys) },
  }));

  const save = async () => {
    try {
      const url = URL.createObjectURL(await downloadComparison(request));
      const link = document.createElement('a');
      link.href = url;
      link.download = 'comparison.xlsx';
      link.click();
      URL.revokeObjectURL(url);
    } catch (e) {
      setError(e.message);
    }
  };

  return (
    <div style={{ maxWidth: 1000, margin: '0 auto', padding: '52px 28px 100px' }}>
      <h1 style={{ fontSize: 26, fontWeight: 700, letterSpacing: '-0.02em', margin: '0 0 20px' }}>Compare two files</h1>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 14 }}>
        {SIDES.map(side => (
          <FileSlot key={side} label={side === 'left' ? 'First file' : 'Second file'} session={files[side]} onOpened={session => place(side, session)} />
        ))}
      </div>

      {choice && sheets && (
        <section aria-label="How to match" style={{ marginTop: 18, padding: '14px 16px', border: '1px solid var(--border)', borderRadius: 12, background: 'var(--surface)' }}>
          {(sheets.left.length > 1 || sheets.right.length > 1) && (
            <Pair label="Sheet">
              {SIDES.map(side => (
                <Choice
                  key={side}
                  label={`Sheet, ${side} file`}
                  value={choice[side].sheet}
                  options={sheets[side].map(s => [s.name, s.name])}
                  onChange={sheet => change(side, { sheet, keys: choice[side].keys.map(() => ''), amount: '' })}
                />
              ))}
            </Pair>
          )}
          {choice.left.keys.map((_, index) => (
            <Pair key={index} label={index === 0 ? 'Match by' : 'and'}>
              {SIDES.map(side => (
                <Choice
                  key={side}
                  label={`Match by ${index + 1}, ${side} file`}
                  value={choice[side].keys[index]}
                  options={[['', 'Choose a column'], ...columns(sheets[side], choice[side].sheet)]}
                  onChange={letter => changeKey(side, index, letter)}
                />
              ))}
              {index > 0 && <Button size="sm" variant="ghost" aria-label="Remove this column" onClick={() => eachKeys(keys => keys.filter((__, i) => i !== index))}>✕</Button>}
            </Pair>
          ))}
          <Pair label="Amount">
            {SIDES.map(side => (
              <Choice
                key={side}
                label={`Amount, ${side} file`}
                value={choice[side].amount}
                options={[['', 'None'], ...columns(sheets[side], choice[side].sheet)]}
                onChange={amount => change(side, { amount })}
              />
            ))}
          </Pair>
          <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px 20px', marginTop: 10, fontSize: 13, color: 'var(--text-dim)' }}>
            {choice.left.keys.length < 5 && (
              <Tooltip text="When one column is not enough, such as a date and a name">
                <Button size="sm" onClick={() => eachKeys(keys => [...keys, ''])}>+ Column</Button>
              </Tooltip>
            )}
            <Tooltip text="For a statement where money out is negative">
              <Checkbox label="Ignore the sign" checked={choice.ignoreSign} onChange={ignoreSign => setChoice(c => ({ ...c, ignoreSign }))} />
            </Tooltip>
            <Tooltip text="How far two sums may be apart and still match">
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
                Tolerance
                <input inputMode="decimal" placeholder="0" value={choice.tolerance} onChange={e => setChoice(c => ({ ...c, tolerance: e.target.value }))} style={{ ...inputStyle, width: 80 }} />
              </label>
            </Tooltip>
          </div>
        </section>
      )}

      {error && <div role="alert" style={{ marginTop: 14, fontSize: 13, color: 'var(--del)' }}>{error}</div>}
      {result && request && <Outcome result={result} shown={shown} onShow={setShown} onSave={save} withAmounts={!!choice?.left.amount} />}
    </div>
  );
}

function columns(sheets, name) {
  return (sheets.find(s => s.name === name)?.columns ?? []).map(c => [c.letter, `${c.name} (${c.letter})`]);
}

function complete({ left, right, tolerance }) {
  return [...left.keys, ...right.keys].every(Boolean) && !!left.amount === !!right.amount
    && (tolerance === '' || Number(tolerance.replace(',', '.')) >= 0);
}

function toRequest({ left, right, ignoreSign, tolerance }, leftId, rightId) {
  const side = (part, sessionId) => ({ sessionId, sheet: part.sheet, keys: part.keys, amount: part.amount || null });
  return {
    left: side(left, leftId),
    right: side(right, rightId),
    ignoreSign,
    tolerance: tolerance === '' ? null : Number(tolerance.replace(',', '.')),
  };
}

function Pair({ label, children }) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '4px 0' }}>
      <span style={{ width: 70, flexShrink: 0, fontSize: 13, color: 'var(--text-dim)' }}>{label}</span>
      {children}
    </div>
  );
}

function Choice({ label, value, options, onChange }) {
  return (
    <select aria-label={label} value={value} onChange={e => onChange(e.target.value)} style={{ ...inputStyle, flex: 1, minWidth: 0, cursor: 'pointer' }}>
      {options.map(([id, text]) => <option key={id} value={id}>{text}</option>)}
    </select>
  );
}

function FileSlot({ label, session, onOpened }) {
  const input = useRef(null);
  const [busy, setBusy] = useState(false);
  const [over, setOver] = useState(false);
  const [error, setError] = useState(null);

  const open = async file => {
    if (!file) return;
    setBusy(true);
    setError(null);
    try {
      onOpened(await createChatSession(file));
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <button
        type="button"
        onClick={() => input.current?.click()}
        onDragOver={e => { e.preventDefault(); setOver(true); }}
        onDragLeave={() => setOver(false)}
        onDrop={e => { e.preventDefault(); setOver(false); open(e.dataTransfer.files[0]); }}
        style={{ width: '100%', minHeight: 84, padding: '14px 16px', borderRadius: 12, border: `1px ${session ? 'solid' : 'dashed'} ${over ? 'var(--accent)' : 'var(--border-strong)'}`, background: over ? 'var(--accent-soft)' : 'var(--surface)', color: 'var(--text)', fontFamily: 'inherit', textAlign: 'left', cursor: 'pointer' }}
      >
        <span style={{ display: 'block', fontSize: 12, color: 'var(--text-dim)', marginBottom: 4 }}>{label}</span>
        <span style={{ fontFamily: session ? mono : 'inherit', fontSize: 14, fontWeight: session ? 500 : 600 }}>
          {busy ? 'Opening…' : session ? session.filename : 'Drop an .xlsx or click to choose'}
        </span>
      </button>
      <input ref={input} type="file" accept=".xlsx" aria-label={label} style={{ display: 'none' }} onChange={e => { open(e.target.files[0]); e.target.value = ''; }} />
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12.5, color: 'var(--del)' }}>{error}</div>}
    </div>
  );
}

const money = value => (value == null ? '' : Number(value).toLocaleString(undefined, { maximumFractionDigits: 2 }));

/** The first few row numbers; the report has them all. */
const rowList = rows => (rows.length > 5 ? `${rows.slice(0, 5).join(', ')} +${rows.length - 5}` : rows.join(', '));

function Outcome({ result, shown, onShow, onSave, withAmounts }) {
  const entries = result.entries.filter(e => e.status === shown);
  const hiddenCount = result.counts[shown] - entries.length;
  const skipped = result.leftWithoutKey + result.rightWithoutKey;
  const cell = { padding: '8px 12px', borderBottom: '1px solid var(--border)', fontSize: 13, textAlign: 'left', whiteSpace: 'nowrap' };
  const number = { ...cell, textAlign: 'right', fontFamily: mono, fontVariantNumeric: 'tabular-nums' };

  return (
    <section aria-label="Result" style={{ marginTop: 22 }}>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10 }}>
        {KINDS.map(kind => (
          <button
            key={kind.id}
            type="button"
            aria-pressed={shown === kind.id}
            onClick={() => onShow(kind.id)}
            style={{ padding: '12px 14px', borderRadius: 12, textAlign: 'left', cursor: 'pointer', fontFamily: 'inherit', background: shown === kind.id ? 'var(--surface-2)' : 'var(--surface)', border: `1px solid ${shown === kind.id ? 'var(--accent)' : 'var(--border)'}`, color: 'var(--text)' }}
          >
            <span style={{ display: 'block', fontSize: 22, fontWeight: 700, color: result.counts[kind.id] ? kind.tone : 'var(--text-faint)' }}>{result.counts[kind.id]}</span>
            <span style={{ fontSize: 12.5, color: 'var(--text-dim)' }}>{kind.label}</span>
          </button>
        ))}
      </div>

      <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '6px 18px', margin: '14px 0 10px', fontSize: 13, color: 'var(--text-dim)' }}>
        {withAmounts && <span>Totals: {money(result.leftTotal)} and {money(result.rightTotal)}</span>}
        {skipped > 0 && <span>{skipped} {skipped === 1 ? 'row' : 'rows'} without a key left out</span>}
        <Button size="sm" style={{ marginLeft: 'auto' }} onClick={onSave}>Download report</Button>
      </div>

      {entries.length > 0 && (
        <div style={{ overflowX: 'auto', border: '1px solid var(--border)', borderRadius: 12, background: 'var(--surface)' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead>
              <tr style={{ color: 'var(--text-dim)' }}>
                <th style={cell}>Key</th>
                <th style={cell}>Rows, first</th>
                <th style={cell}>Rows, second</th>
                {withAmounts && <><th style={number}>First</th><th style={number}>Second</th><th style={number}>Difference</th></>}
              </tr>
            </thead>
            <tbody>
              {entries.map((e, i) => (
                <tr key={`${e.key}|${i}`}>
                  <td style={{ ...cell, maxWidth: 260, overflow: 'hidden', textOverflow: 'ellipsis' }} title={e.key}>{e.key}</td>
                  <td style={cell}>{rowList(e.leftRows)}</td>
                  <td style={cell}>{rowList(e.rightRows)}</td>
                  {withAmounts && (
                    <>
                      <td style={number}>{money(e.leftAmount)}</td>
                      <td style={number}>{money(e.rightAmount)}</td>
                      <td style={{ ...number, color: e.status === 'DIFFERENT' ? 'var(--del)' : undefined }}>
                        {e.unreadable ? 'not a number' : money(e.difference)}
                      </td>
                    </>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {hiddenCount > 0 && <div style={{ marginTop: 8, fontSize: 12.5, color: 'var(--text-faint)' }}>{hiddenCount} more in the report.</div>}
    </section>
  );
}
