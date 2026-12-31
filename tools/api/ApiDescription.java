import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;

import javax.lang.model.element.Modifier;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.*;

/**
 * Writes the API description (OpenAPI 3.1) from the controllers in the server's source. Uses the Java compiler's own parser and nothing else, so it needs no Maven, database or running
 * server:  java tools/api/ApiDescription.java platform/src/main/java openapi.json
 * <p>ApiDescriptionMatchesTheServerTest starts the application and compares its real addresses with this, so the two cannot drift apart.
 */
public class ApiDescription {

    record Src(CompilationUnitTree unit, String pkg) {}
    record Type(String fqn, ClassTree tree, Src src, Type outer) {}

    final Map<String, Type> types = new TreeMap<>();
    final Map<String, Object> schemas = new TreeMap<>();
    final Map<String, Map<String, Object>> paths = new TreeMap<>();
    int endpoints;

    public static void main(String[] a) throws Exception {
        if (a.length != 2) throw new IllegalArgumentException("usage: ApiDescription <source folder> <output file>");
        ApiDescription d = new ApiDescription();
        d.read(Path.of(a[0]));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("openapi", "3.1.0");
        out.put("info", Map.of("title", "HandyFlow", "version", "source"));
        out.put("paths", d.paths);
        out.put("components", Map.of("schemas", d.schemas));
        Path to = Path.of(a[1]);
        if (to.getParent() != null) Files.createDirectories(to.getParent());
        Files.writeString(to, json(out, new StringBuilder(), "").append('\n'));
        System.out.println(d.endpoints + " endpoints on " + d.paths.size() + " addresses, " + d.schemas.size() + " types");
    }

    void read(Path root) throws Exception {
        List<Path> files;
        try (Stream<Path> s = Files.walk(root)) { files = s.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("A JDK is needed, not only a JRE");
        List<String> problems = new ArrayList<>();
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, java.nio.charset.StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> sources = fm.getJavaFileObjectsFromPaths(files);
            JavacTask task = (JavacTask) compiler.getTask(null, fm, m -> { if (m.getKind() == javax.tools.Diagnostic.Kind.ERROR) problems.add(m.toString()); }, List.of("-proc:none"), null, sources);
            for (CompilationUnitTree u : task.parse()) {
                Src src = new Src(u, u.getPackageName() == null ? "" : u.getPackageName().toString());
                for (Tree t : u.getTypeDecls()) if (t instanceof ClassTree c) index(c, src, null);
            }
        }
        if (!problems.isEmpty()) throw new IllegalStateException("Java that cannot be read: " + problems.get(0));
        for (Type t : List.copyOf(types.values())) if (has(t.tree, "RestController") || has(t.tree, "Controller")) controller(t);
    }

    void index(ClassTree c, Src src, Type outer) {
        String fqn = (outer == null ? (src.pkg.isEmpty() ? "" : src.pkg + ".") : outer.fqn + ".") + c.getSimpleName();
        Type t = new Type(fqn, c, src, outer);
        types.put(fqn, t);
        for (Tree m : c.getMembers()) if (m instanceof ClassTree inner) index(inner, src, t);
    }

    // ── Controllers ──────────────────────────────────────────────────────────

    static final Map<String, String> VERBS = Map.of("GetMapping", "get", "PostMapping", "post", "PutMapping", "put", "PatchMapping", "patch", "DeleteMapping", "delete");

    void controller(Type t) {
        AnnotationTree onClass = find(t.tree.getModifiers(), "RequestMapping");
        List<String> bases = onClass == null ? List.of("") : pathsOf(onClass, t);
        for (Tree member : t.tree.getMembers()) {
            if (!(member instanceof MethodTree m)) continue;
            for (AnnotationTree a : m.getModifiers().getAnnotations()) {
                String name = simple(a.getAnnotationType().toString());
                List<String> verbs;
                if (VERBS.containsKey(name)) verbs = List.of(VERBS.get(name));
                else if (name.equals("RequestMapping")) {
                    ExpressionTree method = argument(a, "method");
                    verbs = method == null ? List.copyOf(VERBS.values()) : each(method).stream().map(e -> simple(e.toString()).toLowerCase(Locale.ROOT)).toList();
                } else continue;
                for (String base : bases) for (String path : pathsOf(a, t)) for (String verb : verbs) endpoint(t, m, verb, join(base, path));
            }
        }
    }

    void endpoint(Type t, MethodTree m, String verb, String path) {
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("operationId", t.tree.getSimpleName() + "." + m.getName());
        List<Object> params = new ArrayList<>();
        for (VariableTree p : m.getParameters()) {
            for (String[] kind : new String[][]{{"PathVariable", "path"}, {"RequestParam", "query"}, {"RequestHeader", "header"}}) {
                AnnotationTree a = find(p.getModifiers(), kind[0]);
                if (a == null) continue;
                ExpressionTree named = argument(a, "value"); if (named == null) named = argument(a, "name");
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("name", named == null ? p.getName().toString() : text(named, t));
                one.put("in", kind[1]);
                boolean optional = "false".equals(String.valueOf(argument(a, "required"))) || argument(a, "defaultValue") != null || p.getType().toString().startsWith("Optional");
                one.put("required", kind[1].equals("path") || !optional);
                one.put("schema", schema(p.getType(), t, Map.of()));
                params.add(one);
            }
            if (find(p.getModifiers(), "RequestBody") != null)
                op.put("requestBody", Map.of("content", Map.of("application/json", Map.of("schema", schema(p.getType(), t, Map.of())))));
        }
        if (!params.isEmpty()) op.put("parameters", params);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("description", "OK");
        if (m.getReturnType() != null && !m.getReturnType().toString().equals("void")) answer.put("content", Map.of("application/json", Map.of("schema", schema(m.getReturnType(), t, Map.of()))));
        op.put("responses", Map.of("200", answer));
        Object before = paths.computeIfAbsent(path, k -> new TreeMap<>()).put(verb, op);
        // The same address may be there twice, told apart by its parameters or content type. Both are one address for whoever calls it.
        if (before == null) endpoints++;
    }

    List<String> pathsOf(AnnotationTree a, Type t) {
        ExpressionTree e = argument(a, "value");
        if (e == null) e = argument(a, "path");
        return e == null ? List.of("") : each(e).stream().map(x -> text(x, t)).toList();
    }

    static String join(String base, String path) {
        String p = (base.isEmpty() || base.startsWith("/") ? base : "/" + base) + (path.isEmpty() || path.startsWith("/") ? path : "/" + path);
        p = p.replaceAll("//+", "/").replaceAll("\\{(\\w+):[^/]*\\}", "{$1}");
        return p.length() > 1 && p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }

    // ── Annotations and constants ────────────────────────────────────────────

    static boolean has(ClassTree c, String annotation) { return find(c.getModifiers(), annotation) != null; }

    static AnnotationTree find(ModifiersTree m, String name) {
        for (AnnotationTree a : m.getAnnotations()) if (simple(a.getAnnotationType().toString()).equals(name)) return a;
        return null;
    }

    static ExpressionTree argument(AnnotationTree a, String name) {
        for (ExpressionTree e : a.getArguments()) {
            if (e instanceof AssignmentTree s) { if (s.getVariable().toString().equals(name)) return s.getExpression(); }
            else if (name.equals("value")) return e;
        }
        return null;
    }

    static List<? extends ExpressionTree> each(ExpressionTree e) { return e instanceof NewArrayTree n ? n.getInitializers() : List.of(e); }

    static String simple(String name) { return name.substring(name.lastIndexOf('.') + 1); }

    /** A string, also when it is made of constants. */
    String text(ExpressionTree e, Type at) {
        if (e instanceof LiteralTree l) return String.valueOf(l.getValue());
        if (e instanceof ParenthesizedTree p) return text(p.getExpression(), at);
        if (e instanceof BinaryTree b && b.getKind() == Tree.Kind.PLUS) return text(b.getLeftOperand(), at) + text(b.getRightOperand(), at);
        String name = simple(e.toString());
        Type owner = e instanceof MemberSelectTree s ? resolve(s.getExpression().toString(), at) : null;
        for (Type t = owner != null ? owner : at; t != null; t = t.outer)
            for (Tree m : t.tree.getMembers())
                if (m instanceof VariableTree v && v.getName().contentEquals(name) && v.getInitializer() != null) return text(v.getInitializer(), t);
        if (owner == null) for (ImportTree i : at.src.unit.getImports()) {
            if (!i.isStatic()) continue;
            String q = i.getQualifiedIdentifier().toString();
            Type from = types.get(q.substring(0, q.lastIndexOf('.')));
            if (from != null && (q.endsWith("." + name) || q.endsWith(".*")))
                for (Tree m : from.tree.getMembers()) if (m instanceof VariableTree v && v.getName().contentEquals(name)) return text(v.getInitializer(), from);
        }
        if (name.endsWith("_VALUE") || name.equals("AUTHORIZATION")) return name;   // Spring's own
        throw new IllegalStateException("Cannot read the text " + e + " in " + at.fqn);
    }

    // ── Types ────────────────────────────────────────────────────────────────

    Type resolve(String name, Type at) {
        if (types.containsKey(name)) return types.get(name);
        String first = name.contains(".") ? name.substring(0, name.indexOf('.')) : name, rest = name.substring(first.length());
        for (Type t = at; t != null; t = t.outer) {
            Type found = types.get(t.fqn + "." + name);
            if (found != null) return found;
            if (t.tree.getSimpleName().contentEquals(first) && types.containsKey(t.fqn + rest)) return types.get(t.fqn + rest);
        }
        List<String> stars = new ArrayList<>(List.of(at.src.pkg));
        for (ImportTree i : at.src.unit.getImports()) {
            String q = i.getQualifiedIdentifier().toString();
            if (q.endsWith("." + first)) return types.get(q + rest);
            if (q.endsWith(".*")) stars.add(q.substring(0, q.length() - 2));
        }
        for (String s : stars) if (types.containsKey(s + "." + name)) return types.get(s + "." + name);
        return null;
    }

    static final Set<String> WHOLE = Set.of("int", "Integer", "long", "Long", "short", "Short", "byte", "Byte", "BigInteger", "AtomicInteger", "AtomicLong"),
            NUMBER = Set.of("double", "Double", "float", "Float", "BigDecimal", "Number"),
            TEXT = Set.of("String", "UUID", "Instant", "LocalDate", "LocalDateTime", "LocalTime", "OffsetDateTime", "ZonedDateTime", "YearMonth", "Year", "Duration", "Period", "ZoneId", "Date", "Timestamp", "URI", "URL", "CharSequence", "char", "Character", "Locale", "Currency", "DayOfWeek", "Month"),
            LISTS = Set.of("List", "Set", "Collection", "Iterable", "SortedSet", "LinkedHashSet", "ArrayList", "HashSet", "TreeSet"),
            MAPS = Set.of("Map", "HashMap", "LinkedHashMap", "TreeMap", "SortedMap", "EnumMap"),
            THROUGH = Set.of("ResponseEntity", "Optional", "HttpEntity", "Callable", "CompletableFuture", "DeferredResult");

    /** @param bound what the type variables of a generic type stand for */
    Map<String, Object> schema(Tree tree, Type at, Map<String, Map<String, Object>> bound) {
        if (tree instanceof AnnotatedTypeTree a) return schema(a.getUnderlyingType(), at, bound);
        if (tree instanceof ArrayTypeTree a) return a.getType().toString().equals("byte") ? of("string", "binary") : list(schema(a.getType(), at, bound));
        if (tree instanceof WildcardTree w) return w.getBound() == null ? Map.of() : schema(w.getBound(), at, bound);
        List<? extends Tree> args = List.of();
        String name = tree.toString();
        if (tree instanceof ParameterizedTypeTree p) { args = p.getTypeArguments(); name = p.getType().toString(); }
        if (bound.containsKey(name)) return bound.get(name);
        String s = simple(name);
        Type mine = resolve(name, at);
        if (mine == null) {
            if (WHOLE.contains(s)) return of("integer", null);
            if (NUMBER.contains(s)) return of("number", null);
            if (s.equalsIgnoreCase("boolean") || s.equals("AtomicBoolean")) return of("boolean", null);
            if (TEXT.contains(s)) return of("string", switch (s) { case "UUID" -> "uuid"; case "LocalDate" -> "date"; case "Instant", "LocalDateTime", "OffsetDateTime", "ZonedDateTime" -> "date-time"; default -> null; });
            if (LISTS.contains(s)) return list(args.isEmpty() ? Map.of() : schema(args.get(0), at, bound));
            if (MAPS.contains(s)) return new TreeMap<>(Map.of("type", "object", "additionalProperties", args.size() < 2 ? Map.of() : schema(args.get(1), at, bound)));
            if (THROUGH.contains(s)) return args.isEmpty() ? Map.of() : schema(args.get(0), at, bound);
            if (s.equals("Page") || s.equals("PageImpl") || s.equals("Slice")) return page(args.isEmpty() ? Map.of() : schema(args.get(0), at, bound));
            return Map.of();   // not ours, or anything: Object, Resource, StreamingResponseBody
        }
        List<Map<String, Object>> given = new ArrayList<>();
        for (Tree a : args) given.add(schema(a, at, bound));
        return reference(mine, given);
    }

    private Map<String, Object> reference(Type t, List<Map<String, Object>> args) {
        String key = t.fqn.replaceFirst("^za\\.co\\.handyflow\\.platform\\.", "");
        if (!args.isEmpty()) key += "_" + args.stream().map(a -> json(a, new StringBuilder(), "").toString().replace("#/components/schemas/", "").replaceAll("[^A-Za-z0-9.]+", "_").replaceAll("^_|_$", "")).collect(Collectors.joining("_"));
        if (!schemas.containsKey(key)) {
            schemas.put(key, Map.of());   // a type that holds itself
            Map<String, Map<String, Object>> bound = new HashMap<>();
            for (int i = 0; i < t.tree.getTypeParameters().size(); i++) bound.put(t.tree.getTypeParameters().get(i).getName().toString(), i < args.size() ? args.get(i) : Map.of());
            schemas.put(key, describe(t, bound));
        }
        return new TreeMap<>(Map.of("$ref", "#/components/schemas/" + key));
    }

    private Map<String, Object> describe(Type t, Map<String, Map<String, Object>> bound) {
        if (t.tree.getKind() == Tree.Kind.ENUM) {
            for (Tree m : t.tree.getMembers()) if (m instanceof MethodTree f && find(f.getModifiers(), "JsonValue") != null) return of("string", null);
            List<Object> names = new ArrayList<>();
            for (Tree m : t.tree.getMembers()) if (m instanceof VariableTree v && v.getType().toString().equals(t.tree.getSimpleName().toString()) && v.getInitializer() instanceof NewClassTree) names.add(v.getName().toString());
            Map<String, Object> e = of("string", null); e.put("enum", names); return e;
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        List<Object> always = new ArrayList<>();
        properties(t, bound, fields, always);
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("type", "object");
        o.put("properties", fields);
        if (!always.isEmpty()) o.put("required", always);
        return o;
    }

    private void properties(Type t, Map<String, Map<String, Object>> bound, Map<String, Object> fields, List<Object> always) {
        if (t.tree.getExtendsClause() != null) {
            String parent = t.tree.getExtendsClause() instanceof ParameterizedTypeTree p ? p.getType().toString() : t.tree.getExtendsClause().toString();
            Type up = resolve(parent, t);
            if (up != null) properties(up, Map.of(), fields, always);
        }
        AnnotationTree include = find(t.tree.getModifiers(), "JsonInclude");
        boolean leavesOut = include != null && !include.toString().contains("ALWAYS");
        boolean record = t.tree.getKind() == Tree.Kind.RECORD, lombok = has(t.tree, "Getter") || has(t.tree, "Data") || has(t.tree, "Value"), iface = t.tree.getKind() == Tree.Kind.INTERFACE;
        Consumer<Object[]> add = p -> {
            String name = (String) p[0]; Tree type = (Tree) p[1]; ModifiersTree mods = (ModifiersTree) p[2];
            if (find(mods, "JsonIgnore") != null) { fields.remove(name); always.remove(name); return; }
            AnnotationTree named = find(mods, "JsonProperty"), inc = find(mods, "JsonInclude");
            ExpressionTree as = named == null ? null : argument(named, "value");
            String key = as == null ? name : text(as, t);
            Map<String, Object> s = schema(type, t, bound);
            boolean plain = type instanceof PrimitiveTypeTree;
            fields.put(key, plain ? s : nullable(s));
            if (!(leavesOut && !plain) && !(inc != null && !inc.toString().contains("ALWAYS")) && !always.contains(key)) always.add(key);
        };
        for (Tree m : t.tree.getMembers()) {
            if (m instanceof VariableTree v && !v.getModifiers().getFlags().contains(Modifier.STATIC)
                    && (record || lombok || find(v.getModifiers(), "Getter") != null || v.getModifiers().getFlags().contains(Modifier.PUBLIC))) add.accept(new Object[]{v.getName().toString(), v.getType(), v.getModifiers()});
        }
        for (Tree m : t.tree.getMembers()) {
            if (!(m instanceof MethodTree g) || !g.getParameters().isEmpty() || g.getReturnType() == null || g.getModifiers().getFlags().contains(Modifier.STATIC)) continue;
            String n = g.getName().toString(), type = g.getReturnType().toString();
            if (type.equals("void") || !(iface || g.getModifiers().getFlags().contains(Modifier.PUBLIC))) continue;
            String prop = n.length() > 3 && n.startsWith("get") && Character.isUpperCase(n.charAt(3)) ? n.substring(3) : n.length() > 2 && n.startsWith("is") && Character.isUpperCase(n.charAt(2)) && type.equalsIgnoreCase("boolean") ? n.substring(2) : null;
            if (prop != null) add.accept(new Object[]{Character.toLowerCase(prop.charAt(0)) + prop.substring(1), g.getReturnType(), g.getModifiers()});
            else if (find(g.getModifiers(), "JsonProperty") != null) add.accept(new Object[]{n, g.getReturnType(), g.getModifiers()});
        }
    }

    static Map<String, Object> of(String type, String format) { Map<String, Object> m = new LinkedHashMap<>(); m.put("type", type); if (format != null) m.put("format", format); return m; }
    static Map<String, Object> list(Map<String, Object> item) { return new TreeMap<>(Map.of("type", "array", "items", item)); }
    static Map<String, Object> nullable(Map<String, Object> s) { return s.isEmpty() ? s : new TreeMap<>(Map.of("anyOf", List.of(s, of("null", null)))); }

    static Map<String, Object> page(Map<String, Object> item) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("content", list(item));
        for (String n : List.of("totalElements", "totalPages", "number", "size", "numberOfElements")) f.put(n, of("integer", null));
        for (String n : List.of("first", "last", "empty")) f.put(n, of("boolean", null));
        Map<String, Object> p = of("object", null); p.put("properties", f); p.put("required", List.of("content", "totalElements", "totalPages", "number", "size")); return p;
    }

    // ── JSON ─────────────────────────────────────────────────────────────────

    static StringBuilder json(Object o, StringBuilder b, String in) {
        if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) return b.append("{}");
            boolean first = true; b.append('{');
            for (var e : (m instanceof LinkedHashMap || m instanceof SortedMap ? m : new TreeMap<>(m)).entrySet()) { b.append(first ? "" : ",").append('\n').append(in).append(' '); first = false; quote(b, e.getKey().toString()).append(':'); json(e.getValue(), b, in + " "); }
            return b.append('\n').append(in).append('}');
        }
        if (o instanceof List<?> l) { b.append('['); for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); json(l.get(i), b, in + " "); } return b.append(']'); }
        return o instanceof String s ? quote(b, s) : b.append(o);
    }

    static StringBuilder quote(StringBuilder b, String s) {
        b.append('"');
        for (char c : s.toCharArray()) switch (c) { case '"' -> b.append("\\\""); case '\\' -> b.append("\\\\"); case '\n' -> b.append("\\n"); default -> { if (c < 32) b.append(String.format("\\u%04x", (int) c)); else b.append(c); } }
        return b.append('"');
    }
}
