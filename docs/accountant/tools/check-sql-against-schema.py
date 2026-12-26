#!/usr/bin/env python3
"""
Checks the Accountant module's hand-written SQL and entity mappings against a real Postgres schema.

Why: the build (Maven) cannot see a wrong column name inside a JdbcTemplate string, and Hibernate only notices a wrong
entity column when the application starts. This finds both without starting the application.

What it does (read-only: every statement runs under EXPLAIN inside a transaction that is rolled back):
  1. Finds every literal SQL string passed to jdbc.query / queryForList / queryForObject / update / execute under
     platform/src/main/java/.../accountant and runs EXPLAIN on it, with each ? replaced by NULL.
     Strings built from other values (dynamic SQL), String.format strings and DDL are skipped and counted.
  2. Checks that every @Entity in accountant/domain/model has its table, and that every @Id / @Column / @JoinColumn
     column exists in that table.

Use on a scratch database (all migrations applied) or a restored COPY of real data. Never on production.

  PGHOST=... PGPORT=... PGUSER=... PGPASSWORD=... python3 docs/accountant/tools/check-sql-against-schema.py DBNAME

It limits itself to what it can see (for one thing, it fills each ? with NULL, so it cannot see "could not determine data type of
parameter" for a bare `? IS NULL`; src/test/.../NullParameterTypesTest.java guards that): it does not check the values or the results, and a statement that only fails for
certain parameter values will pass. Exit code 1 if anything fails.
"""
import glob, os, re, subprocess, sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
ACC = os.path.join(ROOT, "platform/src/main/java/za/co/handyflow/platform/accountant")


def psql(db, sql, flags=("-At",), stdin=None):
    cmd = ["psql", "-X", "-q", "-d", db, *flags] + (["-c", sql] if sql else [])
    return subprocess.run(cmd, input=stdin, capture_output=True, text=True)


def java_string(s, i):
    """Reads "..." or text block literals joined by +; returns (text, dynamic) or None."""
    out, n = [], len(s)
    while True:
        while i < n and s[i] in " \t\r\n":
            i += 1
        if s.startswith('"""', i):
            j = s.index('"""', i + 3)
            while s[j - 1] == "\\":
                j = s.index('"""', j + 1)
            out.append(s[i + 3:j]); i = j + 3
        elif i < n and s[i] == '"':
            j = i + 1
            while s[j] != '"' or s[j - 1] == "\\":
                j += 1
            out.append(s[i + 1:j]); i = j + 1
        else:
            return (("".join(out), True) if out else None)
        k = i
        while k < n and s[k] in " \t\r\n":
            k += 1
        if k < n and s[k] == "+":
            i = k + 1
            m = i
            while m < n and s[m] in " \t\r\n":
                m += 1
            if not s.startswith('"', m):
                return ("".join(out), True)
        else:
            return ("".join(out), False)


def check_sql(db):
    bad, ok, skipped = [], 0, 0
    for f in sorted(glob.glob(ACC + "/**/*.java", recursive=True)):
        s = open(f, encoding="utf8").read()
        for m in re.finditer(r"\bjdbc\.(query|queryForList|queryForObject|update|execute)\(", s):
            r = java_string(s, m.end())
            if not r:
                continue
            sql, dynamic = r
            if dynamic or "%s" in sql or "%d" in sql or re.match(r"(?is)\s*(create|alter|drop|truncate)", sql):
                skipped += 1
                continue
            q = re.sub(r"\?", "NULL", sql.strip().rstrip(";"))
            res = psql(db, None, ("-v", "ON_ERROR_STOP=1"), "BEGIN;\nEXPLAIN (COSTS OFF) " + q + ";\nROLLBACK;\n")
            if "ERROR" in res.stderr:
                bad.append("%s:%d  %s" % (os.path.basename(f), s.count("\n", 0, m.start()) + 1, res.stderr.strip().splitlines()[0][:200]))
            else:
                ok += 1
    return ok, skipped, bad


def snake(x):
    return re.sub(r"(?<!^)(?=[A-Z])", "_", x).lower()


def check_entities(db):
    cols = {}
    for line in psql(db, "select table_name||'.'||column_name from information_schema.columns where table_schema='public'").stdout.splitlines():
        t, c = line.split(".", 1)
        cols.setdefault(t, set()).add(c)
    bad, entities, checked = [], 0, 0
    for f in sorted(glob.glob(ACC + "/domain/model/*.java")):
        s = open(f, encoding="utf8").read()
        if "@Entity" not in s:
            continue
        m = re.search(r'@Table\(\s*name\s*=\s*"([^"]+)"', s)
        if not m:
            bad.append("%s  has no @Table(name=...)" % os.path.basename(f)); continue
        t = m.group(1); entities += 1
        if t not in cols:
            bad.append("%s  table %s does not exist" % (os.path.basename(f), t)); continue
        for fm in re.finditer(r"((?:\s*@[A-Za-z]+(?:\([^)]*\))?\s*)+)(?:private|protected|public)?\s+(?!static)[\w<>\[\], .?]+?\s+(\w+)\s*(?:=[^;]*)?;", s):
            ann, name = fm.group(1), fm.group(2)
            if "@Transient" in ann or "@OneToMany" in ann:
                continue
            if not any(a in ann for a in ("@Id", "@Column", "@JoinColumn", "@Enumerated", "@Version", "@Lob")):
                continue
            cm = re.search(r'name\s*=\s*"([^"]+)"', ann) if ("@Column" in ann or "@JoinColumn" in ann) else None
            col = cm.group(1) if cm else snake(name); checked += 1
            if col not in cols[t]:
                bad.append("%s  column %s.%s does not exist" % (os.path.basename(f), t, col))
    return entities, checked, bad


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    db = sys.argv[1]
    ok, skipped, bad1 = check_sql(db)
    print("SQL statements: %d fine, %d skipped (dynamic, formatted or DDL), %d with errors" % (ok, skipped, len(bad1)))
    entities, checked, bad2 = check_entities(db)
    print("Entities: %d, mapped columns checked: %d, problems: %d" % (entities, checked, len(bad2)))
    for b in bad1 + bad2:
        print("  " + b)
    sys.exit(1 if bad1 or bad2 else 0)
