// The rule behind "no new hand-made tables, pop-ups and browser boxes": handyflow/shared-components. Used by eslint.config.js (a warning in the editor) and
// eslint.shared.config.js (an error in CI, with what was there before in eslint-shared-baseline.json).
const USE = {
  table: 'Use DataGrid for a list, or FactTable for a few lines that are only read (src/components/ui).',
  dialog: 'Use Dialog or ConfirmDialog (src/components/ui): they keep the focus inside, close on Escape and give the focus back.',
  overlay: 'This covers the page by hand. Use Dialog (src/components/ui).',
  box: 'The browser’s {{name}} box blocks the page and cannot be read or styled well. Use ask() or ConfirmDialog for a question, toast for a result, and a message on the page for an error (src/components/ui).',
}
const BOXES = new Set(['alert', 'confirm', 'prompt'])
const textOf = v => v?.type === 'Literal' ? v.value : v?.type === 'JSXExpressionContainer' ? textOf(v.expression) : v?.type === 'TemplateLiteral' && v.quasis.length === 1 ? v.quasis[0].value.cooked : undefined
const attribute = (node, name) => node.attributes.find(a => a.type === 'JSXAttribute' && a.name.name === name)?.value
const prop = (object, name) => object.properties.find(p => p.type === 'Property' && (p.key.name ?? p.key.value) === name)?.value

const rule = {
  meta: { type: 'suggestion', docs: { description: 'Tables, dialogs and messages come from src/components/ui' }, messages: USE, schema: [] },
  create(context) {
    return {
      JSXOpeningElement(node) {
        const name = node.name.type === 'JSXIdentifier' ? node.name.name : ''
        if (!/^[a-z]/.test(name)) return
        if (name === 'table') context.report({ node, messageId: 'table' })
        else if (name === 'dialog' || ['dialog', 'alertdialog'].includes(textOf(attribute(node, 'role')))) context.report({ node, messageId: 'dialog' })
      },
      // { position: 'fixed', inset: 0 }: a backdrop, wherever the style is written.
      ObjectExpression(node) {
        if (textOf(unwrap(prop(node, 'position'))) !== 'fixed') return
        const zero = k => { const v = unwrap(prop(node, k)); return v?.type === 'Literal' && (v.value === 0 || v.value === '0') }
        if (zero('inset') || ['top', 'left', 'right', 'bottom'].every(zero)) context.report({ node, messageId: 'overlay' })
      },
      CallExpression(node) {
        const c = node.callee
        const name = c.type === 'Identifier' ? c.name : c.type === 'MemberExpression' && !c.computed && ['window', 'globalThis', 'self'].includes(c.object.name) ? c.property.name : null
        if (!BOXES.has(name)) return
        // A function of the page with the same name is something else.
        if (c.type === 'Identifier') { for (let s = context.sourceCode.getScope(node); s; s = s.upper) if (s.set.get(name)?.defs.length) return }
        context.report({ node, messageId: 'box', data: { name } })
      },
    }
  },
}
const unwrap = v => v?.type === 'TSAsExpression' ? unwrap(v.expression) : v

/** The shared components themselves draw the table and the dialog. A shell drawer is not a dialog of a page. */
export const SHARED = ['src/components/ui/**']
export default { meta: { name: 'handyflow' }, rules: { 'shared-components': rule } }
