#!/usr/bin/env python3
"""Resolves the additive merge conflicts that arise when helper branches each add a module to the shared registration files.
Usage: python3 dev/resolve_merge.py   (run inside a repository with an unfinished merge). Reports what it could not resolve."""
import re, subprocess, sys
H = re.compile(r'<<<<<<< [^\n]*\n(.*?)=======\n(.*?)>>>>>>> [^\n]*\n', re.S)
def sub(path, fn):
    s = open(path).read(); out = []; last = 0
    for m in H.finditer(s):
        out.append(s[last:m.start()]); out.append(fn(m.group(1), m.group(2))); last = m.end()
    out.append(s[last:]); open(path, 'w').write(''.join(out))
def deficit(t): return t.count('{') + t.count('(') - t.count('}') - t.count(')')
def closers(a):
    n = max(0, deficit(a)) // 2; out = ''
    for i in range(n): out += ('  ' if i == 0 else '') + '});\n' if i == 0 else '});\n'
    return out + ('\n' if n else '')
def spec(a, b): return a + closers(a) + b
def union(a, b): return a + b
def java_dirs(a, b):
    """routes.test.ts: the list of scanned Java package directories; add any directory present only in b."""
    have = set(re.findall(r"medisentria/([a-z]+)'", a))
    for d in re.findall(r"medisentria/([a-z]+)'", b):
        if d not in have:
            a = a.replace(")].map(", f"), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/{d}')))].map(", 1) if False else a.replace("))].map(", f")), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/{d}'))].map(", 1)
            have.add(d)
    return a
def lines_merge(a, b):
    """Line-wise token merge for single-line lists: for each differing line pair with the same start, add b's quoted tokens missing from a's line."""
    al = a.split('\n'); bl = b.split('\n')
    for i, la in enumerate(al):
        if 'javaFiles(resolve(' in la:
            for lb in bl:
                if 'javaFiles(resolve(' in lb: al[i] = java_dirs(la, lb)
    bl = [x for x in bl if 'javaFiles(resolve(' not in x]
    for j, lb in enumerate(bl):
        if not lb.strip(): continue
        for i, la in enumerate(al):
            if la[:30] == lb[:30] and la != lb:
                tok = re.findall(r"""(['"])([A-Za-z0-9_/\-\.]+)\1""", lb)
                for q, t in tok:
                    if f'{q}{t}{q}' not in al[i]:
                        pos = max(al[i].rfind(']'), al[i].rfind(');'))
                        if pos > 0: al[i] = al[i][:pos].rstrip().rstrip(',') + f', {q}{t}{q}' + al[i][pos:]
                break
        else:
            if lb not in al: al.append(lb)
    return '\n'.join(al)
files = subprocess.check_output(['git', 'diff', '--name-only', '--diff-filter=U']).decode().split()
left = []
for f in files:
    try:
        if f.endswith('e2e/app.spec.ts') or f.endswith('e2e-real/real-stack.spec.ts'): sub(f, spec)
        elif f.endswith(('App.tsx', 'codes.ts', 'i18n.ts', 'synthetic-tenant.sql', 'synthetic-idp.mjs', 'Capabilities.java', 'styles.css')): sub(f, union)
        elif f.endswith('AccessService.java'):
            toks = {'ROLES': set(), 'PURPOSES': set()}
            def acc(a, b):
                cut = b.find('PURPOSES')
                for k, seg in (('ROLES', b if cut < 0 else b[:cut]), ('PURPOSES', '' if cut < 0 else b[cut:])):
                    toks[k] |= set(re.findall(r'"([a-z_]+)"', seg))
                return a
            sub(f, acc); s = open(f).read()
            for k in ('ROLES', 'PURPOSES'):
                m = re.search(k + r' = Set\.of\((.*?)\);', s, re.S); have = set(re.findall(r'"([a-z_]+)"', m.group(1)))
                add = [t for t in sorted(toks[k]) if t not in have]
                if add: s = s[:m.end() - 2] + ''.join(f', "{t}"' for t in add) + s[m.end() - 2:]
            open(f, 'w').write(s)
        elif f.endswith('routes.ts'):
            def rt(a, b):
                la = a.split('\n'); lb = b.split('\n')
                for ln in lb:
                    if ln.startswith('export type AreaKey'):
                        i = [k for k, x in enumerate(la) if x.startswith('export type AreaKey')][0]
                        for t in re.findall(r"'([A-Za-z]+)'", ln):
                            if f"'{t}'" not in la[i]: la[i] = la[i].rstrip(';') + f" | '{t}';"
                    elif ln.startswith('export type GroupKey'):
                        i = [k for k, x in enumerate(la) if x.startswith('export type GroupKey')][0]
                        for t in re.findall(r"'([A-Za-z]+)'", ln):
                            if f"'{t}'" not in la[i]: la[i] = la[i].replace(" | 'administration'", f" | '{t}' | 'administration'", 1)
                    elif ln.startswith('export const GROUP_ORDER'):
                        i = [k for k, x in enumerate(la) if x.startswith('export const GROUP_ORDER')][0]
                        for t in re.findall(r"'([A-Za-z]+)'", ln):
                            if f"'{t}'" not in la[i]: la[i] = la[i].replace("'administration',", f"'{t}', 'administration',", 1)
                    elif ln.startswith('export type IconKey'): pass
                    elif ln not in la and ln.strip(): la.append(ln)
                return '\n'.join(la) + ('\n' if a.endswith('\n') else '')
            sub(f, rt)
        elif f.endswith('api.ts'):
            def ap(a, b):
                for p in re.findall(r"startsWith\('([^']+)'\)", b):
                    if f"startsWith('{p}')" not in a: a = a.replace("path.startsWith('/surveillance/') ||", f"path.startsWith('/surveillance/') || path.startsWith('{p}') ||", 1)
                return a
            sub(f, ap)
        elif f.endswith('labels.ts'):
            def lab(a, b):
                if a.lstrip().startswith("'auditor'"): return lines_merge(a, b)
                return a + b
            sub(f, lab)
        elif f.endswith(('teamAccess.tsx', 'routes.test.ts')): sub(f, lambda a, b: lines_merge(a, b))
        else: left.append(f)
    except Exception as e:
        left.append(f + ' (' + str(e) + ')')
bad = subprocess.run(['grep', '-rl', '^<<<<<<<', '--include=*', 'apps/web/src', 'apps/web/e2e', 'apps/web/e2e-real', 'src', 'dev'], capture_output=True, text=True).stdout.split()
print('UNRESOLVED:', left + bad if (left or bad) else 'none')
# After resolving, remove duplicate keys inside the same object literal in codes.ts (two helpers may add the same reason text).
import os
p = 'apps/web/src/codes.ts'
if os.path.exists(p):
    L = open(p).read().split('\n'); seen = set(); out = []; dropped = []
    for l in L:
        if re.match(r'^(const|export const|\};)', l): seen = set()
        m = re.match(r"^  ([A-Z][A-Z0-9_]+): \[", l)
        if m:
            if m.group(1) in seen: dropped.append(m.group(1)); continue
            seen.add(m.group(1))
        out.append(l)
    if dropped: open(p, 'w').write('\n'.join(out)); print('removed duplicate code texts:', dropped)
