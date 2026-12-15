import { useEffect, useState } from 'react';
import { getAccess, hideFromAi } from './chatApi.js';

/**
 * What the AI may read of the open document, shared by the improve card and the chat so the two
 * cannot disagree. `settingsVersion` changes when the instance's settings may have.
 */
export function useDocumentAccess(sessionId, revision, settingsVersion) {
  const [loaded, setLoaded] = useState({ sessionId: null, access: null });

  useEffect(() => {
    let current = true;
    if (!sessionId) return undefined;
    getAccess(sessionId)
      .then(access => { if (current) setLoaded({ sessionId, access }); })
      .catch(() => {});
    return () => { current = false; };
  }, [sessionId, revision, settingsVersion]);

  const hide = async hidden => setLoaded({ sessionId, access: await hideFromAi(sessionId, hidden) });

  // An answer about the previous document is not an answer about this one.
  return { access: loaded.sessionId === sessionId ? loaded.access : null, hide };
}
