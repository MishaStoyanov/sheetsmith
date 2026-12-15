/**
 * One choice of several, painted to match Checkbox. The real input is still here, invisible, so
 * arrow keys, focus and screen readers work as they do for a native group.
 */
export default function Radio({ name, checked, onChange, label, hint, disabled = false, style }) {
  return (
    <label
      style={{
        position: 'relative', display: 'flex', alignItems: 'flex-start', gap: 8,
        fontSize: 13, color: 'var(--text)',
        cursor: disabled ? 'default' : 'pointer',
        opacity: disabled ? 0.55 : 1,
        userSelect: 'none',
        ...style,
      }}
    >
      <input
        className="ss-radio"
        type="radio"
        name={name}
        checked={checked}
        disabled={disabled}
        onChange={() => onChange?.()}
        style={{ position: 'absolute', opacity: 0, width: 0, height: 0, margin: 0 }}
      />
      <span
        aria-hidden="true"
        style={{
          width: 16, height: 16, flexShrink: 0, marginTop: 2, borderRadius: '50%', boxSizing: 'border-box',
          display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
          background: checked ? 'var(--accent-soft)' : 'var(--surface-2)',
          border: `1.5px solid ${checked ? 'var(--accent)' : 'var(--border-strong)'}`,
          transition: 'background 0.12s, border-color 0.12s',
        }}
      >
        {checked && <span style={{ width: 6, height: 6, borderRadius: '50%', background: 'var(--accent-text)' }} />}
      </span>
      <span>
        {label}
        {hint && <span style={{ color: 'var(--text-dim)' }}> — {hint}</span>}
      </span>
    </label>
  );
}
