import { apiClient, ApiError, writeOrQueue } from '../src/api/client';
import * as queue from '../src/offline/queue';

jest.mock('expo-sqlite', () => ({}));
jest.mock('expo-secure-store', () => ({ getItemAsync: jest.fn() }));
jest.mock('expo-crypto', () => ({ randomUUID: jest.fn() }));
jest.mock('../src/offline/queue', () => ({ enqueueMutation: jest.fn().mockResolvedValue('q1') }));

const Crypto = jest.requireMock('expo-crypto') as { randomUUID: jest.Mock };
const cfg = { method: 'POST' as const, url: '/agriculture/animals/a1/weight-records', data: { weightKg: 300 } };

beforeEach(() => { jest.restoreAllMocks(); (queue.enqueueMutation as jest.Mock).mockClear(); Crypto.randomUUID.mockReset(); });

describe('writeOrQueue', () => {
  it('sends the key with the first, live attempt', async () => {
    Crypto.randomUUID.mockReturnValue('uuid-1');
    const req = jest.spyOn(apiClient, 'request').mockResolvedValue({ data: { data: { id: 'w1' } } } as never);
    const r = await writeOrQueue(cfg, 'Weight');
    expect(r).toEqual({ status: 'synced', data: { id: 'w1' } });
    expect(req.mock.calls[0][0].headers).toEqual({ 'Idempotency-Key': 'uuid-1' });
  });

  it('queues the write with the SAME key when no reply came back, so the replay cannot make a second record', async () => {
    Crypto.randomUUID.mockReturnValue('uuid-2');
    jest.spyOn(apiClient, 'request').mockRejectedValue(new ApiError('timeout of 15000ms exceeded'));
    const r = await writeOrQueue(cfg, 'Weight');
    expect(r).toEqual({ status: 'queued' });
    expect(queue.enqueueMutation).toHaveBeenCalledWith(expect.objectContaining({ idempotencyKey: 'uuid-2', url: cfg.url, body: cfg.data }));
  });

  it('does not queue a refusal; the person sees it', async () => {
    Crypto.randomUUID.mockReturnValue('uuid-3');
    jest.spyOn(apiClient, 'request').mockRejectedValue(new ApiError('weight must be positive', 400));
    await expect(writeOrQueue(cfg, 'Weight')).rejects.toThrow('weight must be positive');
    expect(queue.enqueueMutation).not.toHaveBeenCalled();
  });

  it('uses a new key for each write', async () => {
    Crypto.randomUUID.mockReturnValueOnce('k-a').mockReturnValueOnce('k-b');
    const req = jest.spyOn(apiClient, 'request').mockResolvedValue({ data: { data: {} } } as never);
    await writeOrQueue(cfg, 'Weight'); await writeOrQueue(cfg, 'Weight');
    expect(req.mock.calls.map((c) => (c[0].headers as Record<string, string>)['Idempotency-Key'])).toEqual(['k-a', 'k-b']);
  });
});
