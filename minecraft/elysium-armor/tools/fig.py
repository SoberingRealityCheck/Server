"""Tiny software renderer for blocky armor sketches: one texel per model pixel, orthographic, z-buffered."""
import numpy as np, random, zlib
from PIL import Image
def hx(s): return np.array([int(s[i:i+2],16) for i in (0,2,4)],float)
def P(*s): return [hx(c) for c in s]
def rot(axis,deg):
    a=np.radians(deg);c,s=np.cos(a),np.sin(a)
    return np.array({'x':[[1,0,0],[0,c,-s],[0,s,c]],'y':[[c,0,s],[0,1,0],[-s,0,c]],'z':[[c,-s,0],[s,c,0],[0,0,1]]}[axis])
PIV={'head':(0,24,0),'body':(0,12,0),'rarm':(-5,22,0),'larm':(5,22,0),'rleg':(-2,12,0),'lleg':(2,12,0),None:(0,0,0)}
POSE={'rarm':[('x',14),('z',-4)],'larm':[('x',-12),('z',4)],'rleg':[('x',-13)],'lleg':[('x',13)],'head':[('y',-9)]}
class Fig:
    def __init__(s,seed=1): s.f=[];s.seed=seed;s.n=0
    def box(s,part,x0,y0,z0,x1,y1,z1,paint,r=None,piv=None,faces='FBRLTD'):
        """r: extra rotations [(axis,deg)] about piv (default box center top)."""
        s.n+=1
        if piv is None: piv=((x0+x1)/2,y1,(z0+z1)/2)
        dx,dy,dz=x1-x0,y1-y0,z1-z0
        D={'F':((x0,y1,z1),(1,0,0),(0,-1,0),dx,dy),'B':((x1,y1,z0),(-1,0,0),(0,-1,0),dx,dy),
           'R':((x1,y1,z1),(0,0,-1),(0,-1,0),dz,dy),'L':((x0,y1,z0),(0,0,1),(0,-1,0),dz,dy),
           'T':((x0,y1,z0),(1,0,0),(0,0,1),dx,dz),'D':((x0,y0,z1),(1,0,0),(0,0,-1),dx,dz)}
        N={'F':(0,0,1),'B':(0,0,-1),'R':(1,0,0),'L':(-1,0,0),'T':(0,1,0),'D':(0,-1,0)}
        torn={}                                      # a thin panel is torn right through: its back has the holes of its front
        for k in faces:
            o,u,v,w,h=D[k]
            if w<=0.01 or h<=0.01: continue
            tw,th=max(1,int(np.ceil(w-.05))),max(1,int(np.ceil(h-.05)))
            rng=random.Random(zlib.crc32(f'{s.seed}.{s.n}.{k}'.encode()))
            t=paint(k,tw,th,rng)
            if k in 'FB' and dz<=1.6 or k in 'RL' and dx<=1.6:
                m=torn.get({'F':'B','B':'F','R':'L','L':'R'}[k])
                if m is not None and m.shape==t.shape and m[...,3].any() and t[...,3].any():
                    m=m[:,::-1];t=t.copy();gap=(t[...,3]==0)&(m[...,3]>0);t[gap]=m[gap];t[m[...,3]==0]=0
                torn[k]=t
            th,tw=t.shape[:2];o=np.array(o,float);u=np.array(u,float)*w/tw;v=np.array(v,float)*h/th;n=np.array(N[k],float)
            for a,d in (r or []):
                R=rot(a,d);o=R@(o-piv)+piv;u=R@u;v=R@v;n=R@n
            pv=np.array(PIV[part],float)
            for a,d in (POSE.get(part,[]) if part else []):
                R=rot(a,d);o=R@(o-pv)+pv;u=R@u;v=R@v;n=R@n
            s.f.append((o,u,v,n,t))
    def render(s,yaw=-32,pitch=14,sc=10,W=360,H=460,sil=False,cy=17,ss=2):
        sc*=ss;W*=ss;H*=ss
        R=rot('x',pitch)@rot('y',yaw)
        img=np.zeros((H,W,4));zb=np.full((H,W),-1e9)
        L=np.array([-.45,.75,.6]);L/=np.linalg.norm(L)
        for o,u,v,n,t in s.f:
            h,w=t.shape[:2]
            o2=R@(o-np.array([0,cy,0]));u2=R@u;v2=R@v;n2=R@n
            if n2[2]<0:n2=-n2;back=.8
            else: back=1
            O=np.array([W/2+o2[0]*sc,H/2-o2[1]*sc]);U=np.array([u2[0],-u2[1]])*sc;V=np.array([v2[0],-v2[1]])*sc
            M=np.array([[U[0],V[0]],[U[1],V[1]]]);d=np.linalg.det(M)
            if abs(d)<1e-3: continue
            I=np.linalg.inv(M);C=np.array([O,O+U*w,O+V*h,O+U*w+V*h])
            a0,a1=C.min(0),C.max(0);xs=np.arange(max(0,int(a0[0])),min(W,int(a1[0])+2));ys=np.arange(max(0,int(a0[1])),min(H,int(a1[1])+2))
            if len(xs)==0 or len(ys)==0: continue
            X,Y=np.meshgrid(xs+.5-O[0],ys+.5-O[1]);a=I[0,0]*X+I[0,1]*Y;b=I[1,0]*X+I[1,1]*Y
            ok=(a>=0)&(a<w)&(b>=0)&(b<h);z=o2[2]+a*u2[2]+b*v2[2]
            tex=t[np.clip(b,0,h-1).astype(int),np.clip(a,0,w-1).astype(int)]
            sub=np.s_[ys[0]:ys[-1]+1,xs[0]:xs[-1]+1]
            ok&=(tex[...,3]>0)&(z>zb[sub]+1e-4)
            li=(.60+.46*max(0,n2@L)+.08*n2[1])*back
            col=np.concatenate([np.clip(tex[...,:3]*li*1.03,0,255),np.full(tex.shape[:2]+(1,),255.)],2)
            img[sub][ok]=col[ok];zb[sub][ok]=z[ok]
        if sil: img[img[...,3]>0]=[30,32,38,255]
        return Image.fromarray(img.astype('uint8')).resize((W//ss,H//ss),Image.BOX)
# ---------- paints ----------
def base(w,h): return np.zeros((h,w,4))
def fill(pal,idx):
    a=np.zeros(idx.shape+(4,));p=np.array(pal);a[...,:3]=p[np.clip(idx,0,len(pal)-1)];a[...,3]=255;return a
def metal(pal,dec=None,worn=.10,flat=False):
    def f(k,w,h,rng):
        i=np.full((h,w),2)
        for y in range(h):
            for x in range(w):
                if not flat and h>3 and y<h*.4 and x<w*.7:i[y,x]=3
                if h>4 and y>h*.75:i[y,x]=min(i[y,x],1)
                if rng.random()<worn:i[y,x]+=rng.choice([-1,1])
        if w>2 and h>2:
            i[-1,:]=1;i[:,-1]=np.minimum(i[:,-1],1);i[0,:]=3;i[0,:max(1,w//2)]=4;i[-1,-1]=0
        a=fill(pal,i)
        if dec:dec(k,a,rng)
        return a
    return f
def cloth(pal,dec=None,fray=0,hem=None):
    def f(k,w,h,rng):
        col=[rng.choice([1,2,2,3]) for _ in range(w)]
        for x in range(1,w):
            if abs(col[x]-col[x-1])>1:col[x]=2
        i=np.array([[col[x]+(1 if y==0 and h>3 else 0)-(1 if y>h*.8 and h>4 else 0)+(rng.choice([-1,1]) if rng.random()<.07 else 0) for x in range(w)] for y in range(h)])
        a=fill(pal,i)
        if hem is not None and k in'FBRL' and h>2:a[-1,:,:3]=hem
        if dec:dec(k,a,rng)
        if fray and k in'FBRL':
            for x in range(w):
                c=rng.choice(range(0,fray+1))
                if c:a[h-c:,x,3]=0
        return a
    return f
def leather(pal,dec=None,stitch=False):
    def f(k,w,h,rng):
        i=np.array([[2+(rng.choice([-1,1]) if rng.random()<.22 else 0) for x in range(w)] for y in range(h)])
        if h>2:i[0,:]=3;i[-1,:]=1
        a=fill(pal,i)
        if stitch and w>3 and h>3:
            for y in range(1,h,2):a[y,0,:3]=pal[4];a[y,-1,:3]=pal[4]
        if dec:dec(k,a,rng)
        return a
    return f
def quilt(pal,dec=None,n=3):
    def f(k,w,h,rng):
        i=np.array([[1 if (x+y)%n==0 or (x-y)%n==0 and n>2 and (x+y)%2==0 else (3 if (x+y)%n==1 else 2) for x in range(w)] for y in range(h)])
        a=fill(pal,i)
        if dec:dec(k,a,rng)
        return a
    return f
def mail(pal,dec=None,fray=0):
    def f(k,w,h,rng):
        i=np.array([[(3 if (x+y)%2 else 1)+(1 if y%4==0 and (x+y)%2 else 0)+(-1 if rng.random()<.12 else 0) for x in range(w)] for y in range(h)])
        a=fill(pal,i)
        if fray and k in 'FBRL':
            for x in range(w):
                if x%2:a[-1,x,3]=0
        if dec:dec(k,a,rng)
        return a
    return f
def scales(pal,edge=None,dec=None):
    def f(k,w,h,rng):
        a=fill(pal,np.array([[ [3,2,0][y%3]+(1 if (x+(y//3))%3==0 and y%3==0 else 0) for x in range(w)] for y in range(h)]))
        if edge is not None:
            for y in range(2,h,3):
                for x in range(w):
                    if (x+y//3)%4==0:a[y,x,:3]=edge
        if dec:dec(k,a,rng)
        return a
    return f
def solid(c):
    c=hx(c) if isinstance(c,str) else c
    return lambda k,w,h,rng:np.concatenate([np.tile(c,(h,w,1)),np.full((h,w,1),255.)],2)
def grid(rows,key):
    """Text-grid texture for the front face; other faces use solid of first key."""
    def f(k,w,h,rng):
        a=base(w,h)
        for y,r in enumerate(rows[:h]):
            for x,c in enumerate(r[:w]):
                if c in key:a[y,x,:3]=hx(key[c]);a[y,x,3]=255
        return a
    return f
def px(a,x,y,c):
    h,w=a.shape[:2]
    if -h<=y<h and -w<=x<w:a[y,x,:3]=hx(c) if isinstance(c,str) else c;a[y,x,3]=255
def clear(a,x0,y0,x1,y1):a[max(0,y0):y1,max(0,x0):x1,3]=0
def mir(fig,part,*a,**k):
    """Add the box to both arms/legs, mirrored. Give coordinates for the +x side."""
    x0,y0,z0,x1,y1,z1=a[:6]
    fig.box('l'+part,*a,**k)
    k2=dict(k)
    if k.get('r'):k2['r']=[(q,-d if q in'yz' else d) for q,d in k['r']]
    if k.get('piv'):k2['piv']=(-k['piv'][0],)+tuple(k['piv'][1:])
    fig.box('r'+part,-x1,y0,z0,-x0,y1,z1,*a[6:],**k2)
# ---------- the wearer ----------
SK=P('6b4a38','86604a','9c7359','ab8267','b98f72')
def body(fig,shirt=P('3a3a40','44444b','4d4d55','56565f','5f5f68'),pants=P('2f2c2c','383434','413c3b','494443','514b4a')):
    def face(k,a,rng):
        if k=='F':
            for x,y,c in [(1,4,'e8e4dc'),(2,4,'33414a'),(5,4,'33414a'),(6,4,'e8e4dc'),(3,6,'74503e'),(4,6,'74503e')]:px(a,x,y,c)
            a[:1,:,:3]=hx('3a2a22');px(a,0,1,'3a2a22');px(a,7,1,'3a2a22')
        elif k=='B':a[:6,:,:3]=hx('3a2a22')
        elif k in'RL':a[:3,:,:3]=hx('3a2a22')
        elif k=='T':a[...,:3]=hx('3a2a22')
    fig.box('head',-4,24,-4,4,32,4,cloth(SK,face))
    fig.box('body',-4,12,-2,4,24,2,cloth(shirt))
    def hand(k,a,rng):
        if k in'FBRL':a[8:,:,:3]=SK[2]
    mir(fig,'arm',4,12,-2,8,24,2,cloth(shirt,hand))
    mir(fig,'leg',0,0,-2,4,12,2,cloth(pants))
