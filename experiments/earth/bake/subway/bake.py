import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import json,gzip,subprocess,time,os
from multiprocessing import Pool
from route import *; import lines as L
from scipy.spatial import cKDTree
SEA,DROWNED=12,14   # a street deeper under water has no station: Exits builds no island there
RUN,HALL=12,19      # least metres from the street down to the track bed
def lay_one(a):
    k,coords,marks=a; l=smooth(LineString(coords)); st=sorted(l.project(Point(m)) for m in marks if l.distance(Point(m))<40); keep=[]
    for s in st:
        if 50<s<l.length-50 and (not keep or s-keep[-1]>130): keep.append(s)
    parts,lost=lay_all(l,keep)
    return k,[(s0,seq,[tuple(ln.interpolate(s).coords[0])+(w,) for s,w in ss]) for s0,seq,ln,ss in parts],len(keep),lost
def pieces(start,seq,stations):
    """Splits a laid route into level pieces and straight ones that may slope: dicts with code, n, points."""
    out=[]; x,z,h=start; hold=0; runs=[]
    merged=[]
    for c,n in seq:
        if c=='S' and merged and merged[-1][0]=='S': merged[-1][1]+=n
        else: merged.append([c,n])
    pos=(x,z,h); st=[]
    for c,n in merged:
        dx,dz=D8[pos[2]]
        if c!='S': pts,e=walk(pos,[(c,n)]); out.append(dict(c=c,n=n,p=pts,h=pos[2],ramp=False,at=pos)); pos=e; continue
        cuts=[]
        if pos[2]%2==0:
            for q in stations:
                a=(q[0]-pos[0]/2)*dx+(q[1]-pos[1]/2)*dz; off=abs((q[0]-pos[0]/2)*dz)+abs((q[1]-pos[1]/2)*dx)
                if -30<a<n+30 and off<30:
                    w=q[2]-4; a=int(round(min(max(a,w),n-w))) if n>=2*w else None
                    if a is not None and all(abs(a-o[0])>w+o[1] for o in cuts): cuts.append((a,w)); st.append((q,pos,a,w))
        k=0
        def run(m,ramp,station=None):
            nonlocal pos
            if m<=0: return
            pts,e=walk(pos,[('S',m)]); out.append(dict(c='S',n=m,p=pts,h=pos[2],ramp=ramp,at=pos,st=station)); pos=e
        def slope(m):
            while m>0: q=min(m,34) if m>44 or m<=34 else m//2; run(q,q>=10); m-=q
        for a,w in sorted(cuts): slope(a-w-k); run(2*w,False,w); k=a+w
        slope(n-k)
    return out
def heights(P):
    env={k:v for k,v in os.environ.items() if k not in('JAVA_TOOL_OPTIONS','_JAVA_OPTIONS')}
    cp=subprocess.run(['bash','-c','. /tmp/env.sh; echo "$CP"'],capture_output=True,text=True).stdout.strip()
    r=subprocess.run(['/opt/jdk25/lib/jvm/bin/java','-cp','/tmp/tools/cls:'+cp,'dev.elysium.earth.gen.Heights','/tmp/hcache','http://127.0.0.1:8095'],input='\n'.join(f'{x:.1f} {z:.1f}' for x,z in P),capture_output=True,text=True,env=env,cwd='/tmp/tools/run')
    if r.returncode: raise SystemExit(r.stderr[-2000:])
    return np.array([float(v) for v in r.stdout.split()])
def level(ps,taken):
    """Bed heights of a route's pieces: near under the street, no steeper than track allows, clear of the routes before it."""
    lo=int(min(p['g'].min() for p in ps))-70; hi=int(max(p['g'].max() for p in ps)); Y=np.arange(lo,hi); n=len(Y); tree,ty,th=taken
    costs=[]
    for p in ps:
        hall=bool(p.get('st')); g=p['g']; need=HALL if hall else RUN; most=min(g)-need
        w=len(p['p'])/len(g); c=np.sum([.02*w*np.minimum((Y-(v-need-2))**2,900+20*abs(Y-v)) for v in g],0)+np.where(Y>most,4000+400*(Y-most),0).astype(float)
        if tree is not None:
            for q in p['p'][::4]:
                for i in tree.query_ball_point(q,27 if hall else 17 ):
                    c+=np.where((Y-2<=ty[i]+th[i])&(Y+(16 if hall else 8)>=ty[i]-2),3000,0)
                if not hall:
                    for i in tree.query_ball_point(q,27):
                        if th[i]>8: c+=np.where((Y-2<=ty[i]+th[i])&(Y+8>=ty[i]-2),3000,0)
        costs.append(c)
    best=costs[0]; back=[]
    for p,c in zip(ps[1:],costs[1:]): 
        # a slope is made in the straight before, so its own level is the one it ends at
        pass
    # state: level at the end of each piece
    if ps[0]['ramp']: pass
    F=costs[0].copy(); prev=[np.arange(n)]
    for p,c in zip(ps[1:],costs[1:]):
        if not p['ramp']: F=F+c; prev.append(np.arange(n)); continue
        R=min(8,(p['n']-2)//4); G=np.full((2*R+1,n),1e18)
        for k,r in enumerate(range(-R,R+1)):
            a=np.arange(max(0,r),min(n,n+r)); G[k,a]=F[a-r]+abs(r)*1.5+(3 if r else 0)+c[a]*.5+c[a-r]*.5
        k=G.argmin(0); prev.append(np.arange(n)-(k-R)); F=G.min(0)
    i=int(F.argmin()); y=[]
    for b in prev[::-1]: y.append(i); i=int(b[i])
    return Y[np.array(y[::-1])],float(F.min())
if __name__=='__main__':
    out=sys.argv[1]; J0=json.load(open(sys.argv[2])); box=[float(v) for v in sys.argv[3].split(',')] if len(sys.argv)>3 else None
    R=J0['routes']
    if box: R=[[p for p in r if box[0]<p[0]<box[2] and box[1]<p[1]<box[3]] for r in R]; R=[r for r in R if len(r)>1]
    t=time.time(); whose={k:[] for k in range(len(R))}; ways=[LineString(r) for r in R]
    for m in J0['marks']:       # where lines cross, the longest has the station
        near=[k for k,w in enumerate(ways) if w.distance(Point(m))<40]
        if near: whose[max(near,key=lambda k:ways[k].length)].append(m)
    with Pool(4) as pool: laid=pool.map(lay_one,[(k,r,whose[k]) for k,r in enumerate(R)],chunksize=1)
    print('laid',f'{time.time()-t:.0f}s','stations',sum(a[2] for a in laid),'lost',sum(a[3] for a in laid),flush=True)
    todo=[(k,part,pieces(*part)) for k,parts,_,_ in laid for part in parts]; todo.sort(key=lambda r:-sum(len(p['p']) for p in r[2]))
    pts=[]; 
    for _,_,ps in todo:
        for p in ps: p['q']=p['p'][::4] if len(p['p'])>4 else p['p']; pts.append(p['q'])
    g=heights(np.vstack(pts)); i=0; print('heights',f'{time.time()-t:.0f}s',flush=True)
    for _,_,ps in todo:
        for p in ps: p['g']=g[i:i+len(p['q'])]; i+=len(p['q'])
    TP=[];TY=[];TH=[]; res=[]; bad=0
    for k,part,ps in todo:
        taken=(cKDTree(np.vstack(TP)),np.concatenate(TY),np.concatenate(TH)) if TP else (None,None,None)
        y,cost=level(ps,taken); mv=[]; st=[]; bad+=cost>4000
        for n,(p,v) in enumerate(zip(ps,y)):
            u=y[n-1] if n else v; r=int(v-u); q=p['p'][::4]
            TP.append(q); TY.append(np.linspace(u,v,len(q))); TH.append(np.full(len(q),16 if p.get('st') else 8))
            if r: hz=max(4*abs(r),8); a=(p['n']-hz)//2; mv+=[('S',a),('R',r,hz),('S',p['n']-hz-a)]
            elif p['c']=='S' and mv and mv[-1][0]=='S': mv[-1]=('S',mv[-1][1]+p['n'])
            else: mv.append((p['c'],p['n']))
            if p.get('st') and np.median(p['g'])>=SEA-DROWNED:
                c=(p['p'][0]+p['p'][-1])/2; st.append([int(np.floor(c[0])),int(np.floor(c[1])),0 if p['h']%4==0 else 1,int(v),p['st'],round(float(np.median(p['g']))-int(v),1)])
        res.append(dict(line=k,start=[int(v) for v in part[0]]+[int(y[0])],moves=mv,stations=st))
    ds=[s[5] for r in res for s in r['stations']]; dd=np.concatenate([p['g']-0 for _,_,ps in todo for p in ps])
    print('routes',len(res),'with trouble',bad,'stations',len(ds),'depth',np.percentile(ds,[0,25,50,75,95,100]).round(),'ramps',sum(m[0]=='R' for r in res for m in r['moves']),f'{time.time()-t:.0f}s')
    json.dump(res,open(out,'w'),default=int)
