"""Carbon Leather: Tattered Leather (v12) with old world carbon fiber sewn in where it takes a knock. Same outfit, same dyeable leather."""
from v12 import *
from v12 import _matcha,_now
CAR=P('0b0c0e','131418','1c1e23','272a30','363a42','4a4f59','6b727e','98a1ac')    # as the Carbon Fiber item, cool and near black
def twill(mid=2.7,power=2.6,cut=None,seams=(),rim=True):
    """a pressed sheet: a soft highlight like metal's, with the diagonal of the weave over it"""
    def p(k,w,h,rng):
        s=sorted({0,h,*(int(round(v*h)) for v in seams)});L=np.zeros((h,w))
        for a,b in zip(s,s[1:]):
            for y in range(a,b):
                for x in range(w):
                    u,v=(x+.5)/w-.42,(y-a+.5)/(b-a)-.3
                    L[y,x]=mid+power*np.exp(-(u*u*9+v*v*7))*(1 if k in'FBRL' else .5)+(.75,.75,-.55,-.55)[(x-y)%4]-(1.1 if y==b-1 and b-a>1 else 0)
            if rim and k in'FBRL' and b-a>1:L[a,:]=np.maximum(L[a,:],mid+2.1)
        if k=='D':
            if cut:return base(w,h)                                             # a torn hem has no underside to show
            L[:]=.6
        return q(CAR,L,cut if k in'FBRL' else None)
    return lambda k,w,h,rng:edge(p,CAR[5])(k,w,h,rng)
def carbon():
    f=G(5);body(f,shirt=SK,pants=SK);M,ML=_matcha('humanoid'),_matcha('humanoid_leggings');uv=_now.boxuv
    ST=[STRAPS[min(len(STRAPS)-1,int(i*len(STRAPS)/8))] for i in range(8)]
    def plain(m,c=None):
        def p(k,w,hh,rng):
            L=np.array([[m+(.8 if y==0 else -.9 if y>hh*.7 else 0)+(-.8 if x%4==3 and k in'FBRL' else 0) for x in range(w)] for y in range(hh)]);return q(TAT,L,c if k in'FBRL' else None)
        return p
    h=lambda c=None,m=4.2:edge(plain(m,c),TAT[5])
    s_=lambda m=3.6:form(ST,mid=m,power=1.4,rim=False)
    # the same mask, its front pressed from carbon, with a filter at each cheek
    f.as_('H')
    for s in(1,-1):
        f.box('head',*((0,24.4,4.75,4.5,27,5.15) if s>0 else(-4.5,24.4,4.75,0,27,5.15)),h(None,4),r=[('y',12*s)],piv=(0,25,5.1),faces='FRLTD')
        f.box('head',*((0,23.4,5,3.6,26.1,5.5) if s>0 else(-3.6,23.4,5,0,26.1,5.5)),twill(3),r=[('y',12*s)],piv=(0,25,5.1))
        f.box('head',*((2.6,23.5,4.3,4.9,25.6,5.7) if s>0 else(-4.9,23.5,4.3,-2.6,25.6,5.7)),twill(2.2,3.4),r=[('y',26*s)],piv=(s*3.6,24.5,5))
        f.box('head',*((4.1,24.7,-4.4,4.5,25.8,4.4) if s>0 else(-4.5,24.7,-4.4,-4.1,25.8,4.4)),s_(3.6))
    f.box('head',-4.5,24.7,-4.55,4.5,25.8,-4.1,s_(3.6));f.box('head',-.9,24.3,-5,.9,26.2,-4.5,twill(3))
    f.box('head',-.5,23.5,5.3,.5,26,5.75,twill(3.4))
    # the same shirt and crossed harness; a plate on the heart, three down the spine, one great shoulder, bracers
    f.as_('C');f.box('body',-4.35,12,-2.35,4.35,24.2,2.35,uv(M,16,16,8,12,4),faces='FBRL')
    bar=lambda x0,x1,y0,y1,z0,z1,a,px,py,m=3.6:f.box('body',x0,y0,z0,x1,y1,z1,s_(m),r=[('z',a)],piv=(px,py,0))
    bar(-4.9,4.9,16.4,17.7,2.4,3,-39,0,16.9);bar(-4.9,4.9,16.4,17.6,-2.8,-2.4,39,0,16.9)
    f.box('body',.3,17.6,2.8,4.5,22.6,3.4,twill(2.7,3.2,[1,0,0,1]),r=[('z',7),('x',-3)],piv=(2.4,22,3))
    f.box('body',.8,15,2.7,4.2,18,3.2,h([0,1,0,2],4.4),r=[('z',12),('x',-3)],piv=(2.4,18,3))
    for i,(w,y) in enumerate(((2.6,20),(2.2,17.2),(1.7,14.4))):f.box('body',-w,y,-3,w,y+3.4,-2.6,twill(2.9,2.6,[1,0,0,1] if i<2 else [1,0,1]),r=[('x',3)],piv=(0,y+3.4,-2.9))
    f.box('body',-4.6,12,-2.65,4.6,13.5,2.75,s_(3.4),r=[('z',-2)],piv=(0,12.6,0))
    for x in(-3.2,2.2):f.box('body',x,23.7,-2.5,x+1,24.4,2.6,s_(4))
    lb(f,'larm',3.55,17.7,-2.6,8.7,20.6,2.65,h([1,1,0,0,1,1],3.6),rz=6)
    lb(f,'larm',3.7,18.7,-2.75,8.9,21.2,2.85,twill(2.3,2.6),rz=8);lb(f,'larm',3.6,20.4,-2.85,9,22.9,2.95,twill(2.7,2.8),rz=3);lb(f,'larm',3.5,22.1,-2.75,9,25,2.85,twill(3,3),rz=-5,piv=(5,25,0))
    lb(f,'rarm',3.65,20.8,-2.55,8.6,24.7,2.6,h([1,1,0,0,1,1],4.4),rz=-6,piv=(5,25,0))
    for s,lo in(('l',13.2),('r',13.8)):
        lb(f,s+'arm',3.7,lo-.4,-2.45,8.6,lo+3.6,2.5,h(None,4.2),rz=2)
        lb(f,s+'arm',5.6,lo-.9,-2.75,9.1,lo+4.3,2.85,twill(2.7,3,[1,0,0,0,0,1]),rz=2)
        lb(f,s+'arm',3.6,lo+1.1,-2.95,9.3,lo+2,3.05,s_(4),rz=2)
    # the same trousers, one knee plate
    f.as_('L')
    def cutrows(a,n):
        a=a.copy()
        for x in range(a.shape[1]):a[a.shape[0]-n[x%len(n)]:,x,3]=0
        return a
    tr=lambda n:(lambda k,w,hh,rng:cutrows(uv(ML,0,16,4,12,4)(k,w,hh,rng),n))
    lb(f,'rleg',-.1,0,-2.3,4.35,12.1,2.35,tr([4,4,5,5]));lb(f,'lleg',-.1,0,-2.3,4.35,12.1,2.35,tr([5,5,4,4]))
    lb(f,'rleg',1,7.4,2.3,3.4,9.8,2.75,h([0,1,0],5),rz=-7)
    lb(f,'lleg',.1,7,-1.2,4.8,10.9,2.9,twill(2.8,3,[1,0,0,0,1]),rz=3);lb(f,'lleg',-.15,8.6,-2.6,4.95,9.4,3.1,s_(3.8),rz=3)
    f.box('body',-4.7,11,-2.7,4.7,12.6,2.8,s_(3));f.box('body',.8,10.8,2.8,2.4,12.8,3.2,twill(3.4))
    # the same boots with shin guards and capped toes
    f.as_('B')
    def bt(k,w,hh,rng):
        a=form(TAT,mid=3.9,power=1.6,rim=False)(k,w,hh,rng)
        if k in'FBRL':
            for x in range(a.shape[1]):a[:(0,2,1,0,1,2)[x%6],x,3]=0
        return a
    two(f,'leg',-.1,0,-2.4,4.45,5.6,2.45,bt);two(f,'leg',-.15,0,-2.55,4.6,1.5,2.7,form(TAT,mid=3,power=1.4));two(f,'leg',-.2,-.05,1.2,4.65,1.8,3.3,twill(2.5))
    two(f,'leg',.4,1.7,1.4,4.7,6.4,2.95,twill(2.8,3,[0,0,0,1]),rx=-2);two(f,'leg',-.15,3.2,-2.6,4.8,4,3.1,s_(3.6))
    return f
carbon.bare=True
SETS['Carbon Leather']=carbon;DYE['Carbon Leather']=dict(H=[TAT],C=[TAT],L=[TAT],B=[TAT])
if __name__=='__main__':
    import sys
    im=Image.new('RGB',(4*400,520),(203,205,196));pose(IDLE)
    for i,(fn,y) in enumerate(((leather,-30),(leather,152),(carbon,-30),(carbon,152))):
        r=fn().render(yaw=y,sc=13,W=400,H=520,cy=17.7);im.paste(r,(i*400,0),r)
    im.save(sys.argv[1])
