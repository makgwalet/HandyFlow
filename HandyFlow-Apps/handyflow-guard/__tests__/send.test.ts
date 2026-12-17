const mockStore = new Map<string, string>();
jest.mock("expo-secure-store", () => ({
  WHEN_UNLOCKED_THIS_DEVICE_ONLY: 1,
  setItemAsync: async (k: string, v: string) => { mockStore.set(k, v); },
  getItemAsync: async (k: string) => mockStore.get(k) ?? null,
  deleteItemAsync: async (k: string) => { mockStore.delete(k); },
}));
const mockApi = jest.fn();
jest.mock("@/api/client", () => ({
  api: (...a: unknown[]) => mockApi(...a),
}));
const mockPhotoExists = jest.fn();
const mockRemovePhoto = jest.fn();
jest.mock("@/photos", () => ({ photoExists: (u: string) => mockPhotoExists(u), removePhoto: (u: string) => mockRemovePhoto(u) }));

import { sendOutboxItem } from "@/api/guardWork";
import { PermanentFailure } from "@/offline/outbox";
import { protectItem } from "@/offline/sensitive";
import { evidenceItem, gateArrivalItem, gatePhotoItem, type Context } from "@/offline/payloads";

let n = 0;
const ctx: Context = { guardId: "g1", newId: () => `it-${++n}`, now: () => new Date("2026-12-17T10:00:00.000Z") };

beforeEach(() => { mockStore.clear(); mockApi.mockReset(); mockPhotoExists.mockReset(); mockRemovePhoto.mockReset(); mockApi.mockResolvedValue({}); });

describe("sending a queued arrival", () => {
  const input = { deviceHardwareId: "d", accessPointId: "ap", entryType: "VISITOR", personName: "Visitor", idNumber: "8001015009087", company: "", hostName: "", purpose: "", vehicleRegistration: "" };

  it("puts the ID number back into the request and then forgets it", async () => {
    const item = await protectItem(gateArrivalItem(input, ctx));
    expect(JSON.stringify(item)).not.toContain("8001015009087");
    expect([...mockStore.keys()]).toEqual([`hf.guard.q.${item.id}`]);
    await sendOutboxItem(item);
    expect(mockApi).toHaveBeenCalledWith("/api/v1/guard/gate/entries", expect.objectContaining({ method: "POST", body: expect.objectContaining({ idNumber: "8001015009087", clientRef: item.id }) }));
    expect(mockStore.size).toBe(0);
  });

  it("keeps the ID number if the request failed, for the retry", async () => {
    const item = await protectItem(gateArrivalItem(input, ctx));
    mockApi.mockRejectedValue(new Error("offline"));
    await expect(sendOutboxItem(item)).rejects.toThrow("offline");
    expect(mockStore.size).toBe(1);
  });
});

describe("sending a queued photo", () => {
  it("is a permanent failure when the file is gone, and nothing is sent", async () => {
    mockPhotoExists.mockResolvedValue(false);
    await expect(sendOutboxItem(gatePhotoItem({ entryRef: "r1", docType: "ID_DOCUMENT", localUri: "file:///x.jpg" }, ctx))).rejects.toBeInstanceOf(PermanentFailure);
    await expect(sendOutboxItem(evidenceItem({ incidentRef: "i1", localUri: "file:///y.jpg", label: null }, ctx))).rejects.toBeInstanceOf(PermanentFailure);
    expect(mockApi).not.toHaveBeenCalled();
  });

  it("uploads when the file is there, then deletes the phone's copy", async () => {
    mockPhotoExists.mockResolvedValue(true);
    await sendOutboxItem(gatePhotoItem({ entryRef: "r1", docType: "ID_DOCUMENT", localUri: "file:///x.jpg" }, ctx));
    expect(mockApi).toHaveBeenCalledTimes(1);
    expect(mockRemovePhoto).toHaveBeenCalledWith("file:///x.jpg");
  });
});
