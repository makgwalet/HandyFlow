import { describe, it, expect } from 'vitest'
import { closedModule, moduleOfPath, type MyAccess } from './access'

const access = (...modules: [string, boolean][]): MyAccess =>
  ({ state: 'ACTIVE', accountAccess: 'FULL', stagesOn: false, modules: modules.map(([key, open]) => ({ key, open, readOnly: false })) })

describe('which module a page belongs to', () => {
  it('uses the module registry, whole path segments only', () => {
    expect(moduleOfPath('/fuel/tanks')).toBe('fuel')
    expect(moduleOfPath('/facilitiesmanagement/invoices')).toBe('facilitiesmanagement')
    expect(moduleOfPath('/facilities')).toBe('facilities')
    expect(moduleOfPath('/customers/1')).toBe('crm')
    expect(moduleOfPath('/recurring/new')).toBe('invoicing')
    expect(moduleOfPath('/quotes')).toBe('invoicing')
  })
  it('knows the pages every company has', () => {
    for (const p of ['/billing', '/dashboard', '/settings/users', '/profile', '/control-exceptions']) expect(moduleOfPath(p)).toBeNull()
  })
})

describe('which pages are closed', () => {
  it('closes only a module the server says is closed', () => {
    expect(closedModule('/fuel', access(['fuel', false]))).toBe('fuel')
    expect(closedModule('/fuel', access(['fuel', true]))).toBeNull()
    expect(closedModule('/external-audit', access(['fuel', false]))).toBeNull()
    expect(closedModule('/billing', access(['fuel', false]))).toBeNull()
  })
  it('shows the page when there is no answer: the server still refuses', () => {
    expect(closedModule('/fuel', undefined)).toBeNull()
  })
})
