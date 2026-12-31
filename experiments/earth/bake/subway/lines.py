"""Step 1: merge mapped subway tracks into routes (one line per corridor) and put the stations on them."""
import sys; sys.path.insert(0,'/tmp/py')
from etn import *; import shapely, math
from shapely.geometry import LineString, Point
from shapely.ops import substring
MERGE=22; SHORT=160
def load(cells):
    ways={}; marks=set()
    for cx,cz in cells:
        for j in range(16):
            for i in range(16):
                b=block(cx*16+i,cz*16+j)
                if b is None: continue
                for c,f,p in zip(b['cls'],b['flag'],b['ways']):
                    if c==12 and f==2 and len(p)>1:
                        k=tuple(map(tuple,p)); 
                        if k[::-1] not in ways: ways[k]=p
                marks|=set(b['marks'])
    return list(ways.values()),sorted(marks)
def strokes(lines):
    """Joins pieces end to end, straight on through switches."""
    ends={}
    for i,p in enumerate(lines):
        for e in (0,1): ends.setdefault(tuple(p[0] if e==0 else p[-1]),[]).append((i,e))
    def out(i,e):
        p=lines[i]; L=LineString(p); q=np.array(L.interpolate(min(20,L.length)).coords[0] if e==0 else L.interpolate(max(0,L.length-20)).coords[0]); a=p[0] if e==0 else p[-1]; d=q-a; return d/max(1e-6,np.hypot(*d))
    mate={}
    for at,es in ends.items():
        pairs=sorted((float(out(*a)@out(*b)),a,b) for n,a in enumerate(es) for b in es[n+1:] if a[0]!=b[0]); used=set()
        for dot,a,b in pairs:
            if dot>-0.85: break
            if a in used or b in used: continue
            used|={a,b}; mate[a]=b; mate[b]=a
    done=set(); res=[]
    for i in range(len(lines)):
        if i in done: continue
        s=(i,0); seen={i}
        while s in mate and mate[s][0] not in seen: k,e=mate[s]; seen.add(k); s=(k,1-e)
        i0,e=s; chain=[]; 
        while True:
            done.add(i0); p=lines[i0]; chain.append(p if e==0 else p[::-1]); n=mate.get((i0,1-e))
            if n is None or n[0] in done: break
            i0,e=n
        res.append(LineString(np.vstack([chain[0]]+[c[1:] for c in chain[1:]])))
    return res
def routes(lines):
    left=sorted(strokes(lines),key=lambda l:-l.length); chosen=[]; cover=None
    todo=[l for l in left]
    while todo:
        l=max(todo,key=lambda t:t.length); todo.remove(l)
        if l.length<SHORT: break
        near=[c for c in chosen if c.distance(l)<MERGE]
        if near:
            rest=l.difference(shapely.union_all([c.buffer(MERGE) for c in near]))
            parts=[g for g in getattr(rest,'geoms',[rest]) if g.length>=SHORT]
            if len(parts)!=1 or parts[0].length<l.length-1: todo+=parts; continue
        chosen.append(l)
    return chosen
if __name__=='__main__':
    import json; from PIL import Image, ImageDraw
    cells=[tuple(map(int,a.split(','))) for a in sys.argv[2:]]
    lines,marks=load(cells); r=routes(lines); print(len(lines),'pieces',round(sum(LineString(p).length for p in lines)/1000),'km ->',len(r),'routes',round(sum(l.length for l in r)/1000),'km',len(marks),'marks'); print([round(l.length) for l in r][:60])
    json.dump(dict(routes=[list(map(list,l.coords)) for l in r],marks=marks),open(sys.argv[1],'w'))
    x,z=2132547,-396000; R=6000; S=.17; im=Image.new('RGB',(2040,2040),'white'); d=ImageDraw.Draw(im); col=['red','blue','green','orange','purple','brown','teal','magenta','olive','navy']
    for k,l in enumerate(r): d.line([((a-x+R)*S,(b-z+R)*S) for a,b in l.coords],fill=col[k%10],width=4)
    for a,b in marks: q=((a-x+R)*S,(b-z+R)*S); d.ellipse((q[0]-5,q[1]-5,q[0]+5,q[1]+5),fill='black')
    im.save('/tmp/py/routes.png')
