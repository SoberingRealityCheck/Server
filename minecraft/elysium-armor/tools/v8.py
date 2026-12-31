"""Eighth round (cotton Hepatizon, Greek Copper): every part stays on under the cloak. Cloak drawn from elysium-cloaks' own outlines, with a roomier hood."""
from v7base import *
import fig
BRZ=P('23130e','432411','673a19','8c5626','b0783a','cf9c58','e6c088','f8e3bb')
SHK=P('09080d','121019','1c1826','292337','3e3551','62567a','9c91b0','e9e4f0')
def shakudo():
    """Moon healer. Hill temples. Laced plum plates over an undyed robe: cuirass, shoulders, forearms, hips and shins."""
    f=G(3);body(f,shirt=BONE[1:6],pants=SAGE[1:6]);f.as_('H')
    side=form(SHK,seams=(.34,.56,.78),tw=8,th=8,hi=(.45,.3),top=7)
    f.box('head',-5,23.4,-5,5,33,5,hand(['12333321','12222221','11222211','56777765','2......2','36....43','2accbba2','.abbaab.'],SHK,side,{'a':SAGE[2],'b':SAGE[4],'c':SAGE[5]}))
    cres=['.7......7.','.76....67.','.677..776.','..677776..','...6666...']
    f.box('head',-5,30.2,5.05,5,35.1,5.45,lambda k,w,h,rng:hand([r[::-1] for r in cres] if k=='B' else cres,SHK,None)('F',w,h,rng) if k in'FB' else base(1,1),faces='FB')
    f.as_('C');lace=None
    pl=lambda n,cut=None,hi=(.45,.35):form(SHK,seams=tuple((i+1)/n for i in range(n-1)),hi=hi,power=4.2,top=7,dec=lace,cut=cut)
    f.box('body',-4.6,11.6,-2.5,4.6,24.4,2.6,cloth4(BONE,mid=4.2,tw=10))
    f.box('body',-4.2,12.6,-2.95,4.2,22.4,3.4,pl(3))
    for x in(-3.6,2.2):f.box('body',x,22,-2.9,x+1.4,24.8,3.2,form(SAGE,mid=4,power=1.2,rim=False))
    mir(f,'arm',3.7,14,-2.6,8.7,24.4,2.6,cloth4(BONE,mid=4.2));mir(f,'arm',3.5,11.4,-2.95,9.2,16.4,3.5,cloth4(BONE,mid=4.2,cut=[0,1,2,0,0,3,1,0],dec=lambda k,a:a.__setitem__((0,slice(None),slice(0,3)),SAGE[4]) if k in'FBRL' else None))
    mir(f,'arm',8.9,12.6,-2.2,9.8,17,2.8,pl(2))
    for s_,pt in((1,'larm'),(-1,'rarm')):
        a=(3.6,9.5);x0,x1=a if s_>0 else (-a[1],-a[0]);f.box(pt,x0,17.4,-2.9,x1,25,3.1,pl(3,cut=[1,0,0,0,0,1]),r=[('z',-7*s_)],piv=(5*s_,25,0))
    f.as_('L');legs(f,cloth4(SAGE,mid=3.2),1.4)
    def sash(k,a):
        if k in'TD':return
        for x in range(a.shape[1]):a[0,x,:3]=SAGE[5];a[1,x,:3]=SAGE[3];a[2:,x,:3]=SAGE[2]
    skirt(f,cloth4(BONE,mid=4.0,cut=[0,3,1,0,2,4,0,1]),1.4,2.5,.7)
    mir(f,'leg',.2,6,-2.8,5.6,12,3.5,pl(2,cut=[1,0,0,0,1]),r=[('z',4)],piv=(2,12,0))
    f.box('body',-5,11,-3,5,13.6,3.2,form(SAGE,dec=sash))
    f.as_('B');mir(f,'leg',-.2,0,-2.6,4.6,2,3,form(LEA,mid=2.4,power=2));mir(f,'leg',.0,1.6,-2.9,4.6,4,3.3,form(SHK,hi=(.45,.4),top=7))
    return f
COT=P('6a5a44','8a775c','ab9777','c8b594','dfd0b3','eee3cb','f7f0de','fffaf0')
AEG=P('14283c','1d3d58','285577','346e97','4688b2','66a5c8','97c6dd','d2e8f0')
KNOT=BRICK[3];UMB=P('2b1c15','45301f')
def woven(kind,rows,col=UMB[0],alt=None,both=False):
    """a woven band in the cloth: stepped terraces, diamond twill or a Greek key, mirrored about the middle of each face"""
    def f(k,a):
        if k in'TD':return
        h,w=a.shape[:2];c=(w-1)/2
        def put(y,x,v):
            if 0<=y<h and a[y,x,3]>0:a[y,x,:3]=v
        for y0 in rows:
            y0=y0 if y0>=0 else h+y0
            for x in range(w):
                t=abs(((x-c+3)%6)-3)
                if kind=='step':
                    for r in range(3):
                        if t<=r+.5:put(y0+r,x,col)
                    put(y0+3,x,alt if alt is not None else col)
                elif kind=='diamond':
                    for r in range(5):
                        if abs(t+abs(r-2)-2)<.6:put(y0+r,x,col)
                        elif t+abs(r-2)<.6:put(y0+r,x,alt if alt is not None else col)
                elif kind=='key':
                    for r,p in enumerate(('###.','#.#.','#.##')):
                        if p[x%4]=='#':put(y0+r,x,col)
                else:put(y0,x,col)
    return f
def both(*fs):
    def f(k,a):
        for g in fs:g(k,a)
    return f
def hepatizon():
    """Coyote runner. Desert roads. Bronze strapped over undyed cotton, woven in brown and white with stepped and diamond bands."""
    f=G(4);body(f,shirt=COT[1:6],pants=LEA[1:6]);f.as_('H')
    F=(.3,-.3,.2,-.2,.3,-.4,.1,0)
    wrap=cloth4(COT,mid=4.2,folds=(.5,-.5,.3,-.3,.5,-.6,.2,0),tw=8,cut=[0,0,1,0,0,1,0,0])
    def shell(k,w,h,rng):
        a=wrap(k,w,h,rng)
        if a.shape[0]>5 and k in'RLB':a[3:5,:,:3]=[[LEA[4]],[LEA[1]]]
        return a
    f.box('head',-4.9,23.4,-5,4.9,32.8,4.6,shell)
    MASK=['5......5','54....45','44566544','2kk56kk2','33k56k33','.334533.','..3453..','...44...']
    f.box('head',-4.6,23.6,4.6,4.6,32.8,5.1,lambda k,w,h,rng:hand(MASK if k=='F' else [r[::-1] for r in MASK],BRZ,None,{'k':BLK})('F',w,h,rng) if k in'FB' else base(1,1),faces='FB')
    f.as_('C')
    f.box('body',-4.45,11.2,-2.45,4.45,24.3,2.45,cloth4(COT,mid=4.3,folds=F,tw=9,dec=both(woven('step',(2,)),woven('diamond',(7,),alt=KNOT))))
    mir(f,'arm',3.85,16,-2.45,8.45,24.35,2.45,cloth4(COT,mid=4.3,folds=F,dec=both(woven('step',(3,),alt=KNOT)),cut=[0,1,0,0,1]))
    f.box('body',-4.7,23,-2.8,4.7,24.8,3,cloth4(BRICK,mid=3.6))
    f.box('body',-3.8,14.6,2.2,3.8,22.8,3.4,hand(['24677642','35677653','24566542','13455431','.355553.','..3443..','...22...'],BRZ,form(BRZ)),faces='FRLT')
    f.box('body',-3.8,14.6,-2.95,3.8,22.8,-2.2,lambda k,w,h,rng:hand(['34566543','24566542','13455431','24566542','13455431','.345543.','..2332..'],BRZ,None)('F',w,h,rng) if k=='B' else form(BRZ)(k,w,h,rng),faces='BRLT')
    f.box('rarm',-9.4,18.2,-2.9,-3.8,25,3.1,form(BRZ,seams=(.45,),hi=(.45,.4),power=3.6,cut=[2,0,1,2,0,1,2]),r=[('z',8)],piv=(-4,25,0))
    mir(f,'arm',3.65,12.8,-2.75,8.75,16.6,2.8,form(BRZ,seams=(.5,),hi=(.45,.4),power=3))
    f.as_('L');legs(f,cloth4(LEA,mid=3.2),2)
    skirt(f,cloth4(COT,mid=4.3,folds=F,cut=[1,0,0,1,0,1,0,0],dec=both(woven('step',(2,),alt=KNOT))),4.6,4,.6)
    f.box('body',-4.9,11,-2.9,4.9,13.4,3.1,form(LEA,mid=2.6,power=1.4,dec=lambda k,a:a.__setitem__((slice(0,2),slice(3,5),slice(0,3)),TRQ[4]) if k=='F' else None))
    mir(f,'leg',.0,2.4,-2.9,4.7,7,3.2,form(BRZ,hi=(.45,.3),cut=[1,0,0,1]))
    f.as_('B');shoes(f,form(LEA,mid=2.7,power=2,dec=lambda k,a:a.__setitem__((-1,slice(1,None,2),slice(0,3)),BRZ[6]) if k=='F' else None),3)
    return f
def copper():
    """Coppersmith. Island workshops. A Greek helmet, breastplate and greaves gone green, over a blue linen tunic with a key-pattern hem."""
    f=G(2);body(f,shirt=AEG[1:6],pants=LEA[1:6]);f.as_('H')
    side=form(COP,seams=(.34,),tw=8,th=8,hi=(.45,.22),cut=[0,0,1,2,2,1,0,0],dec=verd(.35))
    # brow ridge, almond eyes, nose guard, cheek plates that nearly meet
    f.box('head',-5,23.4,-5,5,33,5,hand(['24677642','35566553','57777775','6..67..6','5..56..5','46....64','35....53','.v....v.'],COP,side,{'v':VER[4],'k':BLK}))
    f.box('head',-.7,27.2,4.9,.7,30.4,5.5,form(COP,mid=5,power=2),faces='FRL')
    def hair(k,w,h,rng):
        a=cloth4(AEG,mid=4,folds=(.9,-.9,.4,-1.1))(k,w,h,rng)
        if k in'RL':a[-1,:,:3]=COP[2]
        return a
    f.box('head',-.8,32.6,-5.3,.8,35.1,4.6,hair);f.box('head',-.8,28.6,-5.6,.8,33,-4.9,hair)
    f.as_('C');CR=COT[6]
    f.box('body',-4.45,11.2,-2.45,4.45,24.3,2.45,cloth4(AEG,mid=3.6,tw=9))
    mir(f,'arm',3.85,16.6,-2.45,8.45,24.35,2.45,cloth4(AEG,mid=3.6,dec=woven('key',(-3,),col=CR)))
    MUS=['5665.5665','466555664','457656754','345545543','356656653','345545543','v4555554v','wvv444vvw','.wwvvvww.'];MUS=[r.replace('.','5') if i<8 else r for i,r in enumerate(MUS)]
    BK=[r.replace('7','6') for r in ['456555654','356656653','345656543','345555543','344555443','334555433','v3444443v','wvv333vvw','.wwvvvww.']]
    f.box('body',-4.4,13.4,-2.95,4.4,22.8,3.4,lambda k,w,h,rng:hand(MUS if k=='F' else BK,COP,None,{'v':VER[3],'w':VER[5]})('F',w,h,rng) if k in'FB' else form(COP,mid=3.6,dec=verd(.4))(k,w,h,rng))
    for x in(-4,2.2):f.box('body',x,21.8,-2.9,x+1.8,24.9,3.1,form(LEA,mid=3.2,power=1.4,rim=False,dec=lambda k,a:a.__setitem__((-1,slice(None),slice(0,3)),COP[6]) if k=='F' else None))
    f.box('larm',3.8,19.4,-2.9,9.4,25,3.1,form(COP,seams=(),hi=(.45,.35),power=4,cut=[1,0,0,0,0,1],dec=verd(.4,2)),r=[('z',-13)],piv=(5,25,0))
    f.box('rarm',-8.8,13,-2.8,-3.6,16.4,2.8,form(LEA,mid=3.4,power=2,dec=lambda k,a:a.__setitem__((1,slice(1,None,2),slice(0,3)),LEA[6]) if k in'FBRL' else None))
    f.as_('L');legs(f,cloth4(LEA,mid=2.6),2)
    skirt(f,cloth4(AEG,mid=3.6,cut=[0,1,0,0,1],dec=woven('key',(-4,),col=CR)),4.2,4,.55)
    def strips(k,w,h,rng):
        a=form(LEA,mid=3.8,power=1.2,rim=False)(k,w,h,rng)
        if k in'FBRL':
            for x in range(a.shape[1]):
                if x%2:a[:,x,:3]=LEA[1]
                else:a[-1,x,:3]=COP[6];a[0,x,:3]=LEA[5]
        return a
    skirt(f,strips,8,5,.95)
    f.box('body',-4.8,11,-2.95,4.8,13,3,form(LEA,mid=2.8,power=1.4))
    f.as_('B');shoes(f,form(LEA,mid=3.1,power=2),2);f.as_('L')
    mir(f,'leg',-.05,1.6,-2.9,4.6,7.4,3.1,form(COP,hi=(.45,.3),power=3,cut=[1,0,0,0,1],dec=verd(.4)))
    return f
ring=lambda a,r:r*np.sign(np.sin(a))*abs(np.sin(a))**.7
ringz=lambda a,r:r*np.sign(np.cos(a))*abs(np.cos(a))**.7
GROW=1.4  # asked of the cloaks thread; 0.9 today
ARCH=[(6.4,2),(7.1,-2),(7.3,-6),(6.7,-10),(4.5,-12.7),(0,-14)]  # the cloaks thread's own numbers
ALONG=[(-6.6,1),(-2.4,1),(2,1),(6.4,1),(8.6,.8),(10,.5),(10.8,0)]
MANTLE=[(4.6,3.4,-.9),(8.2,4,-.6),(9.9,4.8,1.4),(10.4,5.6,4),(10.8,6.1,6.4)]
def grid3(f,part,pts,pal,up=1,cut=False):
    """a sheet of points as textured quads; coordinates: x, y down from the neck, z behind -> ours"""
    rows,cols=pts.shape[:2];Q=np.stack([pts[...,0],24-pts[...,1],-pts[...,2]],-1)
    pv=np.array(fig.PIV[part],float);Rm=np.eye(3)
    for a,d in fig.POSE.get(part,[]):Rm=fig.rot(a,d)@Rm
    Q=(Q-pv)@Rm.T+pv
    for r in range(rows-1):
        for c in range(cols-1):
            for A,B,C in((Q[r,c],Q[r,c+1],Q[r+1,c]),(Q[r+1,c+1],Q[r+1,c],Q[r,c+1])):
                u=B-A;v=C-A;n=np.cross(u,v);l=np.linalg.norm(n)
                if l<1e-6:continue
                k=2;t=np.zeros((k,k,4));L=3.1+[1.1,.2,-1,.1,.7,-.7][c%6]*.8+(1 if r==0 else 0)
                t[...,:3]=pal[int(np.clip(round(L),0,7))];t[...,3]=255;t[0,1,:3]=t[1,0,:3]=pal[int(np.clip(round(L-.5),0,7))]
                if cut and r==rows-2 and c%3==1:continue
                f.f.append((A,u/k*1.02,v/k*1.02,n/l,t))
def sub(p,n):
    p=np.array(p,float);i=np.arange(0,(len(p)-1)*n+1)/n;j=np.minimum(i.astype(int),len(p)-2);t=(i-j)[:,None];return p[j]*(1-t)+p[j+1]*t
def hoodpts():
    al=sub(ALONG,2);h=sub(ARCH,3);half=[(-w,y) for w,y in h]+[(w,y) for w,y in h[::-1][1:]]
    return np.array([[(x*k,-3.5+(y+3.5)*k,z+(2 if i==0 and y>-3 else 0)) for x,y in half] for i,(z,k) in enumerate(al)])
def ringsheet(rings,turn,n,back=.3,sag=1.2):
    rr=sub(rings,2);an=np.radians(np.linspace(-turn,turn,n))
    return np.array([[(ring(a,rx+GROW),y-GROW*.7+sag*max(0,np.cos(a))**2*i/(len(rr)-1),ringz(a,rz+GROW)+back*max(0,np.cos(a))**2*i/(len(rr)-1)) for a in an] for i,(rx,rz,y) in enumerate(rr)])
def cloak():
    an=np.radians(np.linspace(-156,156,43));return np.array([[(ring(a,(9.3+GROW)*(1+.25*v)),1.2+19*v+.7*np.sin(i*1.1)*v,ringz(a,(3.6+GROW)*(1+.25*v)+1.2*v)) for i,a in enumerate(an)] for v in np.linspace(0,1,12)])
def cloaked(fn,up=1,pal=WOOL):
    f=fn();grid3(f,'body',cloak(),pal,cut=True);grid3(f,'body',ringsheet(MANTLE,150,43),pal,cut=True)
    grid3(f,'body',ringsheet([(4.9,4.6,-1.6),(6.2,6,-1.3),(6.8,6.5,0),(5.6,4.6,1.2)],180,31,.8,.6),pal)
    if up:grid3(f,'head',hoodpts(),pal)
    return f
SETS=[('Copper',copper),('Steel',steel),('Shakudo',shakudo),('Hepatizon',hepatizon)]
