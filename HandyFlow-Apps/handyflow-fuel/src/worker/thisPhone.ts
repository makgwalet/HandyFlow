import * as Crypto from "expo-crypto";
import * as Device from "expo-device";
import * as SecureStore from "expo-secure-store";
import { api, serverOffset } from "@/api/client";
import { removeAllFiles } from "@/files";
import { openLocalDb } from "@/offline/sqliteStore";
import { Phone } from "./phone";

/** The keychain / keystore of this phone, never copied to a backup or another phone. */
const options = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };

export const thisPhone = new Phone({
  store: {
    get: (k) => SecureStore.getItemAsync(k),
    set: (k, v) => SecureStore.setItemAsync(k, v, options),
    remove: (k) => SecureStore.deleteItemAsync(k),
  },
  post: (path, body) => api(path, { method: "POST", anonymous: true, body }),
  random: (n) => Crypto.getRandomBytes(n),
  now: () => Date.now(),
  serverOffset,
  wipeLocal: async () => {
    await (await openLocalDb()).wipe();
    await removeAllFiles();
  },
});

export const phoneModel = (): string => [Device.manufacturer, Device.modelName].filter(Boolean).join(" ").slice(0, 100) || "Unknown phone";
