import { readFileSync } from 'fs';
import { join } from 'path';
import { apiClient, ApiError } from '../src/api/client';
import * as queue from '../src/offline/queue';
import { createAnimalHealthEvent, recordAnimalWeight } from '../src/api/agriculture/animals';
import { createGroupHealthEvent } from '../src/api/agriculture/groups';
import { createScoutingRecord } from '../src/api/agriculture/cropCycles';
import { savedOnDevice } from '../src/offline/savedMessages';

jest.mock('expo-sqlite', () => ({}));
jest.mock('expo-secure-store', () => ({ getItemAsync: jest.fn() }));
jest.mock('expo-crypto', () => ({ randomUUID: jest.fn().mockReturnValue('key-1') }));
jest.mock('../src/offline/queue', () => ({ enqueueMutation: jest.fn().mockResolvedValue('q1') }));

const offline = () => jest.spyOn(apiClient, 'request').mockRejectedValue(new ApiError('timeout of 15000ms exceeded'));
beforeEach(() => { jest.restoreAllMocks(); (queue.enqueueMutation as jest.Mock).mockClear(); });

const treatment = { eventType: 'TREATMENT', eventDate: '2026-12-17', description: 'Dosed for worms' } as never;

describe('a treatment entered with no signal', () => {
  it('for an animal is kept for later, with the animal in the request', async () => {
    offline();
    expect(await createAnimalHealthEvent('a1', treatment)).toEqual({ status: 'queued' });
    expect(queue.enqueueMutation).toHaveBeenCalledWith(expect.objectContaining({
      method: 'POST', url: '/agriculture/animals/a1/health-events', idempotencyKey: 'key-1', entityLabel: 'Treatment — animal a1',
      body: expect.objectContaining({ animalId: 'a1', description: 'Dosed for worms' }),
    }));
  });

  it('for a group is kept for later, with the group in the request', async () => {
    offline();
    expect(await createGroupHealthEvent('g1', treatment)).toEqual({ status: 'queued' });
    expect(queue.enqueueMutation).toHaveBeenCalledWith(expect.objectContaining({
      url: '/agriculture/groups/g1/health-events', entityLabel: 'Treatment — group g1', body: expect.objectContaining({ groupId: 'g1' }),
    }));
  });

  it('is not kept when the server refused it: the person sees why', async () => {
    jest.spyOn(apiClient, 'request').mockRejectedValue(new ApiError('Event date cannot be in the future', 400));
    await expect(createAnimalHealthEvent('a1', treatment)).rejects.toThrow('Event date cannot be in the future');
    expect(queue.enqueueMutation).not.toHaveBeenCalled();
  });

  it('comes back as synced, with the record, when there is signal', async () => {
    jest.spyOn(apiClient, 'request').mockResolvedValue({ data: { data: { id: 'h1' } } } as never);
    expect(await createAnimalHealthEvent('a1', treatment)).toEqual({ status: 'synced', data: { id: 'h1' } });
    expect(queue.enqueueMutation).not.toHaveBeenCalled();
  });
});

describe('a scouting note entered with no signal', () => {
  it('is kept for later against its crop cycle', async () => {
    offline();
    expect(await createScoutingRecord('c1', { scoutingDate: '2026-12-17', observationType: 'GENERAL', description: 'Aphids' } as never)).toEqual({ status: 'queued' });
    expect(queue.enqueueMutation).toHaveBeenCalledWith(expect.objectContaining({
      url: '/agriculture/crop-cycles/c1/scouting-records', entityLabel: 'Scouting — crop cycle c1', idempotencyKey: 'key-1',
    }));
  });

  it('is not kept when refused', async () => {
    jest.spyOn(apiClient, 'request').mockRejectedValue(new ApiError('Crop cycle is closed', 409));
    await expect(createScoutingRecord('c1', {} as never)).rejects.toThrow('Crop cycle is closed');
    expect(queue.enqueueMutation).not.toHaveBeenCalled();
  });
});

describe('what is still online-only (not decided yet)', () => {
  const read = (p: string) => readFileSync(join(__dirname, '..', 'src', p), 'utf8');

  it('never queues mortality, input applied, harvest, creates or stage changes', () => {
    const queued = ['api/agriculture/animals.ts', 'api/agriculture/groups.ts', 'api/agriculture/cropCycles.ts', 'api/agriculture/farms.ts']
      .filter((f) => { try { return read(f).includes('writeOrQueue<'); } catch { return false; } });
    const labels: string[] = [];
    for (const f of queued) for (const m of read(f).matchAll(/`([A-Za-z ]+) — (?:animal|group|crop cycle) /g)) labels.push(m[1]);
    expect(labels.sort()).toEqual(['Scouting', 'Treatment', 'Treatment', 'Weight', 'Weight']);
  });
});

describe('the message when a record is kept on the phone', () => {
  it('says what was kept and when it is sent', () => {
    for (const k of ['weight', 'scouting', 'treatment'] as const) {
      const m = savedOnDevice(k);
      expect(m.title).toBe('Saved on device');
      expect(m.message).toContain('kept on this phone');
      expect(m.message).toContain('about 30 seconds');
    }
  });

  it('warns that a treatment is not yet known to the farm, so its withdrawal period will not show', () => {
    const m = savedOnDevice('treatment').message;
    expect(m).toContain('withdrawal period will not show');
    expect(m).toContain('do not sell or move');
    expect(savedOnDevice('weight').message).not.toContain('withdrawal');
    expect(savedOnDevice('scouting').message).not.toContain('withdrawal');
  });
});

it('weights still queue as before', async () => {
  offline();
  expect(await recordAnimalWeight('a1', { recordedDate: '2026-12-17', weightKg: 300 } as never)).toEqual({ status: 'queued' });
});
