/** Serialize HttpOnly cookie rotation across same-origin tabs without storing tokens. */
export async function withAuthCookieLock<T>(operation: () => Promise<T>): Promise<T> {
  if (typeof navigator === 'undefined' || !navigator.locks) return operation();
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 30000);
  try {
    return await navigator.locks.request('csv-auth-cookie', { signal: controller.signal }, operation);
  } finally {
    clearTimeout(timeout);
  }
}
