"""What a survey of many places says is off, grouped by kind.

usage: survey_report.py OUT.jsonl    written by a server run with -Delysium.earth.survey=PLACES.json;OUT.jsonl
PLACES.json is a list of ["{ecoregion}.{n}", x, z]. "Odd blocks" are mostly villages and ruins; read, don't count."""
import collections, json, pathlib, sys
U=json.load(open(pathlib.Path(__file__).resolve().parents[1]/"data/regions.json"))["units"]
S=[json.loads(l) for l in open(sys.argv[1])]; F=collections.defaultdict(list)
for s in S:
    k=s['place'];i=k.split('.')[0]
    if 'error' in s: F['error '+s['error'][:230]].append(k);continue
    nm=s['at'].split(', ',3)[-1]; dry=1-s['wet']
    if i not in U: F['no region of its own'].append(k);continue
    if dry<.3: F['mostly water'].append(k);continue
    if not any('/'+i+'/' in b for b in s['biomes']): F['biome not from its region'].append(f"{k} {list(s['biomes'])[:2]}")
    if len(s['plants'])<3 and s['shade']<.02 and not any(t in('snow_block',) for t in s['top']): F['bare: no plants'].append(f"{k} {nm} top={list(s['top'].items())[:3]} real={s['real_trees']}")
    t=s['real_trees']
    if t==t and t>.5 and s['shade']<.3*dry: F['woods missing'].append(f"{k} {nm} real {t} shade {s['shade']}")
    if t==t and t<.05 and s['shade']>.3: F['woods where there are none'].append(f"{k} {nm} shade {s['shade']}")
    j=[b for b in list(s['plants'])+list(s['top'])+list(s['crowns']) if 'elysium_flora:' not in b and any(w in b for w in('hay','crimson','warped','cherry','mushroom_block','glow','prismarine','amethyst','purpur','planks','null','magma','lava','cobweb','sculk','ice','baobab','pale_'))]
    if j: F['odd blocks'].append(f"{k} {nm} {j}")
    if s['top'].get('gravel',0)>.3 or s['top'].get('coarse_dirt',0)>.5: F['very gravelly'].append(f"{k} {nm} {list(s['top'].items())[:3]}")
for k,v in F.items(): print(f"\n## {k}: {len(v)}"); print(*v,sep='\n' if len(v) and len(str(v[0]))>12 else ' ')
