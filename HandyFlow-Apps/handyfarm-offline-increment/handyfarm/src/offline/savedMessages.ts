/** What the person is told when a record was kept on the phone instead of being sent. One place, so the wording is tested. */
export type OfflineKind = 'weight' | 'treatment' | 'scouting';

const SENT_LATER = 'is kept on this phone and is sent automatically within about 30 seconds of the signal coming back, while the app is open.';

export function savedOnDevice(kind: OfflineKind): { title: string; message: string } {
  switch (kind) {
    case 'weight':
      return { title: 'Saved on device', message: `You appear to be offline. This weight ${SENT_LATER}` };
    case 'scouting':
      return { title: 'Saved on device', message: `You appear to be offline. This scouting note ${SENT_LATER}` };
    case 'treatment':
      return {
        title: 'Saved on device',
        message:
          `You appear to be offline. This treatment ${SENT_LATER} ` +
          'Until it is sent, the farm does not know about it: its withdrawal period will not show on the animal or group, ' +
          'so do not sell or move it on the strength of the record being clear.',
      };
  }
}

/**
 * What the "Not sent" list calls a queued record: the kind of record and who it is for ("Treatment — animal AN-001"). The name is the tag,
 * batch or cycle name the person was looking at; without one it falls back to the id, so the label is never empty.
 */
export function queueLabel(record: 'Weight' | 'Treatment' | 'Scouting', subject: 'animal' | 'group' | 'crop cycle', id: string, name?: string): string {
  const shown = name && name.trim() ? name.trim() : id;
  return `${record} — ${subject} ${shown}`;
}
