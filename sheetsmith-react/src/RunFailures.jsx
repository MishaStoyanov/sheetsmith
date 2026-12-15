/** Why each failed step failed, for a run that otherwise looks like it worked. */
export const failureText = actions => (actions ?? [])
  .filter(a => !a.success)
  .map(a => `${a.description}: ${a.errorMessage || 'no reason given'}`);

export default function RunFailures({ actions }) {
  const failed = failureText(actions);
  if (!failed.length) return null;
  return (
    <div role="alert" style={{ margin: '0 0 16px', padding: '10px 14px', border: '1px solid var(--warn)', borderRadius: 10, fontSize: 13, color: 'var(--text)' }}>
      <strong>
        {failed.length} of {actions.length} steps did not run.
      </strong>{' '}
      The others are applied.
      <ul style={{ margin: '6px 0 0', paddingLeft: 18, color: 'var(--text-dim)' }}>
        {failed.map((line, i) => <li key={i}>{line}</li>)}
      </ul>
    </div>
  );
}
