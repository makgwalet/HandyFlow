import { AppState } from 'react-native';
import { startAutoSync, SYNC_INTERVAL_MS } from '../src/offline/autoSync';

jest.mock('expo-sqlite', () => ({}));
jest.mock('expo-secure-store', () => ({ getItemAsync: jest.fn() }));

describe('automatic sync', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  it('runs at start, every 30 seconds, and when the app comes back to the front; and stops when told', () => {
    let handler: ((s: string) => void) | undefined;
    const remove = jest.fn();
    jest.spyOn(AppState, 'addEventListener').mockImplementation(((_: string, h: (s: string) => void) => { handler = h; return { remove }; }) as never);
    const run = jest.fn().mockResolvedValue(undefined);
    const stop = startAutoSync(run);
    expect(run).toHaveBeenCalledTimes(1);
    jest.advanceTimersByTime(SYNC_INTERVAL_MS);
    expect(run).toHaveBeenCalledTimes(2);
    handler!('background');
    expect(run).toHaveBeenCalledTimes(2);
    handler!('active');
    expect(run).toHaveBeenCalledTimes(3);
    stop();
    jest.advanceTimersByTime(SYNC_INTERVAL_MS * 3);
    expect(run).toHaveBeenCalledTimes(3);
    expect(remove).toHaveBeenCalled();
  });

  it('a failed run does not break the timer', async () => {
    jest.spyOn(AppState, 'addEventListener').mockReturnValue({ remove: jest.fn() } as never);
    const run = jest.fn().mockRejectedValue(new Error('boom'));
    const stop = startAutoSync(run);
    jest.advanceTimersByTime(SYNC_INTERVAL_MS);
    expect(run).toHaveBeenCalledTimes(2);
    stop();
  });
});
