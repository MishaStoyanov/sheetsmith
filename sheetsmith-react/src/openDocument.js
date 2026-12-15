const PREFIX = 'ss-open-document';

const keyOf = slot => (slot ? `${PREFIX}:${slot}` : PREFIX);

/**
 * Which document this tab has open, so a reload comes back to it. Per tab rather than per browser:
 * two tabs are two documents. The id only; the server decides whether it may still be opened.
 *
 * @param slot which place it is open in; none for the one Improve and Chat share
 */
export function rememberDocument(sessionId, slot) {
  try {
    if (sessionId) sessionStorage.setItem(keyOf(slot), sessionId);
    else sessionStorage.removeItem(keyOf(slot));
  } catch {
    // A browser that stores nothing still works; it only forgets on reload.
  }
}

export function rememberedDocument(slot) {
  try {
    return sessionStorage.getItem(keyOf(slot));
  } catch {
    return null;
  }
}

/** On signing out: the next person in this tab starts with nothing open. */
export function forgetDocuments() {
  ['', 'left', 'right'].forEach(slot => rememberDocument(null, slot));
}
