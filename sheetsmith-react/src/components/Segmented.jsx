import Tooltip from './Tooltip.jsx';

/**
 * One choice out of a few, side by side. The inputs are real radios, out of sight, so the arrow
 * keys and screen readers work. Each option's hint is its tooltip.
 *
 * @param options [{ id, label, hint }]
 */
export default function Segmented({ name, label, options, value, onChange }) {
  return (
    <div role="radiogroup" aria-label={label} style={{ display: 'flex', gap: 8 }}>
      {options.map(option => {
        const on = option.id === value;
        return (
          <Tooltip key={option.id} text={option.hint} style={{ flex: 1 }}>
            {hintId => (
              <label style={{ flex: 1, position: 'relative', cursor: 'pointer' }}>
                <input
                  className="ss-choice"
                  type="radio"
                  name={name}
                  checked={on}
                  aria-describedby={hintId}
                  onChange={() => onChange(option.id)}
                  style={{ position: 'absolute', opacity: 0, width: 0, height: 0, margin: 0 }}
                />
                <span
                  style={{
                    height: 38, borderRadius: 9, boxSizing: 'border-box', fontSize: 13, fontWeight: 600,
                    display: 'flex', alignItems: 'center', justifyContent: 'center',
                    border: `1px solid ${on ? 'var(--accent)' : 'var(--border-strong)'}`,
                    background: on ? 'var(--accent-soft)' : 'transparent',
                    color: on ? 'var(--accent-text)' : 'var(--text-dim)',
                  }}
                >
                  {option.label}
                </span>
              </label>
            )}
          </Tooltip>
        );
      })}
    </div>
  );
}
