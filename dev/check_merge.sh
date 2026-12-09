#!/bin/bash
# Sanity checks after resolving a merge: duplicate role/purpose entries (crash at startup), typecheck, unit tests.
cd "$(dirname "$0")/.."
python3 - <<'P'
import re,collections
s=open('src/main/java/com/opeshealth/medisentria/foundation/access/AccessService.java').read()
for n in ('ROLES','PURPOSES'):
    m=re.search(n+r' = Set\.of\((.*?)\);',s,re.S).group(1); r=re.findall(r'"([a-z_]+)"',m); d=[k for k,v in collections.Counter(r).items() if v>1]; print(n,len(r),'DUPLICATES:' if d else 'ok',d or '')
P
cd apps/web && export PATH=/opt/node22/bin:$PATH && npx tsc --noEmit 2>&1 | head -8 && npx vitest run 2>&1 | grep -E "Tests |AssertionError" | head
