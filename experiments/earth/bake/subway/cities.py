"""Lays the subways of every city: cities.py WORK OUT.gz [name ...] < cells ("cx,cz" a line, from find.py)
Cells side by side are one city, named by its first cell. Each city's lines are kept in WORK, so a run that stopped goes on.
Needs the town files (fetch_towns.py) and what bake.py needs."""
import sys, pathlib; here=pathlib.Path(__file__).resolve().parent; sys.path.insert(0,str(here))
import json, subprocess, time
from route import walk
work=pathlib.Path(sys.argv[1]); work.mkdir(parents=True,exist_ok=True)
cells=[tuple(map(int,l.split(','))) for l in sys.stdin.read().split()]; left=set(cells); groups=[]
while left:
    todo=[min(left)]; left-=set(todo); g=[]
    while todo:
        c=todo.pop(); g.append(c)
        near=[o for o in left if abs(o[0]-c[0])<2 and abs(o[1]-c[1])<2]; left-=set(near); todo+=near
    groups.append(sorted(g))
packs=[]
for g in sorted(groups):
    name=f'{g[0][0]}_{g[0][1]}'
    if len(sys.argv)>3 and name not in sys.argv[3:]: continue
    routes,laid=work/f'{name}.routes.json',work/f'{name}.json'; t=time.time()
    if not laid.exists():
        print('==',name,len(g),'cells',flush=True)
        subprocess.run([sys.executable,here/'lines.py',routes,*(f'{a},{b}' for a,b in g)],check=True)
        if not json.loads(routes.read_text())['routes']: laid.write_text('[]')
        else: subprocess.run([sys.executable,here/'bake.py',laid,routes],check=True)
        print('  ',f'{time.time()-t:.0f}s',flush=True)
    lines=[r for r in json.loads(laid.read_text()) if r['moves']]
    if not lines: continue
    pts=[]
    for r in lines:
        x,z,h,y=r['start']; seq=[('S',int(m[2])) if m[0]=='R' else (m[0],int(m[1])) for m in r['moves']]; pts+=[tuple(p) for p in walk((x,z,h),seq)[0]]
    xs,zs=[p[0] for p in pts],[p[1] for p in pts]
    packs.append(f'{int(min(xs))-150},{int(min(zs))-150},{int(max(xs))+150},{int(max(zs))+150}={laid}')
subprocess.run([sys.executable,here/'pack.py',sys.argv[2],*packs],check=True)
