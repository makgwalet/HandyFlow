import { ApiError } from './client';

/**
 * What to tell the person when a screen could not load. A 404 or 403 is not a connection problem: it usually means an owner has changed
 * which farms they may use, so "check your connection" would send them the wrong way.
 */
export function loadErrorMessage(error: unknown, what: string): string {
  const status = error instanceof ApiError ? error.status : undefined;
  if (status === 404) return `This ${what} isn't available to you any more. Your access to the farm may have changed. Go back and choose again.`;
  if (status === 403) return `You don't have permission to see this ${what}.`;
  return `Couldn't load this ${what}. Check your connection and try again.`;
}

/** A refused request (4xx) will be refused again, so do not retry it. Other failures are tried once more, as before. */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  const status = error instanceof ApiError ? error.status : undefined;
  if (status !== undefined && status >= 400 && status < 500 && status !== 408 && status !== 429) return false;
  return failureCount < 1;
}
