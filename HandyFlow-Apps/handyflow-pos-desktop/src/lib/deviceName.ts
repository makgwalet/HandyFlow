/** A name for this till in the server's register: the till's own number when it has one. */
export function newDeviceName(tillId: string): string { return tillId.trim() ? `Till ${tillId.trim().slice(0, 40)}` : 'Desktop till' }
