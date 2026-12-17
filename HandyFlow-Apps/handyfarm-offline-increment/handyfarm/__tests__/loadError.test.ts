import { ApiError } from '../src/api/client';
import { loadErrorMessage, shouldRetry } from '../src/api/loadError';

jest.mock('expo-secure-store', () => ({ getItemAsync: jest.fn() }));
jest.mock('expo-sqlite', () => ({}));

describe('load errors', () => {
  it('a missing record tells the person their access may have changed, not to check the connection', () => {
    const m = loadErrorMessage(new ApiError('Farm not found', 404), 'animal');
    expect(m).toContain('isn\'t available to you any more');
    expect(m).not.toContain('connection');
  });
  it('a refused one says so', () => {
    expect(loadErrorMessage(new ApiError('Forbidden', 403), 'group')).toContain("permission");
  });
  it('no reply, a server fault or an unknown error still says to check the connection', () => {
    expect(loadErrorMessage(new ApiError('Network Error'), 'crop cycle')).toContain('Check your connection');
    expect(loadErrorMessage(new ApiError('boom', 500), 'crop cycle')).toContain('Check your connection');
    expect(loadErrorMessage(null, 'crop cycle')).toContain('Check your connection');
  });
  it('a 4xx is not retried; a busy or unreachable server is tried once more', () => {
    expect(shouldRetry(0, new ApiError('x', 404))).toBe(false);
    expect(shouldRetry(0, new ApiError('x', 403))).toBe(false);
    expect(shouldRetry(0, new ApiError('x', 429))).toBe(true);
    expect(shouldRetry(0, new ApiError('x', 503))).toBe(true);
    expect(shouldRetry(0, new ApiError('x'))).toBe(true);
    expect(shouldRetry(1, new ApiError('x', 503))).toBe(false);
  });
});
