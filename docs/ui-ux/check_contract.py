"""Documentation integrity only; not browser, API or product acceptance."""
import json
import re
from pathlib import Path

here = Path(__file__).resolve().parent
master = json.loads((here.parent / 'specifications/v3.14.0/master.json').read_text())
catalog = json.loads((here / 'routes.json').read_text())
modules = {m['id']: m for m in master['module_catalog'] if m['product'] != 'MEDIFINIA'}
assert len(modules) == 60
assert {m['module_id'] for m in catalog['modules']} == set(modules)
paths = []
page_count = 0
for route in catalog['modules']:
    original = modules[route['module_id']]
    assert route['candidate_roles'] == original['actor_roles']
    assert {p['traceability_id'] for p in route['pages']} == {p['id'] for p in original['pages']}
    for page in route['pages']:
        old = next(p for p in original['pages'] if p['id'] == page['traceability_id'])
        assert page['required_fields'] == old['fields']
        assert page['workflow'] == old['workflow']
        assert page['candidate_roles'] == old['roles']
        assert re.fullmatch(r'/(?:[a-z]+(?:-[a-z]+)*|:recordId)(?:/(?:[a-z]+(?:-[a-z]+)*|:recordId))*', page['path'])
        assert not re.search(r'(?i)(?:core|ms|mf|scr)[-_]?\d|(?:^|/)[ms]\d', page['path'])
        paths.append(page['path'])
        page_count += 1
assert len(paths) == len(set(paths))
assert catalog['legacy_page_traceability'] == [p for p in master['legacy_page_mapping'] if p['module_id'] in modules]
assert sum(r['stage'] == 'increment-1' for r in catalog['modules']) == 6
assert sum(r['stage'] == 'increment-2' for r in catalog['modules']) == 8
css = (here / 'tokens.css').read_text()
colours = {k: v.lower() for k, v in re.findall(r'--color-([\w-]+):\s*(#[0-9a-fA-F]{6})', css)}
def luminance(hex_colour):
    values = [int(hex_colour[i:i+2], 16)/255 for i in (1, 3, 5)]
    values = [v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4 for v in values]
    return sum(a*b for a,b in zip(values, [.2126,.7152,.0722]))
def contrast(a,b):
    x,y = sorted([luminance(colours[a]),luminance(colours[b])])
    return (y+.05)/(x+.05)
pairs=[('text','surface'),('text','page'),('muted','surface'),('muted','page'),('muted','subtle'),('heading','surface'),('heading','page'),('heading','subtle'),('link','surface'),('link','page'),
 ('on-primary','primary'),('on-primary','primary-hover'),('selected-text','selected-bg'),('disabled-text','disabled-bg'),
 ('nav-fg','nav-bg'),('nav-fg','nav-hover'),('nav-fg','nav-selected'),('nav-muted','nav-bg')]
pairs += [(s+'-text',s+'-bg') for s in ['success','warning','danger','info','neutral']]
pairs += [(s+'-text','surface') for s in ['success','warning','danger','info','neutral']]
for fg,bg in pairs:
    assert contrast(fg,bg) >= 4.5, (fg,bg,contrast(fg,bg))
for fg,bg in [('focus','surface'),('focus','page'),('focus-on-dark','primary'),('focus-on-dark','nav-bg'),('control-border','surface'),('control-border','page')]:
    assert contrast(fg,bg) >= 3, (fg,bg)
print(f'PASS: {len(modules)} modules, {page_count} specified pages, {len(catalog["legacy_page_traceability"])} legacy mappings, unique friendly paths, preserved fields/workflows, increment boundaries and {len(pairs)} text contrast pairs. Application checks remain pending.')
