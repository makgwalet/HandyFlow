// src/pages/tasks/TaskWatchButton.tsx
//
// Follow a task to be told about its comments. Following is always as yourself.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bell, BellOff } from 'lucide-react'
import { apiClient } from '../../api/client'
import { toast, errorMessage } from '../../store/toast.store'
import { btnSecondary } from './tasks.styles'

interface Watchers { watching: boolean; watchers: { id: string; name: string }[] }

export function TaskWatchButton({ taskId }: { taskId: string }) {
  const qc = useQueryClient()
  const key = ['task-watchers', taskId]
  const q = useQuery<Watchers>({ queryKey: key, queryFn: async () => (await apiClient.get(`/api/v1/tasks/${taskId}/watchers`)).data as Watchers })
  const toggle = useMutation({
    mutationFn: async (follow: boolean) => (follow ? await apiClient.post(`/api/v1/tasks/${taskId}/watch`) : await apiClient.delete(`/api/v1/tasks/${taskId}/watch`)),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
    onError: e => toast.error(errorMessage(e, "Couldn't change whether you follow this task.")),
  })
  if (!q.data) return null
  const { watching, watchers } = q.data
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 12 }}>
      <button type="button" aria-pressed={watching} disabled={toggle.isPending} onClick={() => toggle.mutate(!watching)}
        style={{ ...btnSecondary, padding: '6px 12px', fontSize: 12 }}>
        {watching ? <><BellOff size={13} /> Stop following</> : <><Bell size={13} /> Follow</>}
      </button>
      <span style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>
        {watchers.length === 0 ? 'Nobody is following this task.' : `Following: ${watchers.map(w => w.name).join(', ')}`}
      </span>
    </div>
  )
}
