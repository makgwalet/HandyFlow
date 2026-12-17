import { forgetSecrets, protectItem, releaseLocalData, revealPayload, type SecretStore } from "@/offline/sensitive";
import { gateArrivalItem, gatePhotoItem, scanItem, type Context } from "@/offline/payloads";

function memorySecrets(): SecretStore & { map: Map<string, string> } {
  const map = new Map<string, string>();
  return { map, async set(k, v) { map.set(k, v); }, async get(k) { return map.get(k) ?? null; }, async remove(k) { map.delete(k); } };
}
let n = 0;
const ctx: Context = { guardId: "g1", newId: () => `item-${++n}`, now: () => new Date("2026-12-17T10:00:00.000Z") };
const arrival = (idNumber: string) =>
  gateArrivalItem({ deviceHardwareId: "d", accessPointId: "ap", entryType: "VISITOR", personName: "Visitor", idNumber, company: "", hostName: "", purpose: "", vehicleRegistration: "" }, ctx);

describe("a visitor's ID number in the queue", () => {
  it("is not in the row that is written to the database", async () => {
    const secrets = memorySecrets();
    const safe = await protectItem(arrival("8001015009087"), secrets);
    expect(JSON.stringify(safe)).not.toContain("8001015009087");
    expect(safe.payload.idNumber).toBeNull();
    expect(safe.payload.secretsInKeystore).toBe(true);
    expect([...secrets.map.values()].join()).toContain("8001015009087");
  });

  it("goes back into the request when the item is sent", async () => {
    const secrets = memorySecrets();
    const safe = await protectItem(arrival("8001015009087"), secrets);
    const body = await revealPayload(safe, secrets);
    expect(body.idNumber).toBe("8001015009087");
    expect(body.idScanConfidence).toBe("MANUAL_ENTRY");
    expect(body).not.toHaveProperty("secretsInKeystore");
  });

  it("does not stop the visitor being logged if the keystore has lost it, but says no ID was recorded", async () => {
    const secrets = memorySecrets();
    const safe = await protectItem(arrival("8001015009087"), secrets);
    secrets.map.clear();
    const body = await revealPayload(safe, secrets);
    expect(body.idNumber).toBeNull();
    expect(body.idScanConfidence).toBeNull();
    expect(body.personName).toBe("Visitor");
  });

  it("queues nothing if the keystore refuses, so the number is never written to the database as a fallback", async () => {
    const refusing: SecretStore = { async set() { throw new Error("keystore locked"); }, async get() { return null; }, async remove() {} };
    await expect(protectItem(arrival("8001015009087"), refusing)).rejects.toThrow("keystore locked");
  });

  it("is left alone when no number was typed, and for every other kind of item", async () => {
    const secrets = memorySecrets();
    const none = arrival("  ");
    expect(await protectItem(none, secrets)).toBe(none);
    const scan = scanItem({ qrCode: "a", shiftId: null, position: null, deviceId: "d" }, ctx);
    expect(await protectItem(scan, secrets)).toBe(scan);
    expect(secrets.map.size).toBe(0);
    expect(await revealPayload(scan, secrets)).toBe(scan.payload);
  });

  it("is forgotten once sent, and a second forget is harmless", async () => {
    const secrets = memorySecrets();
    const item = arrival("8001015009087");
    await protectItem(item, secrets);
    await forgetSecrets(item.id, secrets);
    await forgetSecrets(item.id, secrets);
    expect(secrets.map.size).toBe(0);
  });
});

describe("dismissing a failed item", () => {
  it("deletes its kept photo and any kept ID number", async () => {
    const secrets = memorySecrets();
    const item = arrival("8001015009087");
    await protectItem(item, secrets);
    const removePhoto = jest.fn().mockResolvedValue(undefined);
    await releaseLocalData(item, { removePhoto, secrets });
    expect(secrets.map.size).toBe(0);
    expect(removePhoto).not.toHaveBeenCalled();

    const photo = gatePhotoItem({ entryRef: "r1", docType: "ID_DOCUMENT", localUri: "file:///guard-photos/1.jpg" }, ctx);
    await releaseLocalData(photo, { removePhoto, secrets });
    expect(removePhoto).toHaveBeenCalledWith("file:///guard-photos/1.jpg");
  });
});

describe("moving ID numbers out of a queue written by an older version", () => {
  const { protectQueuedIdNumbers } = require("@/offline/sensitive");
  type Store = import("@/offline/outbox").OutboxStore;
  function storeWith(items: import("@/offline/outbox").OutboxItem[]): Store & { rows: Map<string, import("@/offline/outbox").OutboxItem> } {
    const rows = new Map(items.map((i) => [i.id, i]));
    return {
      rows,
      async add() {}, async pending() { return []; }, async failed() { return []; }, async update() {}, async remove() {},
      async gateArrivalsWithIdInRow() { return [...rows.values()].filter((i) => i.kind === "GATE_ARRIVAL" && i.payload.secretsInKeystore !== true); },
      async setPayload(id, payload) { rows.set(id, { ...rows.get(id)!, payload }); },
    };
  }

  it("takes the number out of the row and keeps it in the keystore", async () => {
    const secrets = memorySecrets();
    const old = arrival("8001015009087");
    const store = storeWith([old]);
    expect(await protectQueuedIdNumbers(store, secrets)).toBe(1);
    expect(JSON.stringify([...store.rows.values()])).not.toContain("8001015009087");
    const body = await revealPayload(store.rows.get(old.id)!, secrets);
    expect(body.idNumber).toBe("8001015009087");
  });

  it("does nothing to a row already protected, and a second run moves nothing", async () => {
    const secrets = memorySecrets();
    const store = storeWith([arrival("8001015009087")]);
    await protectQueuedIdNumbers(store, secrets);
    const setBefore = [...secrets.map.entries()].join();
    expect(await protectQueuedIdNumbers(store, secrets)).toBe(0);
    expect([...secrets.map.entries()].join()).toBe(setBefore);
  });

  it("leaves a row as it was when the keystore refuses, and still does the others", async () => {
    const good = memorySecrets();
    let calls = 0;
    const flaky: SecretStore = { async set(k, v) { if (++calls === 1) throw new Error("locked"); return good.set(k, v); }, async get(k) { return good.get(k); }, async remove(k) { return good.remove(k); } };
    const a = arrival("8001015009087"), b = arrival("7506305009084");
    const store = storeWith([a, b]);
    expect(await protectQueuedIdNumbers(store, flaky)).toBe(1);
    expect(store.rows.get(a.id)!.payload.idNumber).toBe("8001015009087"); // untouched, tried again next start
    expect(store.rows.get(b.id)!.payload.idNumber).toBeNull();
  });

  it("does nothing on a store that cannot list such rows", async () => {
    const store = { ...storeWith([]) } as Store;
    delete store.gateArrivalsWithIdInRow;
    expect(await protectQueuedIdNumbers(store, memorySecrets())).toBe(0);
  });
});
