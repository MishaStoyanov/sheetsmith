const KEY = 'ss-open-document';

/**
 * Which document this tab has open, so a reload comes back to it. Per tab rather than per browser:
 * two tabs are two documents. The id only; the server decides whether it may still be opened.
 */
export function rememberDocument(sessionId) {
  try {
    if (sessionId) sessionStorage.setItem(KEY, sessionId);
    else sessionStorage.removeItem(KEY);
  } catch {
    // A browser that stores nothing still works; it only forgets on reload.
  }
}

export function rememberedDocument() {
  try {
    return sessionStorage.getItem(KEY);
  } catch {
    return null;
  }
}
