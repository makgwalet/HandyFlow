// src/pages/tasks/TaskHistory.tsx
//
// The History tab: what has happened to a task, newest first.
import { useQuery } from '@tanstack/react-query'
import { Loader2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { TaskActivity } from './tasks.types'
import { activityLabel } from './tasks.logic'
import { Avatar } from './tasks.ui'

export function TaskHistory({ taskId }: { taskId: string }) {
  const { data = [], isLoading, isError } = useQuery<TaskActivity[]>({
    queryKey: ['task-activity', taskId],
    queryFn: async () => (await apiClient.get(`/api/v1/tasks/${taskId}/activity`)).data ?? [],
  })

  if (isLoading) return <div style={{ textAlign: 'center', padding: 24 }}><Loader2 size={18} /></div>
  if (isError) return <div style={{ fontSize: 13, color: 'var(--hf-danger-text)' }}>The history could not be loaded.</div>
  if (data.length === 0) return <div style={{ textAlign: 'center', padding: '32px 0', color: 'var(--hf-text-disabled)', fontSize: 13 }}>Nothing has been recorded yet.</div>

  return (
    <div>
      {data.map(a => (
        <div key={a.id} style={{ display: 'flex', gap: 10, padding: '10px 4px', borderBottom: '1px solid var(--hf-border-subtle)', fontSize: 13 }}>
          <Avatar name={a.actorName} size={24} />
          <div style={{ flex: 1 }}>
            <div style={{ color: 'var(--hf-text)' }}><strong>{a.actorName}</strong> {activityLabel(a.kind).toLowerCase()}</div>
            {a.detail && <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>{a.detail}</div>}
          </div>
          <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', whiteSpace: 'nowrap' }}>{new Date(a.createdAt).toLocaleString()}</div>
        </div>
      ))}
    </div>
  )
}
