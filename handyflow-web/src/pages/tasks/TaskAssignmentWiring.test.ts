import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'

const read = (f: string) => readFileSync(`src/pages/tasks/${f}`, 'utf8')

describe('department and approver wiring', () => {
  it('the task detail shows the panel with the right rights', () => {
    const s = read('TaskDetailModal.tsx')
    expect(s).toContain('<TaskAssignmentPanel taskId={task.id} assigneeId={task.assigneeId} users={users} canEdit={(canManage || canAdmin) && !readOnly}')
    expect(s).toContain('mayWork={canComplete ?? !readOnly} finished={!!task.completedAt} isAdmin={canAdmin}')
  })
  it('Tasks home lists what waits for me, next to the plan limit banner', () => {
    const s = read('TasksPage.tsx')
    expect(s).toContain("<WaitingForMePanel onOpenTask={t => setUrl({ board: t.boardId, task: t.id }, true)} />")
    expect(s.indexOf('<PlanLimitBanner />')).toBeLessThan(s.indexOf('<WaitingForMePanel'))
  })
  it('the hooks call the 0970 endpoints', () => {
    const s = read('tasks.api.ts')
    for (const u of ['`/api/v1/tasks/${taskId}/assignment`', "'/api/v1/tasks/department-options'", '`/api/v1/tasks/${taskId}/department`, { department }',
      '`/api/v1/tasks/${taskId}/approver`, { approverId }', '`/api/v1/tasks/${taskId}/request-approval`', "'/api/v1/tasks/waiting-for-me'"]) expect(s).toContain(u)
  })
  it('a change refreshes the task and the waiting list', () => {
    const s = read('tasks.api.ts')
    expect(s).toContain("qc.invalidateQueries({ queryKey: ['tasks', 'assignment', taskId] })")
    expect(s).toContain("qc.invalidateQueries({ queryKey: ['tasks', 'waiting-for-me'] })")
  })
  it('only managers fetch the department list', () => {
    expect(read('TaskAssignmentPanel.tsx')).toContain('useDepartmentOptions(canEdit)')
  })
})
