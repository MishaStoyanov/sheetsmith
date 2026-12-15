import { useId, useState } from 'react';

const WIDTH = 220;

/** Above the element, or below it near the top of the window; never past either side. */
function place(box) {
  const half = WIDTH / 2 + 8;
  const left = Math.max(half, Math.min(window.innerWidth - half, box.left + box.width / 2));
  return box.top > 80
    ? { left, top: box.top - 8, transform: 'translate(-50%, -100%)' }
    : { left, top: box.bottom + 8, transform: 'translateX(-50%)' };
}

/**
 * A short explanation shown on hover, on keyboard focus and, since a tap focuses, on a tap. For
 * what is worth knowing once and not worth reading every time.
 */
export default function Tooltip({ text, children, style }) {
  const id = useId();
  // Fixed to the window, so a scrolling container neither clips it nor grows a scrollbar for it.
  const [position, setPosition] = useState(null);
  const show = e => setPosition(place(e.currentTarget.getBoundingClientRect()));
  const hide = () => setPosition(null);

  return (
    <span
      onMouseEnter={show}
      onMouseLeave={hide}
      onFocus={show}
      onBlur={hide}
      onKeyDown={e => { if (e.key === 'Escape') hide(); }}
      style={{ display: 'inline-flex', ...style }}
    >
      {typeof children === 'function' ? children(id) : children}
      <span
        id={id}
        role="tooltip"
        hidden={!position}
        style={{
          position: 'fixed', ...position, zIndex: 120,
          width: 'max-content', maxWidth: WIDTH, padding: '6px 10px', borderRadius: 8,
          background: 'var(--text)', color: 'var(--surface)',
          fontSize: 12, fontWeight: 400, lineHeight: 1.45, textAlign: 'center', pointerEvents: 'none',
        }}
      >
        {text}
      </span>
    </span>
  );
}
