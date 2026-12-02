// A list of company users with tick boxes (used for team members and confidential access lists).
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { toggleId } from './desk.logic'

interface UserOption { id: string; firstName: string; lastName: string }

export function useCompanyUsers() {
  const { data } = useQuery<UserOption[] | { content: UserOption[] }>({
    queryKey: ['desk-company-users'],
    queryFn: async () => (await apiClient.get('/api/v1/identity/users?size=200')).data,
  })
  return Array.isArray(data) ? data : data?.content ?? []
}

export function UserPicker({ selected, onChange, label }: { selected: string[]; onChange: (ids: string[]) => void; label: string }) {
  const users = useCompanyUsers()
  return (
    <div role="group" aria-label={label} style={{ maxHeight: 180, overflowY: 'auto', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '6px 10px' }}>
      {users.length === 0 && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No users found.</div>}
      {users.map(u => (
        <label key={u.id} style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, padding: '3px 0' }}>
          <input type="checkbox" checked={selected.includes(u.id)} onChange={() => onChange(toggleId(selected, u.id))} />
          {u.firstName} {u.lastName}
        </label>
      ))}
    </div>
  )
}
