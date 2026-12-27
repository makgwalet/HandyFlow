jest.mock("@/auth/AuthContext", () => ({ useAuth: jest.fn() }));
jest.mock("@/worker/thisPhone", () => ({ thisPhone: {} }));
jest.mock("@/offline/sqliteStore", () => ({ openLocalDb: jest.fn() }));
jest.mock("@/files", () => ({ removeFile: jest.fn() }));

import { ApiError } from "@/api/client";
import type { OutboxItem, OutboxStore } from "@/offline/outbox";
import { sendForOthers } from "@/offline/SavedWork";
import { flushWorker, offsetAt, type Call } from "@/offline/workerFlush";

const mk = (id: string, kind: OutboxItem["kind"], at: number, o: Partial<OutboxItem> = {}): OutboxItem => {
  const iso = new Date(Date.UTC(2026, 11, 27, 6, at)).toISOString();
  return { id, ownerId: "u1", kind, payload: { loadId: "l1", body: { litresDelivered: 1 }, uri: `file:${id}` }, recordedAt: iso, status: "PENDING", attempts: 0, lastError: null, createdAt: iso, ...o };
};
function memory(items: OutboxItem[]): OutboxStore & { all: OutboxItem[] } {
  const all = [...items], of = (o: string, s: string) => all.filter((i) => i.ownerId === o && i.status === s);
  return { all, async add(i) { all.push(i); }, async pending(o) { return of(o, "PENDING"); }, async failed(o) { return of(o, "FAILED"); }, async waiting(o) { return of(o, "WAITING"); },
    async update(id, p) { Object.assign(all.find((i) => i.id === id)!, p); }, async remove(id) { all.splice(all.findIndex((i) => i.id === id), 1); } };
}
type Say = Record<string, [string, string?]>;
/** Answers for each ID, SYNCED when nothing is said; and writes down what it saw. */
function server(say: Say = {}) {
  const seen: string[] = [];
  const answer = (id: string) => ({ id, state: say[id]?.[0] ?? "SYNCED", message: say[id]?.[1] ?? null });
  const call = (async (path: string, o: { body?: unknown; form?: FormData }) => {
    if (path.endsWith("/files")) { seen.push("photo"); return answer(seen.filter((s) => s === "photo").length === 1 ? "p" : "p2"); }
    const items = (o.body as { items: { id: string; type: string }[] }).items;
    seen.push(items.map((i) => `${i.type}:${i.id}`).join(","));
    return { results: items.map((i) => answer(i.id)) };
  }) as Call;
  return { call, seen };
}
const none = async () => undefined;

describe("sending the work of a field worker", () => {
  it("sends in the order in which it was done, photos in between, and deletes a photo only when the server has it", async () => {
    const s = memory([mk("c", "COMPLETE", 3), mk("d", "DISPATCH", 1), mk("p", "EVIDENCE", 2)]), { call, seen } = server(), gone: string[] = [];
    expect(await flushWorker(s, "u1", call, async (u) => { gone.push(u); })).toEqual({ sent: 3, failed: 0, stopped: false });
    expect(seen).toEqual(["LOAD_START:d", "photo", "LOAD_COMPLETE:c"]);
    expect(gone).toEqual(["file:p"]); expect(s.all).toHaveLength(0);
  });

  it("gives each item its own fate", async () => {
    const s = memory([mk("a", "DISPATCH", 1), mk("b", "COMPLETE", 2), mk("c", "COMPLETE", 3), mk("d", "FAILED_ATTEMPT", 4)]);
    const r = await flushWorker(s, "u1", server({ b: ["REJECTED", "Litres are missing"], c: ["CONFLICT", "Given to somebody else"], d: ["PENDING_SYNC", "Later"] }).call, none);
    expect(r).toEqual({ sent: 1, failed: 1, stopped: false });
    expect(s.all.map((i) => [i.id, i.status, i.lastError])).toEqual([["b", "FAILED", "Litres are missing"], ["c", "WAITING", "Given to somebody else"], ["d", "PENDING", "Later"]]);
    // Asked again: the supervisor has settled c.
    await flushWorker(s, "u1", server().call, none);
    expect(s.all.map((i) => i.id)).toEqual(["b"]);
  });

  it.each([0, 401, 402, 403, 500])("keeps everything when the answer is %s", async (status) => {
    const s = memory([mk("a", "DISPATCH", 1), mk("p", "EVIDENCE", 2)]);
    expect((await flushWorker(s, "u1", (async () => { throw new ApiError("x", status); }) as Call, none)).stopped).toBe(true);
    expect(s.all.map((i) => i.status)).toEqual(["PENDING", "PENDING"]);
  });

  it("sends at most 100 at a time, and one run at a time", async () => {
    const s = memory(Array.from({ length: 230 }, (_, i) => mk(`i${i}`, "DISPATCH", i))), { call, seen } = server();
    const [a, b] = await Promise.all([flushWorker(s, "u1", call, none), flushWorker(s, "u1", call, none)]);
    expect(a).toBe(b); expect(seen.map((x) => x.split(",").length)).toEqual([100, 100, 30]);
  });

  it("says when it was done by the clock of the phone", () => {
    expect(offsetAt("2026-12-27T06:00:00Z")).toMatch(/^[+-]\d\d:\d\d$/);
  });
});

describe("the one before on a shared phone", () => {
  const person = (userId: string) => ({ userId, staffNo: userId, name: userId });
  it("sends what others saved, each with their own sign-in, and leaves alone who is signed in", async () => {
    const s = memory([mk("a", "DISPATCH", 1), mk("b", "DISPATCH", 2, { ownerId: "u2" }), mk("c", "DISPATCH", 3, { ownerId: "u3" })]), used: string[] = [];
    const renew = jest.fn(async (id: string) => { if (id === "u1") throw new ApiError("Your access is paused.", 403, "ACCESS_PAUSED"); return { accessToken: `t-${id}` } as never; });
    await sendForOthers({ people: async () => ["u1", "u2", "u3", "u4"].map(person), renew }, s, "u3", none, (t) => { used.push(t); return server().call; });
    expect(used).toEqual(["t-u2"]);
    expect(renew.mock.calls.map((c) => c[0])).toEqual(["u1", "u2"]);   // u4 has nothing saved
    expect(s.all.map((i) => i.id)).toEqual(["a", "c"]);
  });
});
