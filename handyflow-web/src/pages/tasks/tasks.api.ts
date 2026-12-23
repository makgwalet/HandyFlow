// src/pages/tasks/tasks.api.ts
//
// Every request the Tasks pages make, as React Query hooks. Failures are reported with a toast
// (the old page caught errors and showed nothing, so a 403 looked like an empty board).
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { toast, errorMessage } from '../../store/toast.store'
import { applyMove } from './tasks.logic'
import type { Board, BoardAccess, BoardAuditLine, Column, Summary, Task, TaskCategory, UserOption } from './tasks.types'

export const tasksKeys = {
  boards:  ['tasks', 'boards'] as const,
  summary: ['tasks', 'summary'] as const,
  users:   ['tasks', 'users'] as const,
  my:      ['tasks', 'my'] as const,
  board:   (id: string) => ['tasks', 'board', id] as const,
}

/** The API returns at most this many tasks per board load (there is no real paging yet). */
export const BOARD_PAGE_SIZE = 500

export interface BoardTasks { tasks: Task[]; total: number }

// -- Reads ------------------------------------------------------------------

export function useBoards() {
  return useQuery<Board[]>({
    queryKey: tasksKeys.boards,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/boards')).data ?? []) as Board[],
  })
}

export function useSummary() {
  return useQuery<Summary | null>({
    queryKey: tasksKeys.summary,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/summary')).data ?? null) as Summary | null,
    refetchInterval: 60_000,
  })
}

export function useAssignableUsers() {
  return useQuery<UserOption[]>({
    queryKey: tasksKeys.users,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/assignable-users')).data ?? []) as UserOption[],
    staleTime: 5 * 60_000,
  })
}

/**
 * One board's tasks. Polls every 30s (only while the tab is visible) and refetches on window focus,
 * so two people on the same board see each other's changes without reloading.
 */
export function useBoardTasks(boardId: string | null) {
  return useQuery<BoardTasks>({
    queryKey: tasksKeys.board(boardId ?? 'none'),
    enabled: !!boardId,
    refetchInterval: 30_000,
    queryFn: async () => {
      const page = (await apiClient.get(`/api/v1/tasks/boards/${boardId}/tasks?size=${BOARD_PAGE_SIZE}`)).data as
        { content?: Task[]; totalElements?: number } | Task[] | null
      if (Array.isArray(page)) return { tasks: page, total: page.length }
      const tasks = page?.content ?? []
      return { tasks, total: page?.totalElements ?? tasks.length }
    },
  })
}

export function useMyTasks(enabled = true) {
  return useQuery<Task[]>({
    queryKey: tasksKeys.my,
    enabled,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/my')).data ?? []) as Task[],
  })
}

// -- Task writes ------------------------------------------------------------

/** A task edit. Omitted = unchanged. To REMOVE a value, set its clear flag (null does not mean "remove"). */
export interface TaskUpdate {
  title?: string; description?: string; priority?: string; assigneeId?: string
  dueDate?: string; estimatedHours?: number; linkedEntityType?: string; linkedEntityId?: string
  clearAssignee?: boolean; clearDueDate?: boolean; clearDescription?: boolean
  clearEstimatedHours?: boolean; clearLink?: boolean
  tags?: string[]   // sending a list replaces the tags; an empty list removes them all
  recurrenceUnit?: string; recurrenceEvery?: number; clearRecurrence?: boolean
}

export interface NewTask {
  title: string; description?: string; priority?: string; columnId?: string; assigneeId?: string
  dueDate?: string; estimatedHours?: number; linkedEntityType?: string; linkedEntityId?: string
  tags?: string[]
  recurrenceUnit?: string | null; recurrenceEvery?: number | null
}

function useInvalidate(boardId: string | null) {
  const qc = useQueryClient()
  return () => {
    if (boardId) qc.invalidateQueries({ queryKey: tasksKeys.board(boardId) })
    qc.invalidateQueries({ queryKey: tasksKeys.summary })
    qc.invalidateQueries({ queryKey: tasksKeys.my })
  }
}

export function useMoveTask(boardId: string, columns: Column[]) {
  const qc = useQueryClient()
  const invalidate = useInvalidate(boardId)
  return useMutation({
    mutationFn: ({ taskId, columnId, index }: { taskId: string; columnId: string; index: number }) =>
      apiClient.post(`/api/v1/tasks/${taskId}/move`, { columnId, sortOrder: index }),
    onMutate: async ({ taskId, columnId, index }) => {
      await qc.cancelQueries({ queryKey: tasksKeys.board(boardId) })
      const previous = qc.getQueryData<BoardTasks>(tasksKeys.board(boardId))
      if (previous) {
        qc.setQueryData<BoardTasks>(tasksKeys.board(boardId),
          { ...previous, tasks: applyMove(previous.tasks, columns, taskId, columnId, index) })
      }
      return { previous }
    },
    onError: (e, _vars, ctx) => {
      if (ctx?.previous) qc.setQueryData(tasksKeys.board(boardId), ctx.previous)   // put the card back
      toast.error(errorMessage(e, "Couldn't move that task."))
    },
    onSettled: invalidate,
  })
}

export function useCreateTask(boardId: string) {
  const invalidate = useInvalidate(boardId)
  return useMutation({
    mutationFn: (t: NewTask) => apiClient.post(`/api/v1/tasks/boards/${boardId}/tasks`, t),
    onSuccess: invalidate,
    onError: e => toast.error(errorMessage(e, "Couldn't create the task.")),
  })
}

export function useUpdateTask(boardId: string | null) {
  const invalidate = useInvalidate(boardId)
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: TaskUpdate }) => apiClient.put(`/api/v1/tasks/${id}`, data),
    onSuccess: invalidate,
    onError: e => toast.error(errorMessage(e, "Couldn't save your change.")),
  })
}

export function useDeleteTask(boardId: string | null) {
  const invalidate = useInvalidate(boardId)
  return useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/tasks/${id}`),
    onSuccess: () => { invalidate(); toast.success('Task deleted') },
    onError: e => toast.error(errorMessage(e, "Couldn't delete the task.")),
  })
}

export function useCompleteTask(boardId: string | null) {
  const invalidate = useInvalidate(boardId)
  return useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/tasks/${id}/complete`),
    onSuccess: invalidate,
    onError: e => toast.error(errorMessage(e, "Couldn't complete the task.")),
  })
}

// -- Boards and columns (TASKS_ADMIN) ----------------------------------------

export interface ColumnInput {
  name: string; color: string | null; sortOrder: number; isDoneColumn: boolean; category: TaskCategory
}

export function useCreateBoard() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (b: { name: string; description?: string; color?: string }) => apiClient.post('/api/v1/tasks/boards', b),
    onSuccess: () => qc.invalidateQueries({ queryKey: tasksKeys.boards }),
    onError: e => toast.error(errorMessage(e, "Couldn't create the board.")),
  })
}

export function useUpdateBoard(boardId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (b: { name: string; description?: string; color?: string }) => apiClient.put(`/api/v1/tasks/boards/${boardId}`, b),
    onSuccess: () => qc.invalidateQueries({ queryKey: tasksKeys.boards }),
    onError: e => toast.error(errorMessage(e, "Couldn't save the board.")),
  })
}

export function useArchiveBoard(boardId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => apiClient.post(`/api/v1/tasks/boards/${boardId}/archive`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: tasksKeys.boards }); qc.invalidateQueries({ queryKey: tasksKeys.summary }) },
    onError: e => toast.error(errorMessage(e, "Couldn't archive the board.")),
  })
}

/** Column add / edit / delete. Columns come embedded in the boards list, and tasks move when one is deleted. */
export function useColumnMutations(boardId: string) {
  const qc = useQueryClient()
  const refresh = () => {
    qc.invalidateQueries({ queryKey: tasksKeys.boards })
    qc.invalidateQueries({ queryKey: tasksKeys.board(boardId) })
    qc.invalidateQueries({ queryKey: tasksKeys.summary })
  }
  const add = useMutation({
    mutationFn: (c: ColumnInput) => apiClient.post(`/api/v1/tasks/boards/${boardId}/columns`, c),
    onSuccess: refresh,
    onError: e => toast.error(errorMessage(e, "Couldn't add the column.")),
  })
  const update = useMutation({
    mutationFn: ({ id, c }: { id: string; c: ColumnInput }) => apiClient.put(`/api/v1/tasks/boards/${boardId}/columns/${id}`, c),
    onSuccess: refresh,
    onError: e => toast.error(errorMessage(e, "Couldn't save the column.")),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/tasks/boards/${boardId}/columns/${id}`),
    onSuccess: refresh,
    onError: e => toast.error(errorMessage(e, "Couldn't delete the column.")),
  })
  return { add, update, remove }
}

// -- Export -----------------------------------------------------------------

const slug = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '') || 'board'

/** Downloads the board's PDF status report or timesheet CSV. */
export async function downloadBoardExport(boardId: string, kind: 'pdf' | 'timesheet', boardName: string) {
  try {
    const res = await apiClient.get(`/api/v1/tasks/boards/${boardId}/export/${kind}`, { responseType: 'blob' })
    const url = URL.createObjectURL(res.data as Blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `${slug(boardName)}-${kind === 'pdf' ? 'status-report.pdf' : 'timesheet.csv'}`
    document.body.appendChild(a); a.click(); a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    toast.error(errorMessage(e, "Couldn't export the board."))
  }
}

// -- Board access (who can see a board) -------------------------------------

export function useBoardAccess(boardId: string) {
  return useQuery<BoardAccess>({
    queryKey: ['tasks', 'board-access', boardId],
    queryFn: async () => (await apiClient.get(`/api/v1/tasks/boards/${boardId}/access`)).data as BoardAccess,
  })
}

export function useBoardAccessLog(boardId: string) {
  return useQuery<BoardAuditLine[]>({
    queryKey: ['tasks', 'board-access-log', boardId],
    queryFn: async () => ((await apiClient.get(`/api/v1/tasks/boards/${boardId}/access-log`)).data ?? []) as BoardAuditLine[],
  })
}

export function useSaveBoardAccess(boardId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (b: { visibility: 'COMPANY' | 'MEMBERS'; memberIds: string[] }) => apiClient.put(`/api/v1/tasks/boards/${boardId}/access`, b),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tasks', 'board-access', boardId] })
      qc.invalidateQueries({ queryKey: ['tasks', 'board-access-log', boardId] })
      qc.invalidateQueries({ queryKey: tasksKeys.boards })
    },
    onError: e => toast.error(errorMessage(e, "Couldn't save who can see this board.")),
  })
}

export function useTaskSettings(enabled = true) {
  return useQuery<{ dailyDigest: boolean }>({
    queryKey: ['tasks', 'settings'],
    enabled,
    queryFn: async () => (await apiClient.get('/api/v1/tasks/settings')).data as { dailyDigest: boolean },
  })
}

export function useSaveTaskSettings() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (b: { dailyDigest: boolean }) => apiClient.put('/api/v1/tasks/settings', b),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['tasks', 'settings'] }),
    onError: e => toast.error(errorMessage(e, "Couldn't save the Tasks setting.")),
  })
}

export function useTagOptions() {
  return useQuery<string[]>({
    queryKey: ['tasks', 'tags'],
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/tags')).data ?? []) as string[],
    staleTime: 60_000,
  })
}

export interface BulkRequest {
  taskIds: string[]; action: 'ASSIGN' | 'PRIORITY' | 'DUE_DATE' | 'MOVE' | 'ADD_TAG'
  assigneeId?: string | null; priority?: string; dueDate?: string | null; columnId?: string; tag?: string
}
export interface BulkResult { changed: number; failed: { taskId: string; reason: string }[] }

export function useBulkChange(boardId: string | null) {
  const invalidate = useInvalidate(boardId)
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (b: BulkRequest) => (await apiClient.post('/api/v1/tasks/bulk', b)).data as BulkResult,
    onSuccess: () => { invalidate(); qc.invalidateQueries({ queryKey: ['tasks', 'tags'] }) },
    onError: e => toast.error(errorMessage(e, "Couldn't change those tasks.")),
  })
}

export interface SavedFilter { id: string; name: string; filters: string }

export function useSavedFilters(boardId: string | null) {
  return useQuery<SavedFilter[]>({
    queryKey: ['tasks', 'saved-filters', boardId],
    enabled: !!boardId,
    queryFn: async () => ((await apiClient.get(`/api/v1/tasks/boards/${boardId}/filters`)).data ?? []) as SavedFilter[],
  })
}

export function useSaveFilter(boardId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (b: { name: string; filters: string }) => (await apiClient.post(`/api/v1/tasks/boards/${boardId}/filters`, b)).data as SavedFilter,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['tasks', 'saved-filters', boardId] }),
    onError: e => toast.error(errorMessage(e, "Couldn't save this view.")),
  })
}

export function useDeleteSavedFilter(boardId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/tasks/boards/${boardId}/filters/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['tasks', 'saved-filters', boardId] }),
    onError: e => toast.error(errorMessage(e, "Couldn't delete this view.")),
  })
}

// -- Employee link and plan limit (0959) ----------------------------------------

export interface EmployeeLink { taskId: string; employeeId: string | null; employeeName: string | null }
export interface EmployeeOption { id: string; name: string; jobTitle: string | null }
export interface LeaverTask {
  taskId: string; boardId: string | null; boardName: string | null; title: string; status: string; dueDate: string | null
  assigneeId: string | null; employeeId: string; employeeName: string; employeeStatus: string
}
export interface PlanLimit { enforcement: 'OFF' | 'MONITOR' | 'ENFORCE'; userLimit: number | null; used: number; status: 'NO_LIMIT' | 'OK' | 'NEAR' | 'AT_LIMIT' | 'OVER' }

export function useTaskEmployee(taskId: string) {
  return useQuery<EmployeeLink>({
    queryKey: ['tasks', 'employee', taskId],
    queryFn: async () => (await apiClient.get(`/api/v1/tasks/${taskId}/employee`)).data as EmployeeLink,
  })
}

export function useEmployeeOptions(enabled: boolean) {
  return useQuery<EmployeeOption[]>({
    queryKey: ['tasks', 'employee-options'],
    enabled,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/employee-options')).data ?? []) as EmployeeOption[],
  })
}

export function useSetTaskEmployee(taskId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (employeeId: string | null) => apiClient.put(`/api/v1/tasks/${taskId}/employee`, { employeeId }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tasks', 'employee', taskId] })
      qc.invalidateQueries({ queryKey: ['tasks', 'leaver-tasks'] })
    },
    onError: e => toast.error(errorMessage(e, "Couldn't link that employee.")),
  })
}

export function useLeaverTasks(enabled: boolean) {
  return useQuery<LeaverTask[]>({
    queryKey: ['tasks', 'leaver-tasks'],
    enabled,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/leaver-tasks')).data ?? []) as LeaverTask[],
  })
}

export function usePlanLimit() {
  return useQuery<PlanLimit>({
    queryKey: ['tasks', 'plan-limit'],
    queryFn: async () => (await apiClient.get('/api/v1/tasks/plan-limit')).data as PlanLimit,
  })
}

// -- Department and approver (0970 endpoints) -------------------------------------

export interface TaskAssignment { taskId: string; department: string | null; approverId: string | null; approverName: string | null; approvalRequestedAt: string | null }
export interface WaitingTask { taskId: string; boardId: string; title: string; status: string; dueDate: string | null; assigneeId: string | null; requestedAt: string }

export function useTaskAssignment(taskId: string) {
  return useQuery<TaskAssignment>({
    queryKey: ['tasks', 'assignment', taskId],
    queryFn: async () => (await apiClient.get(`/api/v1/tasks/${taskId}/assignment`)).data as TaskAssignment,
  })
}

export function useDepartmentOptions(enabled: boolean) {
  return useQuery<string[]>({
    queryKey: ['tasks', 'department-options'],
    enabled,
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/department-options')).data ?? []) as string[],
  })
}

function useAssignmentMutation<V>(taskId: string, fn: (v: V) => Promise<unknown>, failure: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tasks', 'assignment', taskId] })
      qc.invalidateQueries({ queryKey: ['tasks', 'waiting-for-me'] })
    },
    onError: e => toast.error(errorMessage(e, failure)),
  })
}

export function useSetTaskDepartment(taskId: string) {
  return useAssignmentMutation<string | null>(taskId, department => apiClient.put(`/api/v1/tasks/${taskId}/department`, { department }), "Couldn't set that department.")
}
export function useSetTaskApprover(taskId: string) {
  return useAssignmentMutation<string | null>(taskId, approverId => apiClient.put(`/api/v1/tasks/${taskId}/approver`, { approverId }), "Couldn't set that approver.")
}
export function useRequestApproval(taskId: string) {
  return useAssignmentMutation<void>(taskId, () => apiClient.post(`/api/v1/tasks/${taskId}/request-approval`), "Couldn't ask for approval.")
}

/** The approver sends a task back with a comment (0990). The server clears the request, adds the comment and the history line, and tells the assignee. */
export function useReturnApproval(taskId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (comment: string) => apiClient.post(`/api/v1/tasks/${taskId}/return-approval`, { comment }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tasks', 'assignment', taskId] })
      qc.invalidateQueries({ queryKey: ['tasks', 'waiting-for-me'] })
      qc.invalidateQueries({ queryKey: ['task-activity', taskId] })
      qc.invalidateQueries({ queryKey: ['tasks', 'board'] })
      toast.success('Sent back with your comment.')
    },
    onError: e => toast.error(errorMessage(e, "Couldn't send it back.")),
  })
}

export function useWaitingForMe() {
  return useQuery<WaitingTask[]>({
    queryKey: ['tasks', 'waiting-for-me'],
    queryFn: async () => ((await apiClient.get('/api/v1/tasks/waiting-for-me')).data ?? []) as WaitingTask[],
  })
}
