/** A line that opens into more. `note` is what is worth knowing without opening it. */
export default function Fold({ label, note, noteTone = 'var(--accent-text)', open, onToggle, children, style }) {
  return (
    <section aria-label={label} style={{ fontSize: 13, ...style }}>
      <button
        type="button"
        aria-expanded={open}
        onClick={onToggle}
        style={{ display: 'flex', alignItems: 'center', gap: 6, padding: 0, border: 'none', background: 'transparent', color: 'var(--text-dim)', fontFamily: 'inherit', fontSize: 12.5, fontWeight: 500, cursor: 'pointer' }}
      >
        <span aria-hidden="true" style={{ fontSize: 11, width: 10 }}>{open ? '▾' : '▸'}</span>
        {label}
        {note && <span style={{ color: noteTone }}>{` · ${note}`}</span>}
      </button>
      {open && children}
    </section>
  );
}
