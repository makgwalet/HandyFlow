// src/pages/tasks/DigestSetting.tsx
//
// Administrators only. With the digest on, each person gets one morning message listing their overdue and soon-due tasks, instead of a
// separate message for every task. Off until someone switches it on.
import { useTaskSettings, useSaveTaskSettings } from './tasks.api'

export function DigestSetting() {
  const q = useTaskSettings()
  const save = useSaveTaskSettings()
  if (q.isLoading || q.isError || !q.data) return null
  const on = q.data.dailyDigest
  return (
    <label style={{ display: 'flex', gap: 10, alignItems: 'flex-start', padding: '10px 12px', marginBottom: 12, borderRadius: 10,
      border: '1px solid var(--hf-border)', cursor: save.isPending ? 'wait' : 'pointer' }}>
      <input type="checkbox" checked={on} disabled={save.isPending} onChange={e => save.mutate({ dailyDigest: e.target.checked })} style={{ marginTop: 3 }} />
      <span>
        <span style={{ display: 'block', fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>Send one morning summary instead of a message per task</span>
        <span style={{ display: 'block', fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 2 }}>
          Each person gets one message at 08:00 listing their overdue tasks and those due in the next 3 days. Nothing is sent to people with nothing due.
        </span>
      </span>
    </label>
  )
}
