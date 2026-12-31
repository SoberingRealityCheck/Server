"""Shapes that are not boxes: tapered shells, plates that wrap part of a limb, and draped cloth, one cell per vanilla pixel."""
import numpy as np, fig
from v9 import *
fig.PIV.update(tailf=(0,12.5,0),tailb=(0,12.5,0));
def sp(v,p):return np.sign(v)*abs(v)**p
def mesh(f,part,Q,L,pal,back=None):
    """Q: (r+1,c+1,3) points; L: (r,c) ramp levels, nan = hole, or an (r,c) object array holding colours"""
    f.n+=1;pv=np.array(fig.PIV[part],float);R=np.eye(3)
    for a,d in fig.POSE.get(part,[]):R=fig.rot(a,d)@R
    Q=(Q-pv)@R.T+pv;r,c=L.shape
    for i in range(r):
        for j in range(c):
            l=L[i,j]
            if isinstance(l,np.ndarray):col=l
            else:
                if l is None or l!=l:continue
                b=int(np.floor(l));fr=l-b;col=pal[int(np.clip(b+(1 if fr>.62 or(fr>.38 and (i+j)%2) else 0),0,7))]
            A,B,C,D=Q[i,j],Q[i,j+1],Q[i+1,j],Q[i+1,j+1]
            u=((B-A)+(D-C))/2;v=((C-A)+(D-B))/2;n=np.cross(v,u);m=np.linalg.norm(n)
            if m<1e-6:continue
            o=(A+B+C+D)/4-u*.53-v*.53;t=np.ones((1,1,4))*255;t[0,0,:3]=col
            f.f.append((o,u*1.06,v*1.06,n/m,t))
def loft(f,part,rings,pal,paint,a=(-180,180),n=None,e=3,side=1,warp=None):
    """rings: (y, half width inner, half width outer, front, back, cx, cz); angle 0 is the front, + is the wearer's outer side"""
    rr=np.array(rings,float);seg=np.linalg.norm(np.diff(rr[:,[0,2]],axis=0),axis=1);k=np.maximum(1,np.round(seg).astype(int))
    t=np.concatenate([np.linspace(i,i+1,m,endpoint=False) for i,m in enumerate(k)]+[[len(rr)-1]]);R=np.stack([np.interp(t,range(len(rr)),rr[:,c]) for c in range(7)],1)
    if n is None:n=max(3,int(round((rr[:,1:5].max(0).sum())*2*.9*(a[1]-a[0])/360)))
    an=np.radians(np.linspace(a[0],a[1],n+1));p=2/e
    Q=np.zeros((len(R),n+1,3))
    for i,(y,xi,xo,zf,zb,cx,cz) in enumerate(R):
        s,c=sp(np.sin(an),p),sp(np.cos(an),p);x=np.where(s>0,s*xo,s*xi);z=np.where(c>0,c*zf,c*zb);yy=np.full(n+1,y)
        if warp is not None:dx,dy,dz=warp(np.degrees(an),i/(len(R)-1));x=x+dx;yy=yy+dy;z=z+dz
        Q[i]=np.stack([side*(cx+x),yy,cz+z],1)
    r,c=len(R)-1,n;L=np.empty((r,c),object)
    for i in range(r):
        for j in range(c):
            am=np.degrees((an[j]+an[j+1])/2);L[i,j]=paint((i+.5)/r,am,i,j,r,c)
    mesh(f,part,Q,L,pal);return Q
# paints: (v down 0..1, angle, row, col, rows, cols) -> level, colour or None
def plate(mid=3.2,hi=0,hv=.3,pw=3.6,wide=38,rim=True,edge=True,cut=None,dec=None,ridge=None,lames=1):
    def p(v,a,i,j,r,c):
        if cut and i>=r-cut[j%len(cut)]:return None
        lv=(v*lames)%1;d=(a-hi+180)%360-180
        l=mid+pw*np.exp(-(d/wide)**2-((lv-hv)/.34)**2)-1.3*max(0,lv-.6)*2
        if lames>1 and i+1<r and int((i+1.5)/r*lames)!=int((i+.5)/r*lames):l-=1.8
        if lames>1 and i>0 and int((i-.5)/r*lames)!=int((i+.5)/r*lames):l+=1.2
        if rim and i==0:l+=1.2
        if edge and (i==r-1 or(cut and i==r-1-cut[j%len(cut)])):l+=1.4 if edge=='bright' else -1.6
        if ridge is not None:
            q=abs(d);l+=(1.6 if q<ridge else -1.1 if q<ridge*2.4 else 0)
        o=dec(v,a,i,j,r,c) if dec else None
        return o if o is not None else float(np.clip(l,0,7))
    return p
def drape(mid=3.6,amp=1.3,f1=37,sl=60,cut=None,dec=None,shade=1.6,seed=0,lit=0):
    """hanging cloth: ridges that run down and lean, darker toward the hem and away from the light"""
    def p(v,a,i,j,r,c):
        if cut and i>=r-cut[(j+seed)%len(cut)]:return None
        x=a+sl*v+seed*31;l=mid+amp*(.65*np.sin(np.radians(x*360/f1/2))+.5*np.sin(np.radians(x*360/f1/3.3+70)))-shade*max(0,v-.45)+(.9 if i==0 else 0)
        if lit:l+=lit*np.cos(np.radians(a))
        o=dec(v,a,i,j,r,c) if dec else None
        return o if o is not None else float(np.clip(l,0,7))
    return p
def piled(mid=3.4,rolls=3,tw=.6,cut=None):
    """a scarf wound round the neck: slanting rolls, lit on top and dark in the creases"""
    def p(v,a,i,j,r,c):
        if cut and i>=r-cut[j%len(cut)]:return None
        ph=(v*rolls+tw*np.sin(np.radians(a+40))+a/360)%1;return float(np.clip(mid+1.9-3.4*ph+(.6 if (j+i)%5==0 else 0),0,7))
    return p
def limb(f,part,rings,pal,paint,cx,**k):
    """rings for the left limb: (y, inner, outer, front, back); the right one is mirrored"""
    s=1 if part[0]=='l' else -1;loft(f,part,[(y,a,b,c,d,cx,k.get('cz',0)) for y,a,b,c,d in rings],pal,paint,side=s,**{q:w for q,w in k.items() if q!='cz'})
def both_(f,kind,rings,pal,paint,**k):
    for s in'lr':limb(f,s+kind,rings,pal,paint,6 if kind=='arm' else 2,**k)
def flap(f,part,x0,x1,y0,y1,z,pal,paint,flare=0,out=1.2,back=False,bend=.6,pt=0):
    """a hanging panel: flares and swings away from the body toward the hem; pt pulls its middle into a point"""
    r=max(2,int(round(y0-y1)));c=max(2,int(round(x1-x0+flare)));Q=np.zeros((r+1,c+1,3));sg=-1 if back else 1
    for i in range(r+1):
        v=i/r
        for j in range(c+1):
            u=j/c;xx=(x0+x1)/2+(u-.5)*(x1-x0+2*flare*v);Q[i,j]=(xx,y0+(y1-y0)*v-pt*v*(1-abs(u*2-1)),sg*(z+out*v**1.4+bend*(1-(2*u-1)**2)*.6))
    L=np.empty((r,c),object)
    for i in range(r):
        for j in range(c):L[i,j]=paint((i+.5)/r,(j+.5)/c*100-50,i,j,r,c)
    mesh(f,part,Q,L,pal)
def sword(f):
    f.box('rarm',-6.4,10.2,-.6,-5.6,11.4,5,solid(LEA[3]));f.box('rarm',-6.5,9,4.6,-5.5,12.6,5.4,solid(IRON[3]));f.box('rarm',-6.3,10.2,5.4,-5.7,11.6,19,form(STEEL,mid=4.6,power=2));f.box('rarm',-6.2,10.5,19,-5.8,11.3,20.4,solid(STEEL[6]))
IDLE=dict(rarm=[('x',8),('z',-5)],larm=[('x',-7),('z',5)],rleg=[('x',-8),('z',-1.5)],lleg=[('x',8),('z',1.5)],head=[('y',-8)],tailf=[('x',0)],tailb=[('x',0)])
RUN=dict(rarm=[('z',-8),('x',-48)],larm=[('z',8),('x',48)],rleg=[('x',42)],lleg=[('x',-42)],head=[('x',3)],tailf=[('x',-20)],tailb=[('x',24)])
FIGHT=dict(rarm=[('z',-10),('x',-88),('y',18)],larm=[('z',14),('x',-38)],rleg=[('x',24),('z',-7)],lleg=[('x',-26),('z',6)],head=[('y',-6)],tailf=[('x',-8)],tailb=[('x',12)])
def pose(d):fig.POSE.clear();fig.POSE.update(d)
# the cloaks thread's hood, second shape: position, half width, crown, lower edge
H_ARCH=[(.8,0),(.93,.2),(1,.46),(.95,.72),(.64,.92),(0,1)]
H_ALONG=[(-6.4,6.7,-13.1,2),(-3.2,7.2,-13.9,2.2),(1,7.3,-13.3,2.2),(5,6.9,-11.9,2),(8,5.3,-9.4,2.2),(10.4,3.1,-6.6,2.4),(12,0,-4,2.4)]
def smooth(P,t):
    P=np.array(P);k=min(int(t),len(P)-2);s=t-k;a,b=P[max(0,k-1)],P[min(len(P)-1,k+2)]
    if s==0:return P[k]
    m=(9*(P[k]+P[k+1])-a-b)/16;return P[k]+(m-P[k])*2*s if s<=.5 else m+(P[k+1]-m)*(2*s-1)
def hood2():
    G=[]
    for r in np.arange(0,6.01,.5):
        at,w,cr,lo=smooth(H_ALONG,r);row=[]
        ks=np.arange(0,5.01,1/3);h=[smooth(H_ARCH,k) for k in ks]
        for sgn,arc in((-1,h),(1,h[::-1][1:])):
            for wx,up in arc:
                up=min(1,up);cb=max(0,1-up*2.2)*2.4-max(0,up-.7)*2.4
                row.append((sgn*wx*w,lo+(cr-lo)*up,at+cb*max(0,1-r/2)-max(0,at-5)*.8*(1-up)**1.3))
        G.append(row)
    return np.array(G)
def cloaked2(f,pal=CRI):
    """the real cloak's outline at rest, with broad folds as in its in-game picture"""
    def put(part,P,lv,cut=0):
        Q=np.stack([P[...,0],24-P[...,1],-P[...,2]],-1);r,c=Q.shape[0]-1,Q.shape[1]-1;L=np.empty((r,c),object)
        for i in range(r):
            for j in range(c):L[i,j]=None if cut and i>=r-[0,1,0,2,1,0][j//2%6] else lv(i,j,r,c)
        mesh(f,part,Q,L,pal)
    fold=lambda i,j,r,c:3+1.2*np.sin(j*.75)+.7*np.sin(j*.33+1)-(i/r)*.8
    ring_=lambda R,turn,n,g,b,s:np.array([[(ring(a,rx+g),y-g*.7+s*max(0,np.cos(a))**2*i/(len(sub(R,2))-1),ringz(a,rz+g)+b*max(0,np.cos(a))**2*i/(len(sub(R,2))-1)) for a in np.radians(np.linspace(-turn,turn,n))] for i,(rx,rz,y) in enumerate(sub(R,2))])
    put('body',cloak(),fold,1);put('body',ring_(MANTLE,150,43,1.44,.3,1.2),lambda i,j,r,c:fold(i,j,r,c)+.6,1)
    put('body',ring_([(5,4.7,-1.5),(6.1,5.9,-1),(6.6,6.1,.4),(5.6,4.4,1.7)],180,31,.6,.8,.6),lambda i,j,r,c:4.4-i*.5)
    put('head',hood2(),lambda i,j,r,c:4.2-abs(j-c/2)/c*4+.6*np.sin(i*.9+j*.3)+(1 if i==0 else 0))
