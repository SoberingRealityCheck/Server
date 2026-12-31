"""Step 2: re-lay a route with moves that Create track can follow. Positions in half blocks."""
import sys; sys.path.insert(0,'/tmp/py')
import numpy as np, math
from scipy.spatial import cKDTree
from shapely.geometry import LineString, Point
from shapely.ops import substring
D8=[(1,0),(1,1),(0,1),(-1,1),(-1,0),(-1,-1),(0,-1),(1,-1)]
N,J=13,9          # a 45 degree turn: 13.5 blocks along the grid, 9.5 steps along the diagonal
def moves(h):
    """(code, dx, dz in half blocks, new heading, length, middle point) of every move from a heading."""
    dx,dz=D8[h]; diag=h%2; out=[]
    n=8 if diag else 12
    out.append((('S',n),2*dx*n,2*dz*n,h,n*math.hypot(dx,dz),(dx*n,dz*n)))
    n=3 if diag else 4
    out.append((('S',n),2*dx*n,2*dz*n,h,n*math.hypot(dx,dz),(dx*n,dz*n)))
    for side in (1,-1):
        sx,sz=D8[(h+2*side)%8]
        for u in ((2,3,5,7) if diag else (3,6,9,12)):
            t=2*u; ax=dx*(t+2)+sx*u; az=dz*(t+2)+sz*u
            out.append((('C',side*u),2*ax,2*az,h,math.hypot(ax,az)*1.03,(ax,az)))
        k=(h+side)%8; ex,ez=D8[k]; a,b=(J,N) if diag else (N,J); pad=2
        x=dx*(2*a+1+2*pad)+ex*(2*b+1+2*pad); z=dz*(2*a+1+2*pad)+ez*(2*b+1+2*pad)
        f=.12; mx=dx*(2*a+1+2*pad)*(1-f)+ex*(2*b+1)*f; mz=dz*(2*a+1+2*pad)*(1-f)+ez*(2*b+1)*f
        out.append((('T',side),x,z,k,25.6+2*pad*(1+math.sqrt(2))/1,(mx,mz)))
    return out
MOVES=[moves(h) for h in range(8)]
B=4.0
def lay(line,windows,wide=26,weight=.012):
    """windows: (from, to) along the line where a station needs grid-straight track."""
    L=line.length; s=np.arange(0,L+1,1.0); P=np.array([line.interpolate(v).coords[0] for v in s]) if L<400 else np.c_[np.interp(s,*prof(line)[0:2]),np.interp(s,prof(line)[0],prof(line)[2])]
    tree=cKDTree(P); win=np.zeros(len(s)+200,bool)
    for a,b in windows: win[max(0,int(a)):max(0,int(b))+1]=True
    cum=np.r_[0,np.cumsum(win)]
    T=np.gradient(P,axis=0); T/=np.maximum(1e-9,np.hypot(*T.T))[:,None]
    nb=int(L//B)+2; best=[dict() for _ in range(nb)]
    start=P[0]; t0=P[min(20,len(P)-1)]-P[0]
    for h in range(8):
        d=D8[h]; 
        if (d[0]*t0[0]+d[1]*t0[1])/math.hypot(*d)/max(1e-9,np.hypot(*t0))<.6: continue
        x=2*int(round(start[0])); z=2*int(round(start[1]))
        if h%4==0: z+=1
        if h%4==2: x+=1
        best[0][(0,h)]=(0.0,x,z,h,None,None,0)
    end=None
    for b in range(nb):
        cur=[v for v in best[b].values()]
        if not cur: continue
        rows=[(v,m) for v in cur for m in MOVES[v[3]]]
        q=np.array([(v[1]+m[1],v[2]+m[2]) for v,m in rows])/2; mid=np.array([(2*v[1]+2*m[5][0],2*v[2]+2*m[5][1]) for v,m in rows])/4
        d,i=tree.query(q,distance_upper_bound=wide+1); dm,im=tree.query(mid,distance_upper_bound=wide+3)
        for (v,m),de,ie,dd in zip(rows,d,i,dm):
            if ie>=len(P) or not np.isfinite(dd): continue
            s0=v[6]
            if ie<=s0+2 or ie-s0>m[4]*2.2+12 : continue
            if v[1]+0==0: pass
            if m[0][0]!='S' or v[3]%2: 
                if cum[ie+1]-cum[min(s0+1,ie)]>0: continue
            dv=v[7] if len(v)>7 else 0
            c=v[0]+m[4]+weight*m[4]*(dv*dv+4*dd*dd+de*de)/6+(4 if m[0][0]=='C' else 9 if m[0][0]=='T' else 0)
            hd=D8[m[3]]; cosv=(hd[0]*T[ie][0]+hd[1]*T[ie][1])/math.hypot(*hd)
            if cosv<.3: continue
            side=(q_side(P,T,ie,(v[1]+m[1])/2,(v[2]+m[2])/2))
            k=(int(side//3),m[3]); nbk=int(ie//B)
            o=best[nbk].get(k)
            if o is None or c<o[0]: best[nbk][k]=(c,v[1]+m[1],v[2]+m[2],m[3],v,m[0],int(ie),de)
    for b in range(nb-1,-1,-1):
        if best[b]:
            end=min(best[b].values(),key=lambda v:v[0]+.02*(v[7] if len(v)>7 else 0)**2); break
    seq=[]; v=end
    while v[4] is not None: seq.append(v[5]); v=v[4]
    return (v[1],v[2],v[3]),seq[::-1],end[6]/L
def q_side(P,T,i,x,z): return T[i][0]*(z-P[i][1])-T[i][1]*(x-P[i][0])
def prof(line):
    c=np.array(line.coords); s=np.r_[0,np.cumsum(np.hypot(*np.diff(c,axis=0).T))]; return s,c[:,0],c[:,1]
def smooth(line,r=12):
    """Takes the kinks out of the mapped line."""
    s,x,z=prof(line); t=np.arange(0,s[-1]+4,4.0); t[-1]=s[-1]; X=np.interp(t,s,x); Z=np.interp(t,s,z); w=max(1,int(r/4)); k=np.ones(2*w+1)/(2*w+1)
    pad=lambda a: np.convolve(np.r_[2*a[0]-a[w:0:-1],a,2*a[-1]-a[-2:-w-2:-1]],k,'valid')
    return LineString(np.c_[pad(X),pad(Z)]) if len(t)>2*w+2 else line
def walk(start,seq):
    """Centre line points in blocks about every block, with a flag for grid-straight."""
    x,z,h=start; pts=[(x/2,z/2)]
    for code,n in seq:
        dx,dz=D8[h]
        if code=='S':
            for k in range(1,n+1): pts.append((x/2+dx*k,z/2+dz*k))
            x+=2*dx*n; z+=2*dz*n
        elif code=='C':
            side=1 if n>0 else -1; u=abs(n); sx,sz=D8[(h+2*side)%8]; t=2*u
            p0=np.array([x/2+dx,z/2+dz]); p3=p0+np.array([dx*t+sx*u,dz*t+sz*u]); hl=u*math.hypot(dx,dz); f=np.array([dx,dz])/math.hypot(dx,dz)*hl
            for a in np.linspace(0,1,int(t*1.2)): pts.append(tuple(bez(p0,p0+f,p3-f,p3,a)))
            x+=2*(dx*(t+2)+sx*u); z+=2*(dz*(t+2)+sz*u); pts.append((x/2,z/2))
        else:
            a,b=(J,N) if h%2 else (N,J); k=(h+n)%8; ex,ez=D8[k]; pad=2
            p0=np.array([x/2+dx*pad,z/2+dz*pad]); v=p0+np.array([dx,dz])*(a+.5); p3=v+np.array([ex,ez])*(b+.5)
            r=13.47/math.tan(math.pi/8)*4/3*math.tan(math.pi/16); f=np.array([dx,dz])/math.hypot(dx,dz)*r; g=np.array([ex,ez])/math.hypot(ex,ez)*r
            for q in np.linspace(0,1,27): pts.append(tuple(bez(p0,p0+f,p3-g,p3,q)))
            x+=dx*(2*a+1+2*pad)+ex*(2*b+1+2*pad); z+=dz*(2*a+1+2*pad)+ez*(2*b+1+2*pad); h=k; pts.append((x/2,z/2))
    return np.array(pts),(x,z,h)
def bez(a,b,c,d,t): return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
def lay_all(l,stations):
    """The whole of a line in one or more pieces, giving stations less room or up where the track can't be straight.
    Each piece: (start, moves, points, stations as (place along the line, half length of straight track))."""
    out=[]; todo=[(l,[(a,42) for a in stations])]; lost=0
    while todo:
        line,st=todo.pop(0)
        if line.length<120: continue
        for tries in range(40):
            s0,seq,share=lay(line,[(a-w,a+w) for a,w in st]); at=share*line.length
            if at>line.length-14: out.append((s0,seq,line,st)); break
            near=[k for k,(a,w) in enumerate(st) if a-w-45<at<a+w+45]
            if near:
                k=min(near,key=lambda k:abs(st[k][0]-at)); a,w=st[k]
                if w>32: st=st[:k]+[(a,32)]+st[k+1:]
                else: st=st[:k]+st[k+1:]; lost+=1
                continue
            cut=at
            if at>150: out.append((s0,seq,line,[v for v in st if v[0]<at-40]))
            nxt=min(line.length,max(at,20)+40); todo.insert(0,(substring(line,nxt,line.length),[(a-nxt,w) for a,w in st if a>nxt+50])); break
    return out,lost
if __name__=='__main__':
    import json,time,collections; from PIL import Image,ImageDraw
    J0=json.load(open('/tmp/py/ny.json')); im=Image.new('RGB',(2000,2000),'white'); dr=ImageDraw.Draw(im); X,Z,S=2130400,-399800,.5
    for r in J0['routes'][int(sys.argv[1])::int(sys.argv[2])][:int(sys.argv[3])]:
        l=smooth(LineString(r)); st=sorted(l.project(Point(m)) for m in J0['marks'] if l.distance(Point(m))<40); keep=[]
        for a in st:
            if a>50 and a<l.length-50 and (not keep or a-keep[-1]>130): keep.append(a)
        t=time.time(); parts,lost=lay_all(l,keep); dr.line([((a-X)*S,(b-Z)*S) for a,b in r],fill='lightblue',width=6)
        for s0,seq,ln,st in parts:
            pts,_=walk(s0,seq); d=[l.distance(Point(p)) for p in pts[::7]]; print('  part',round(ln.length),len(st),[w for a,w in st].count(32),f'off mean {np.mean(d):.1f} max {np.max(d):.1f}',dict(collections.Counter(c for c,_ in seq)))
            dr.line([((a-X)*S,(b-Z)*S) for a,b in pts],fill='red',width=2)
        print(round(l.length),len(keep),'stations, lost',lost,f'{time.time()-t:.1f}s',flush=True)
        for a in keep: q=l.interpolate(a); q=((q.x-X)*S,(q.y-Z)*S); dr.ellipse((q[0]-5,q[1]-5,q[0]+5,q[1]+5),fill='black')
    im.save(f'/tmp/py/laid{sys.argv[1]}.png')
