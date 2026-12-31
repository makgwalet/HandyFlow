// Finds every web call in a folder of TypeScript and says which server address it goes to. Used by check-api-calls.mjs. Reads the source; runs nothing.
//
// An address is worked out from what is written: text, templates, constants (also from another file), small functions that return an address, and helpers that get the address as an
// argument. What is only known at run time is {} in the address. A call whose address cannot be worked out far enough is returned with address null.
import ts from "typescript"
import { existsSync, readFileSync, readdirSync, statSync } from "node:fs"
import { dirname, join, relative, resolve } from "node:path"

const VERBS = new Set(["get", "post", "put", "patch", "delete"])
const HOLE = "{}"
const MANY = 60   // possibilities of one call; more than that is not worked out further

const tests = /\.(test|spec|fixtures)\.tsx?$|[\\/](test|tests|__tests__|__mocks__|e2e|node_modules)[\\/]|[\\/]api[\\/]generated[\\/]/

export function sourceFiles(root) {
  const out = []
  const walk = d => { for (const n of readdirSync(d)) { const p = join(d, n); if (n === "node_modules") continue; if (statSync(p).isDirectory()) walk(p); else if (/\.tsx?$/.test(n) && !/\.d\.ts$/.test(n) && !tests.test(p)) out.push(p) } }
  walk(root)
  return out.sort()
}

export function findCalls(root, files = sourceFiles(root)) {
  const units = new Map()
  const unit = path => {
    if (!units.has(path)) units.set(path, existsSync(path) ? ts.createSourceFile(path, readFileSync(path, "utf8"), ts.ScriptTarget.Latest, true, path.endsWith("x") ? ts.ScriptKind.TSX : ts.ScriptKind.TS) : null)
    return units.get(path)
  }
  files.forEach(unit)

  // ── Names ────────────────────────────────────────────────────────────────
  const declared = new Map()   // source file -> name -> declarations
  const names = sf => {
    if (declared.has(sf)) return declared.get(sf)
    const m = new Map(), add = (n, d) => { if (!m.has(n)) m.set(n, []); m.get(n).push(d) }
    const visit = n => {
      if (ts.isVariableDeclaration(n) && ts.isIdentifier(n.name)) add(n.name.text, n)
      else if (ts.isFunctionDeclaration(n) && n.name) add(n.name.text, n)
      else if (ts.isParameter(n) && ts.isIdentifier(n.name)) add(n.name.text, n)
      else if (ts.isBindingElement(n) && ts.isIdentifier(n.name)) add(n.name.text, n)
      else if (ts.isImportSpecifier(n)) add(n.name.text, n)
      else if (ts.isImportClause(n) && n.name) add(n.name.text, n)
      ts.forEachChild(n, visit)
    }
    visit(sf); declared.set(sf, m); return m
  }
  const fileOf = (from, spec) => {
    const base = spec.startsWith("@/") ? join(root, spec.slice(2)) : spec.startsWith(".") ? resolve(dirname(from), spec) : null
    return base && [base, `${base}.ts`, `${base}.tsx`, join(base, "index.ts"), join(base, "index.tsx")].find(p => existsSync(p) && statSync(p).isFile())
  }
  /** The declaration a name stands for here: the one in the closest block around it, or in the file it is imported from. */
  const lookup = (id, name = id.text) => {
    const sf = id.getSourceFile()
    let best = null, depth = -1
    for (const d of names(sf).get(name) ?? []) {
      let scope = d.parent
      if (ts.isImportSpecifier(d) || ts.isImportClause(d)) scope = sf
      else if (!ts.isParameter(d)) while (scope && !ts.isBlock(scope) && !ts.isSourceFile(scope) && !ts.isFunctionLike(scope) && !ts.isForStatement(scope) && !ts.isForOfStatement(scope)) scope = scope.parent
      if (!scope || id.pos < scope.pos || id.end > scope.end) continue
      let n = 0; for (let p = scope; p; p = p.parent) n++
      if (n > depth) { best = d; depth = n }
    }
    if (best && (ts.isImportSpecifier(best) || ts.isImportClause(best))) {
      const decl = ts.isImportClause(best) ? best.parent : best.parent.parent.parent
      const file = fileOf(sf.fileName, decl.moduleSpecifier.text)
      return file ? exported(file, ts.isImportClause(best) ? "default" : (best.propertyName ?? best.name).text) : null
    }
    return best
  }
  const exported = (file, name, seen = new Set()) => {
    if (seen.has(file)) return null
    seen.add(file)
    const sf = unit(file)
    if (!sf) return null
    const own = (names(sf).get(name) ?? []).find(d => (ts.isVariableDeclaration(d) && ts.isSourceFile(d.parent.parent.parent)) || (ts.isFunctionDeclaration(d) && ts.isSourceFile(d.parent)))
    if (own) return own
    for (const s of sf.statements) {
      if (name === "default" && ts.isExportAssignment(s)) return ts.isIdentifier(s.expression) ? lookup(s.expression) : null
      if (name === "default" && ts.isFunctionDeclaration(s) && s.modifiers?.some(m => m.kind === ts.SyntaxKind.DefaultKeyword)) return s
      if (!ts.isExportDeclaration(s)) continue
      const named = s.exportClause && ts.isNamedExports(s.exportClause) ? s.exportClause.elements.find(e => e.name.text === name) : null
      if (s.exportClause && !named) continue
      if (!s.moduleSpecifier) return named ? lookup(named.propertyName ?? named.name) : null
      const next = fileOf(file, s.moduleSpecifier.text), found = next && exported(next, (named?.propertyName ?? named?.name)?.text ?? name, seen)
      if (found) return found
    }
    return null
  }

  // ── Who calls a helper ───────────────────────────────────────────────────
  let callers = null
  const callsOf = fn => {
    if (!callers) {
      callers = new Map()
      for (const f of files) { const visit = n => { if (ts.isJsxOpeningLikeElement(n) && ts.isIdentifier(n.tagName)) { if (!callers.has(n.tagName.text)) callers.set(n.tagName.text, []); callers.get(n.tagName.text).push(n) } else if (ts.isCallExpression(n)) { const c = ts.isIdentifier(n.expression) ? n.expression : ts.isPropertyAccessExpression(n.expression) ? n.expression.name : null; if (c) { if (!callers.has(c.text)) callers.set(c.text, []); callers.get(c.text).push(n) } } ts.forEachChild(n, visit) }; visit(unit(f)) }
    }
    const holder = ts.isFunctionDeclaration(fn) ? fn : fn.parent
    const name = ts.isFunctionDeclaration(fn) ? fn.name?.text : ts.isVariableDeclaration(holder) && ts.isIdentifier(holder.name) ? holder.name.text : ts.isPropertyAssignment(holder) ? holder.name.getText() : ts.isMethodDeclaration(fn) ? fn.name.getText() : ts.isCallExpression(holder) && ts.isVariableDeclaration(holder.parent) && ts.isIdentifier(holder.parent.name) ? holder.parent.name.text : null
    if (!name) return null
    return (callers.get(name) ?? []).filter(c => {
      if (!ts.isCallExpression(c)) { const d = lookup(c.tagName); return d === holder || d === fn }
      if (ts.isPropertyAccessExpression(c.expression)) return ts.isObjectLiteralExpression(ts.isMethodDeclaration(fn) ? fn.parent : holder.parent ?? fn) && objectOf(c.expression.expression) === (ts.isMethodDeclaration(fn) ? fn.parent : holder.parent)
      const d = lookup(c.expression)
      return d === holder || d === fn || (d && ts.isVariableDeclaration(d) && d === holder.parent)
    })
  }

  // ── What an expression can be ────────────────────────────────────────────
  // A list of texts, with {} for what is not known. null: nothing is known at all.
  const known = new Map()   // declaration -> what it can be
  const declaredAs = (d, depth) => {
    if (ts.isVariableDeclaration(d)) return (d.parent.flags & ts.NodeFlags.Const) && d.initializer ? evaluate(d.initializer, new Map(), depth + 1) : null
    if (!ts.isParameter(d)) return null
    const literal = literals(d.type)
    if (literal) return literal
    const kind = d.type?.kind
    if (kind === ts.SyntaxKind.NumberKeyword || kind === ts.SyntaxKind.BooleanKeyword) return null
    const all = callsOf(d.parent), i = d.parent.parameters.indexOf(d)
    if (!all || all.length === 0) return null
    const out = new Set()
    for (const c of all) { if (!ts.isCallExpression(c)) continue; const v = c.arguments[i] ? evaluate(c.arguments[i], new Map(), depth + 3) : d.initializer ? evaluate(d.initializer, new Map(), depth + 1) : [""]; for (const x of v ?? [HOLE]) out.add(x); if (out.size > MANY * 4) break }
    return [...out]
  }
  const evaluate = (e, bound = new Map(), depth = 0) => {
    if (!e || depth > 14) return null
    const go = (x, b = bound) => evaluate(x, b, depth + 1)
    if (ts.isStringLiteralLike(e)) return [e.text]
    if (ts.isNumericLiteral(e)) return [e.text]
    if (ts.isParenthesizedExpression(e) || ts.isAsExpression(e) || ts.isNonNullExpression(e) || ts.isSatisfiesExpression(e)) return go(e.expression)
    if (ts.isTemplateExpression(e)) {
      let out = [e.head.text]
      for (const s of e.templateSpans) { const v = go(s.expression) ?? [HOLE]; out = out.flatMap(o => v.map(x => o + x + s.literal.text)).slice(0, MANY) }
      return out
    }
    if (ts.isConditionalExpression(e)) {
      const side = answer(e.condition, bound)
      if (side !== null) return go(side ? e.whenTrue : e.whenFalse)
      const a = go(e.whenTrue) ?? [HOLE], b = go(e.whenFalse) ?? [HOLE]; return [...a, ...b].slice(0, MANY)
    }
    if (ts.isBinaryExpression(e)) {
      if (e.operatorToken.kind === ts.SyntaxKind.PlusToken) { const a = go(e.left), b = go(e.right); return a || b ? (a ?? [HOLE]).flatMap(x => (b ?? [HOLE]).map(y => x + y)).slice(0, MANY) : null }
      if ([ts.SyntaxKind.BarBarToken, ts.SyntaxKind.QuestionQuestionToken].includes(e.operatorToken.kind)) { const a = go(e.left), b = go(e.right); if (a?.length && a.every(x => x && !x.startsWith(HOLE))) return a; return a && b ? [...a, ...b] : b?.every(x => x === "") ? [HOLE] : null }
      return null
    }
    if (ts.isIdentifier(e)) {
      if (bound.has(e.text)) return bound.get(e.text)
      const d = lookup(e)
      if (!d) return null
      if (bound.size && ts.isVariableDeclaration(d) && (d.parent.flags & ts.NodeFlags.Const) && d.initializer && !ts.isSourceFile(d.parent.parent.parent)) return go(d.initializer)
      if (known.has(d)) return known.get(d)
      known.set(d, null)   // a name that needs itself
      const v = declaredAs(d, depth)
      known.set(d, v)
      return v
    }
    if (ts.isPropertyAccessExpression(e) || ts.isElementAccessExpression(e)) {
      const o = objectOf(e.expression)
      if (!o) return null
      const key = ts.isPropertyAccessExpression(e) ? e.name.text : ts.isStringLiteralLike(e.argumentExpression) ? e.argumentExpression.text : null
      const props = o.properties.filter(p => ts.isPropertyAssignment(p) && (key === null || p.name.getText().replace(/['"]/g, "") === key))
      const all = props.map(p => go(p.initializer, new Map()))
      return props.length && all.every(Boolean) ? all.flat().slice(0, MANY) : null
    }
    if (ts.isCallExpression(e)) {
      if (ts.isPropertyAccessExpression(e.expression) && ["toString", "trim", "toLowerCase", "toUpperCase"].includes(e.expression.name.text)) return null
      const f = functionOf(e.expression)
      const body = f && (ts.isBlock(f.body) ? f.body.statements.length && ts.isReturnStatement(f.body.statements.at(-1)) ? f.body.statements.at(-1).expression : null : f.body)
      if (!body) return null
      const b = new Map()
      f.parameters.forEach((p, i) => { if (ts.isIdentifier(p.name)) b.set(p.name.text, (e.arguments[i] ? go(e.arguments[i]) : p.initializer ? go(p.initializer, new Map()) : null) ?? [HOLE]) })
      return go(body, b)
    }
    return null
  }
  const literals = t => t && ts.isUnionTypeNode(t) && t.types.every(x => ts.isLiteralTypeNode(x) && ts.isStringLiteral(x.literal)) ? t.types.map(x => x.literal.text) : t && ts.isLiteralTypeNode(t) && ts.isStringLiteral(t.literal) ? [t.literal.text] : null
  const plain = e => { while (e && (ts.isAsExpression(e) || ts.isParenthesizedExpression(e) || ts.isSatisfiesExpression(e))) e = e.expression; return e }
  const objectOf = e => { if (!ts.isIdentifier(e)) return null; const d = lookup(e), o = d && (ts.isVariableDeclaration(d) || ts.isParameter(d) || ts.isBindingElement(d)) ? plain(d.initializer) : null; if (o && ts.isIdentifier(o)) return objectOf(o); return o && ts.isObjectLiteralExpression(o) ? o : null }
  const functionOf = e => {
    if (ts.isIdentifier(e)) { const d = lookup(e); const i = d && ts.isVariableDeclaration(d) ? plain(d.initializer) : d; return i && (ts.isArrowFunction(i) || ts.isFunctionDeclaration(i) || ts.isFunctionExpression(i)) && i.body ? i : null }
    if (ts.isPropertyAccessExpression(e)) { const p = objectOf(e.expression)?.properties.find(x => x.name?.getText() === e.name.text), i = p && ts.isPropertyAssignment(p) ? plain(p.initializer) : p; return i && (ts.isArrowFunction(i) || ts.isMethodDeclaration(i)) && i.body ? i : null }
    return null
  }

  /** The function whose arguments decide the address: the one around the call that has a name and is called. */
  const helper = parts => {
    let found = null
    const seen = new Set()
    const visit = n => {
      if (found) return
      if (ts.isIdentifier(n) && !(ts.isPropertyAccessExpression(n.parent) && n.parent.name === n)) {
        let d = lookup(n)
        if (d && ts.isVariableDeclaration(d) && (d.parent.flags & ts.NodeFlags.Const) && d.initializer && !ts.isSourceFile(d.parent.parent.parent) && !seen.has(d)) { seen.add(d); visit(d.initializer) }
        if (d && ts.isBindingElement(d)) d = d.parent.parent
        if (d && ts.isParameter(d) && !literals(d.type) && callsOf(d.parent)?.length) found = d.parent
      }
      ts.forEachChild(n, visit)
    }
    parts.forEach(visit)
    return found
  }
  /** What the arguments of a call can be, by the names they have in the function. */
  const given = (fn, call) => {
    const b = new Map()
    if (!ts.isCallExpression(call)) {   // <Panel base={...} />
      const p = fn.parameters[0]
      if (p && ts.isObjectBindingPattern(p.name)) for (const el of p.name.elements) {
        const at = call.attributes.properties.find(x => ts.isJsxAttribute(x) && x.name.getText() === (el.propertyName ?? el.name).getText()), v = at?.initializer
        b.set(el.name.getText(), (v ? evaluate(ts.isJsxExpression(v) ? v.expression : v) : el.initializer ? evaluate(el.initializer) : null) ?? [HOLE])
      }
      return b
    }
    fn.parameters.forEach((p, i) => {
      const a = call.arguments[i]
      if (ts.isIdentifier(p.name)) b.set(p.name.text, (a ? evaluate(a) : p.initializer ? evaluate(p.initializer) : [""]) ?? [HOLE])
      else if (ts.isObjectBindingPattern(p.name)) for (const el of p.name.elements) {
        const o = a && plain(a), key = (el.propertyName ?? el.name).getText(), prop = o && ts.isObjectLiteralExpression(o) ? o.properties.find(x => x.name?.getText() === key) : null
        b.set(el.name.getText(), (prop && ts.isPropertyAssignment(prop) ? evaluate(prop.initializer) : prop && ts.isShorthandPropertyAssignment(prop) ? evaluate(prop.name) : el.initializer ? evaluate(el.initializer) : null) ?? [HOLE])
      }
    })
    return b
  }
  /** kind === "universe" where kind is known: yes or no. null: not known. */
  const answer = (q, b) => {
    if (!ts.isBinaryExpression(q) || q.operatorToken.kind !== ts.SyntaxKind.EqualsEqualsEqualsToken || !ts.isIdentifier(q.left) || !b.has(q.left.text)) return null
    const left = b.get(q.left.text), right = evaluate(q.right)
    if (right?.length !== 1 || left.some(x => x.includes(HOLE))) return null
    return left.every(x => x === right[0]) ? true : left.every(x => x !== right[0]) ? false : null
  }
  /** False when the call stands behind a question like method === "delete" that these arguments answer with no. */
  const reached = (n, b) => {
    for (let c = n, p = n.parent; p && !ts.isFunctionLike(p); c = p, p = p.parent) {
      const [q, yes, no] = ts.isConditionalExpression(p) ? [p.condition, p.whenTrue, p.whenFalse] : ts.isIfStatement(p) ? [p.expression, p.thenStatement, p.elseStatement] : []
      if (!q || (c !== yes && c !== no)) continue
      const yesNo = answer(q, b)
      if (yesNo !== null && yesNo !== (c === yes)) return false
    }
    return true
  }
  /** What a client puts in front of each address: the baseURL it was made with, without the host. */
  const baseOf = e => {
    const d = ts.isIdentifier(e) ? lookup(e) : null, made = d && ts.isVariableDeclaration(d) ? plain(d.initializer) : null
    if (!made || !ts.isCallExpression(made)) return ""
    const o = made.arguments[0] && plain(made.arguments[0]), p = o && ts.isObjectLiteralExpression(o) ? o.properties.find(x => x.name?.getText() === "baseURL") : null
    return (p && ts.isPropertyAssignment(p) && evaluate(p.initializer)?.map(a => clean(a)).find(Boolean)) || ""
  }

  // ── The calls ────────────────────────────────────────────────────────────
  const calls = []
  for (const f of files) {
    const sf = unit(f), used = new Set()
    const at = n => ({ file: relative(root, f).replaceAll("\\", "/"), line: sf.getLineAndCharacterOfPosition(n.getStart()).line + 1 })
    const note = (n, verb, arg, client) => {
      mark(arg)
      const base = client ? baseOf(client) : "", text = arg.getText().slice(0, 120)
      const add = (where, v, all, others = []) => {
        let ours = [...new Set((all ?? []).map(a => clean(a, base)).filter(a => a !== null))]
        if (ours.some(a => !a.includes("//"))) ours = ours.filter(a => !a.includes("//"))   // an empty id is not asked for
        if (ours.length === 0) calls.push({ ...where, verb: v, address: null, text })
        for (const a of ours) calls.push({ ...where, verb: v, ...(others.length ? { verbs: [v, ...others] } : {}), address: a, text })
      }
      const verbs = b => typeof verb === "string" ? [verb] : (evaluate(verb, b) ?? ["any"]).map(v => VERBS.has(v.toLowerCase()) ? v.toLowerCase() : "any")
      // A helper that gets the address, or a part of it: one call for each place that uses the helper, with what is given there.
      const fn = helper([arg, ...(typeof verb === "string" ? [] : [verb])]), uses = fn && callsOf(fn)
      if (uses?.length) {
        for (const u of uses) {
          const b = given(fn, u), us = u.getSourceFile(), where = { file: relative(root, us.fileName).replaceAll("\\", "/"), line: us.getLineAndCharacterOfPosition(u.getStart()).line + 1 }
          const vs = [...new Set(verbs(b))]
          if (reached(n, b)) add(where, vs[0], evaluate(arg, b), vs.slice(1))
        }
        return
      }
      const only = plain(arg)
      if (ts.isIdentifier(only)) { const d = lookup(only); if (d && (ts.isParameter(d) || ts.isBindingElement(d)) && !evaluate(only)) return }   // passes on a whole address: whoever gives it is looked at there
      const vs = [...new Set(verbs())]
      add(at(n), vs[0], evaluate(arg), vs.slice(1))
    }
    const mark = n => { used.add(n); ts.forEachChild(n, mark) }
    const visit = n => {
      if (ts.isCallExpression(n) && n.arguments.length > 0) {
        const c = n.expression, arg = n.arguments[0]
        if (ts.isPropertyAccessExpression(c) && VERBS.has(c.name.text) && isClient(c.expression, lookup)) { if (functionOf(c)) mark(arg); else note(n, c.name.text, arg, c.expression) }
        else if (ts.isElementAccessExpression(c) && isClient(c.expression, lookup)) note(n, c.argumentExpression, arg, c.expression)
        else if (ts.isIdentifier(c) && (c.text === "fetch" || c.text === "api" || c.text === "request")) {
          const o = n.arguments[1] && ts.isObjectLiteralExpression(n.arguments[1]) ? n.arguments[1] : null, m = o?.properties.find(p => p.name?.getText() === "method")
          const v = m && ts.isPropertyAssignment(m) ? evaluate(m.initializer)?.[0]?.toLowerCase() : n.arguments[1] && (!o || m || o.properties.some(ts.isSpreadAssignment)) ? "any" : "get"
          if (evaluate(arg)?.some(a => clean(a) !== null)) note(n, VERBS.has(v) ? v : "any", arg)
        }
      }
      ts.forEachChild(n, visit)
    }
    visit(sf)
    // Addresses that are handed to something else: a helper of ours, a link, a list. The verb is not known there.
    const rest = n => {
      if (used.has(n)) return
      if ((ts.isStringLiteralLike(n) || ts.isTemplateExpression(n)) && !ts.isImportDeclaration(n.parent) && !ts.isLiteralTypeNode(n.parent)) {
        const all = [...new Set(evaluate(n)?.map(a => clean(a)).filter(a => a !== null) ?? [])]
        if (all.length) calls.push({ ...at(n), verb: "any", address: all[0], or: all.slice(1), text: n.getText().slice(0, 120), start: startsAnAddress(n) })
        return
      }
      ts.forEachChild(n, rest)
    }
    rest(sf)
  }
  return calls
}

/** apiClient, a portal's client, or anything made with axios.create or named like a client. Not a Map, a Set or a form. */
function isClient(e, lookup) {
  while (ts.isNonNullExpression(e) || ts.isParenthesizedExpression(e)) e = e.expression
  const name = ts.isIdentifier(e) ? e.text : ts.isPropertyAccessExpression(e) ? e.name.text : ts.isCallExpression(e) ? "client" : ""
  if (/^(apiClient|api|http|axios)$|(client|http|api)$/i.test(name) && !/^queryClient$/i.test(name)) return !(ts.isIdentifier(e) && isMap(lookup(e)))
  return false
}
const isMap = d => !!d && ts.isVariableDeclaration(d) && !!d.initializer && ts.isNewExpression(d.initializer)

/** The first part of longer addresses: a constant, or an argument to something that adds the rest. */
const startsAnAddress = n => { let p = n.parent; while (p && (ts.isAsExpression(p) || ts.isParenthesizedExpression(p) || ts.isConditionalExpression(p))) p = p.parent; return !!p && (ts.isVariableDeclaration(p) || ts.isPropertyAssignment(p) || ts.isCallExpression(p) || ts.isBinaryExpression(p) || ts.isArrowFunction(p) || ts.isReturnStatement(p) || ts.isJsxExpression(p)) }

/** The path of an address on our server, without its host and its question mark. null: not one. */
function clean(a, base = "") {
  const i = a.indexOf("/api/"), path = i === 0 || (i > 0 && /^(\{\}|https?:\/\/[^/]+)$/.test(a.slice(0, i))) ? a.slice(i) : base && a.startsWith("/") ? base + a : null
  return path && (path.split(/[?#&]/)[0].replace(/\/+$/, "") || null)
}
