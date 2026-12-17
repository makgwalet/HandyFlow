import { SaleQueue, localKV } from './queue'

/** The one queue of unsent offline sales on this till, kept on disk by the webview. */
export const queue = new SaleQueue(localKV)
export const kv = localKV
