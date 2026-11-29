#!/usr/bin/env python3
"""Validate specification structure and traceability only; never validates application behavior."""
from pathlib import Path
import json, re, sys
from collections import Counter
P=Path(__file__).resolve().parents[1]
errors=[]
def check(ok,msg):
    if not ok: errors.append(msg)
idx=json.loads((P/'feature-index.json').read_text())
fs=idx['features']; ids=[f['id'] for f in fs]; by={f['id']:f for f in fs}
check(len(ids)==len(set(ids)), 'Duplicate feature ID')
seen=set(); active=set()
def visit(k):
    if k in active: errors.append('Cycle at '+k); return
    if k in seen or k not in by:return
    active.add(k)
    for x in by[k]['dependencies']:
        check(x in by, k+' unknown dependency '+x)
        visit(x)
    active.remove(k);seen.add(k)
for k in ids: visit(k)
reqs=0
for f in fs:
    k=f['id']; d=P/f['path']; n=f['requirement_count']; reqs+=n
    for name in ['requirements.md','plan.md','validation.md','traceability.json']:
        check((d/name).is_file(),f'{k}: missing {name}')
    if not all((d/name).is_file() for name in ['requirements.md','plan.md','validation.md','traceability.json']):continue
    r=(d/'requirements.md').read_text(); v=(d/'validation.md').read_text(); t=json.loads((d/'traceability.json').read_text())
    check(t['feature_id']==k,k+' trace feature mismatch')
    check(len(t['requirements'])==n,k+' trace count mismatch')
    for i in range(1,n+1):
        rid=f'{k}-REQ-{i:02d}'; vid=f'{k}-VAL-{i:02d}'
        check(f'### {rid}' in r,k+' missing '+rid)
        check(f'### {vid}' in v and rid in v,k+' missing trace '+vid)
        check(any(x['id']==rid and x['validation_id']==vid and x['result']=='NOT_RUN' for x in t['requirements']), k+' invalid seed trace '+rid)
seed=json.loads((P/'progress.seed.json').read_text())
check(Counter(x['id'] for x in seed['features'])==Counter(ids),'Seed IDs mismatch')
check(all(x['assurance']=='NOT_RUN' for x in seed['features']),'Seed must not claim PASS')
for f in ['constitution.md','mission.md','roadmap.md','tech-stack.md','adoption.md','agent-runbook.md','validation-policy.md','sources.md','deferred-assurance.md']:
    check((P/f).is_file(),'Missing '+f)
for md in P.rglob('*.md'):
    for target in re.findall(r'\]\(([^ )]+)\)',md.read_text()):
        if target.startswith(('http:','https:','#','mailto:')):continue
        path=target.split('#')[0]
        if path and not (md.parent/path).exists():errors.append(f'{md.relative_to(P)} broken link {target}')
if errors:
    print('FAIL\n'+'\n'.join(errors));sys.exit(1)
print(f'PASS structural check: {len(ids)} features, {reqs} REQ/VAL pairs, acyclic dependencies, seed and traceability checked; no app tests executed.')
