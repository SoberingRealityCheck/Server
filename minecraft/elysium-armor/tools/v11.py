"""Eleventh round: Clay's references, built only from flat boxes and thin panels that are tilted and overlapped."""
from tk import *
GREY=P('15171c','1f2229','2b2f38','3a3f4a','4d5360','676e7c','8b929f','b9bfc9')
def pn(f,part,x0,y0,x1,y1,z,p,rx=0,rz=0,ry=0,back=False,t=.35,piv=None):
    """thin panel hanging in front of (or behind) the body, hinged at its top edge; +rx swings the hem away from the body"""
    s=-1 if back else 1;z0,z1=(z,z+t) if s>0 else (-z-t,-z)
    f.box(part,x0,y0,z0,x1,y1,z1,p,r=[('x',-rx*s),('y',ry),('z',rz)],piv=piv or ((x0+x1)/2,y1,s*z))
def side(f,part,y0,y1,x,z0,z1,p,rz=0,t=.35,rx=0):
    """thin panel hanging at the outer side of a limb, hinged at the top"""
    s=1 if part[0]=='l' else -1;a,b=(x,x+t) if s>0 else (-x-t,-x);f.box(part,a,y0,z0,b,y1,z1,p,r=[('x',rx),('z',rz*s)],piv=(s*x,y1,(z0+z1)/2))
def lb(f,part,x0,y0,z0,x1,y1,z1,p,rz=0,rx=0,piv=None):
    """box on the left limb, mirrored for the right; +rz swings its bottom outward"""
    s=1 if part[0]=='l' else -1;a,b=(x0,x1) if s>0 else (-x1,-x0);pv=piv or ((x0+x1)/2,y1,(z0+z1)/2);f.box(part,a,y0,z0,b,y1,z1,p,r=[('x',rx),('z',rz*s)],piv=(s*pv[0],pv[1],pv[2]))
def two(f,kind,*a,**k):
    for s in'lr':lb(f,s+kind,*a,**k)
def roll(pal,mid=3.6,o=0):
    """wound cloth: slanting folds"""
    def p(k,w,h,rng):
        return q(pal,np.array([[mid+[.8,.1,-1][(y+(x+2*o+3*'FRBLTD'.index(k))//4)%3]+(.7 if y==0 else -.6 if y==h-1 else 0) for x in range(w)] for y in range(h)]))
    return p
def edge(p,col,rows=(-1,)):
    def g(k,w,h,rng):
        a=p(k,w,h,rng)
        if k in'FBRL':
            for r in rows:
                rr=r if r>=0 else a.shape[0]+r
                for x in range(a.shape[1]):
                    y=rr
                    while y>=0 and a[y,x,3]==0:y-=1
                    if y>=0:a[y,x,:3]=col;a[y,x,3]=254                 # 254 marks where an armor trim goes
        return a
    return g
def baggy(f,pal,mid=3.5,full=1.0,seed=0):
    p=cloth4(pal,mid=mid,folds=(.9,-.6,.4,-1.1,.7,-.3,-.9,.3))
    two(f,'leg',-.05,9.4,-2.4,4.5,12.1,2.4,p);two(f,'leg',-.05,4.8,-2.5-full*.4,4.6+full,9.8,2.5+full*.6,p,rz=2);two(f,'leg',0,3.4,-2.5,4.6,5.4,2.6,cloth4(pal,mid=mid-1.2))
def wrapboots(f,pal,wrap,h=4.6):
    def p(k,w,hh,rng):
        a=form(pal,mid=3,power=1.8)(k,w,hh,rng)
        if k in'FBRL':
            for y in range(a.shape[0]):
                for x in range(a.shape[1]):
                    if (y*2+x)%4==0:a[y,x,:3]=wrap[4]
        return a
    two(f,'leg',-.05,1.4,-2.45,4.5,h,2.55,p);two(f,'leg',-.15,0,-2.6,4.7,1.6,3.5,form(pal,mid=2.8,power=1.8))
def steel():
    """Gatekeeper, the heavy one: wedge visor, dark scarf, pointed breastplate, one great layered shoulder, split blue coat."""
    f=G(1);body(f,shirt=IND[0:5],pants=GREY[0:5]);f.as_('H')
    sd=form(STEEL,seams=(.3,),tw=8,th=8,hi=(.45,.5),mid=2.9)
    f.box('head',-4.75,24.4,-4.8,4.75,32.8,4.4,sd)
    f.box('head',-3.6,32.6,-3.8,3.6,33.6,3.6,form(STEEL,mid=3.8,power=2))
    V=['56667','34556','kkkk6','34566','23456','2k3k5','.3445','..345'];
    for s in(1,-1):
        g=lambda k,w,h,rng,s=s:hand(V if s<0 else [r[::-1] for r in V],STEEL,None,{'k':BLK})('F',w,h,rng) if k in'FB' else form(STEEL,mid=4)(k,w,h,rng)
        x0,x1=(0,5.2) if s>0 else(-5.2,0);f.box('head',x0,23.6,5.4,x1,31.6,5.9,g,r=[('y',16*s)],piv=(0,28,5.9),faces='FBRL')
    f.box('head',-.7,31.2,-5.2,.7,34.8,5.6,form(STEEL,mid=4.4,power=2),r=[('x',-4)],piv=(0,33,0))
    f.box('head',-5,24.2,-5.4,5,27.2,-4.8,form(STEEL,seams=(.5,),mid=3.4),r=[('x',14)],piv=(0,27.2,-4.8))
    nape=lambda c:cloth4(IND,mid=3.6,cut=c,folds=(.8,-.6,.5,-1,.2))
    f.box('head',-4.5,22,-4.75,4.5,25.4,-4.3,nape([1,0,2,0,0,1,0,2,1]),r=[('x',8)],piv=(0,25.4,-4.5))
    for s in(1,-1):f.box('head',*((4.3,22.8,-4.5,4.75,25,1.6) if s>0 else(-4.75,22.8,-4.5,-4.3,25,1.6)),nape([0,1,0,0,1,0]),r=[('z',10*s)],piv=(s*4.5,25,0))
    f.as_('C');coat(f,IND,mid=3.1,lo=17,cut=(0,1,0,2,1))
    B=['3567765','4677654','3566543','2455432','1344321']
    f.box('body',-4.2,17.9,-2.9,4.2,23,3.7,hand(['24677642','35677653','24566542','23555432','13444321','12333210'],STEEL,form(STEEL,seams=(.5,),mid=3.2,hi=(.5,.35))))
    f.box('body',-2.95,15,2.7,2.95,20.9,3.5,hand(['234566','223456','222345','222235','222226','666666'],STEEL,form(STEEL,mid=4)),r=[('z',-45)],piv=(0,17.95,3))
    f.box('body',-3.9,14,-2.95,3.9,18,-2.4,edge(form(STEEL,seams=(.5,),mid=3.2,cut=[2,1,0,0,0,0,1,2]),STEEL[6]))
    # great left shoulder
    pl=lambda c:edge(form(STEEL,mid=2.7,power=2.2,hi=(.45,.3),cut=c),STEEL[5])
    lb(f,'larm',3.6,17.6,-2.9,9.3,20.4,3.1,pl([1,0,0,1,0,0]),rz=9);lb(f,'larm',3.6,19.8,-2.95,9.2,22.6,3.2,pl([0,1,0,0,1,0]),rz=6,piv=(6,22.6,0))
    lb(f,'larm',3.5,21.9,-3,9,25,3.3,form(STEEL,mid=3.4,power=3.8,hi=(.45,.4),dec=None),rz=-9,piv=(5,25,0));lb(f,'larm',4.4,24,-1.8,7.6,25.6,2,form(STEEL,mid=4.6,power=2),rz=-9,piv=(5,25,0))
    # right: two leather petals over the sleeve
    lb(f,'rarm',3.6,21.6,-2.8,8.8,24.9,2.9,edge(form(LEA,mid=3.4,power=2,cut=[1,0,0,1,0]),LEA[6]),rz=-7,piv=(5,25,0))
    lb(f,'larm',3.7,12.4,-2.7,8.7,14.8,2.7,form(STEEL,mid=3.4,power=3.4));lb(f,'larm',3.6,14.4,-2.9,9,17.2,3,pl(None),rz=5)
    lb(f,'rarm',3.7,12.4,-2.65,8.6,16.6,2.65,form(LEA,seams=(.34,.67),mid=3.2,power=1.8))
    # scarf: two tilted rolls and a point turned on its corner
    f.box('body',-4.9,22.4,-2.95,4.9,25.2,4.2,roll(GREY,3.4),r=[('x',9)],piv=(0,24,-2.9));f.box('body',-2.5,20.6,3.7,2.5,25.6,4.2,roll(GREY,3,1),r=[('z',45),('x',5)],piv=(0,23.1,3.9))
    f.box('body',-4.4,24.4,-2.8,4.6,26,4,roll(GREY,4,2),r=[('x',5),('z',4)],piv=(0,25,0))
    f.as_('L');baggy(f,GREY,3.2,.5)
    c_=lambda cut:edge(cloth4(IND,mid=3.8,cut=cut,folds=(.8,-.6,.5,-1,.2)),IND[6])
    pn(f,'lleg',.2,2,4.8,12.4,2.9,c_([0,1,0,2,0]),rx=9,rz=3);pn(f,'rleg',-4.8,5,-1.4,12.4,2.9,c_([1,0,2]),rx=8,rz=-5)
    pn(f,'lleg',-.1,2.4,5,12.4,2.5,c_([1,0,2,0,1]),rx=8,rz=3,back=True);pn(f,'rleg',-5,3.4,.1,12.4,2.5,c_([0,2,0,1,0]),rx=8,rz=-3,back=True)
    lb(f,'lleg',.9,6.2,-2.9,5.5,9.4,3.3,pl([1,0,0,0,1]),rz=8);lb(f,'lleg',.9,8.6,-2.8,5.1,12,3.2,pl(None),rz=5)
    f.box('body',-4.7,11.2,-2.9,4.7,13.2,3.1,form(LEA,mid=2.8,power=1.6));f.box('body',-1.2,10.9,3,1.2,13.5,3.5,form(STEEL,mid=4,power=3))
    f.as_('B');wrapboots(f,LEA,IND,4);lb(f,'lleg',.3,1,2.4,4.2,4,3.4,pl(None),rx=-5);lb(f,'rleg',.3,1,2.4,4.2,4,3.4,pl(None),rx=-5)
    return f
STP=lambda y0,o=0:woven('step',(y0,),alt=BRICK[3])
def hepatizon():
    """Coyote runner, the light one: ragged cotton poncho cut on the slant, one bronze shoulder, bent mask, wraps."""
    f=G(4);body(f,shirt=COT[1:6],pants=LEA[1:6]);f.as_('H')
    wr=cloth4(COT,mid=4.2,folds=(.5,-.5,.3,-.3,.5,-.6,.2,0))
    def shell(k,w,h,rng):
        a=wr(k,w,h,rng)
        if k in'RLB' and a.shape[0]>5:a[2:4,:,:3]=[[LEA[4]],[LEA[1]]]
        return a
    f.box('head',-4.6,24,-4.7,4.6,32.6,4.3,shell)
    M_=['....6','..655','45566','4kk67','34k56','.3456','..345','...34','....3'];
    for s in(1,-1):
        g=lambda k,w,h,rng,s=s:hand(M_ if s<0 else [r[::-1] for r in M_],BRZ,None,{'k':BLK})('F',w,h,rng) if k in'FB' else base(1,1)
        x0,x1=(0,5.3) if s>0 else(-5.3,0);f.box('head',x0,24,5.35,x1,33,5.8,g,r=[('y',17*s)],piv=(0,28,5.8),faces='FB')
    for s in(1,-1):f.box('head',s*3.6-.9,31.2,3.9,s*3.6+.9,34.2,4.6,hand(['6.','65','55'] if s>0 else['.6','56','55'],BRZ,form(BRZ,mid=4)),r=[('z',-10*s),('x',-8)],piv=(s*3.6,31.2,4.2))
    f.as_('C');coat(f,LEA,mid=3,lo=15)
    F=(.4,-.3,.2,-.5,.5,-.4,.1,0);pc=lambda cut,y0:cloth4(COT,mid=4.4,folds=F,cut=cut,dec=both(STP(y0),lambda k,a:None))
    f.box('body',-4.7,17.6,-2.85,4.7,24.7,3,cloth4(COT,mid=4.3,folds=F))
    pn(f,'body',-5,13.4,5,21.4,3,pc([0,1,0,0,1,0,2,0,1,0],3),rx=5,rz=10,piv=(0,20,3));pn(f,'body',-5,13.8,5,21.4,2.55,pc([0,1,0,0,1,0,2,0,1,0],3),rx=1.5,rz=10,back=True,t=.3,piv=(0,20,-2.6))
    lb(f,'larm',3.7,20.4,-2.75,8.8,24.9,2.85,cloth4(COT,mid=4.5,folds=F),rz=-5,piv=(5,25,0));lb(f,'larm',3.4,14.4,-2.95,9.1,21,3.2,pc([1,0,2,0,1,0],2),rz=6)
    lb(f,'rarm',3.7,18,-2.65,8.7,24.6,2.65,pc([0,1,0,0,1],2),rz=2)
    sh=lambda c:edge(form(BRZ,mid=3.4,power=3.8,hi=(.45,.35),cut=c),BRZ[6])
    lb(f,'rarm',3.5,18.8,-2.9,9.2,21.9,3.1,sh([2,0,1,2,0,1]),rz=9);lb(f,'rarm',3.5,21.2,-2.95,9,24.9,3.2,sh([1,0,0,1,0,0]),rz=-8,piv=(5,25,0))
    two(f,'arm',3.75,12.3,-2.55,8.5,16.4,2.55,roll(OAT,3.4));lb(f,'larm',6.4,12.8,-2.2,9,16.4,2.8,sh(None),rz=3);lb(f,'rarm',6.4,12.8,-2.2,9,16.4,2.8,sh(None),rz=3)
    f.box('body',-.7,11.8,-2.9,.7,25.2,3.65,form(LEA,mid=3.4,power=1.4,rim=False),r=[('z',38)],piv=(0,18.8,0),faces='FBRL')
    f.box('body',-4.9,22.8,-2.95,4.9,25.2,4.1,roll(BRICK,3.4),r=[('x',10)],piv=(0,24,-2.9));f.box('body',-2.3,21.2,3.6,2.3,25.8,4.1,roll(BRICK,3,1),r=[('z',45),('x',5)],piv=(0,23.5,3.8))
    f.as_('L');baggy(f,SAND,3.7,1)
    f.box('body',-4.65,11.3,-2.85,4.65,13,3,form(LEA,mid=2.6,power=1.4,dec=lambda k,a:a.__setitem__((slice(0,2),slice(4,6),slice(0,3)),TRQ[4]) if k=='F' else None))
    f.box('body',3,8,1.4,5.8,11.8,3.9,form(LEA,mid=3.8,power=2,seams=(.4,)),r=[('z',8)])
    pn(f,'rleg',-4.6,5,-1.4,12,2.9,edge(cloth4(BRICK,mid=3.6,cut=[1,0,2]),COT[5]),rx=10,rz=-6)
    f.as_('B');wrapboots(f,LEA,OAT,4.4);two(f,'leg',.5,1.2,2.5,4,4.2,3.4,sh([1,0,0,1]),rx=-5)
    return f
def shakudo():
    """Healer: laced black plate nearly all over, all its cloth in one green: a short drape on one shoulder, a scarf, a trailing sash."""
    f=G(3);body(f,shirt=SHK[0:5],pants=SHK[0:5]);f.as_('H')
    f.box('head',-4.8,28.2,-4.8,4.8,33,4.9,hand(['35677542','24566431','12333210','67777776','5......5'],SHK,form(SHK,seams=(.5,),mid=3,power=4.4,hi=(.45,.3))))
    f.box('head',-3.3,32.8,-3.3,3.3,34,3.3,form(SHK,mid=3.6,power=3))
    ng=lambda:edge(form(SHK,mid=2.8,power=3.4),SHK[5])
    f.box('head',-5,25.6,-5.3,5,29,-4.8,ng(),r=[('x',16)],piv=(0,29,-4.8))
    for s in(1,-1):f.box('head',*((4.8,25.8,-4.8,5.3,29.2,2.6) if s>0 else(-5.3,25.8,-4.8,-4.8,29.2,2.6)),ng(),r=[('z',14*s)],piv=(s*4.8,29.2,0))
    f.box('head',-4.6,23.7,-4.6,4.6,26.8,4.9,roll(SAGE,3.4))
    f.box('head',-4.55,26,-4.65,4.55,28.6,1.4,roll(SAGE,2.8))
    for s in(1,-1):f.box('head',-.9+s*.3,30.6,5,.9+s*.3,35.2,5.45,form(SHK,mid=6,power=1,rim=False),r=[('z',-38*s)],piv=(0,31,5.2),faces='FBRLT')
    f.as_('C');coat(f,SHK,mid=1.3,lo=14)
    two(f,'arm',3.65,13.8,-2.6,8.6,18.6,2.7,cloth4(SHK,mid=1.4,folds=(.6,-.6,.4,-.8)))
    lc=lambda k,a:[a.__setitem__((y,slice(1,None,3),slice(0,3)),SAGE[4]) for y in range(1,a.shape[0],2)] if k in'FBRL' else None
    pl=lambda c=None,d=None:edge(form(SHK,mid=2.7,power=4.4 if d is None else 3.6,hi=(.42,.35),cut=c),SHK[5])
    f.box('body',-4.5,18.8,-2.8,4.5,22.6,3.1,pl());f.box('body',-4.4,16.2,-2.9,4.4,19.4,3.3,pl(d=lc));f.box('body',-4.3,13.6,-2.85,4.3,16.8,3.1,pl(d=lc))
    lb(f,'rarm',3.5,16.8,-2.85,9.4,19.6,3.1,pl([1,0,0,0,0,1],lc),rz=10);lb(f,'rarm',3.5,19.2,-2.95,9.3,22.2,3.2,pl(None,lc),rz=6);lb(f,'rarm',3.5,21.8,-3.05,9,24.9,3.3,pl(),rz=-9,piv=(5,25,0))
    two(f,'arm',3.65,12.3,-2.65,8.7,14.8,2.7,pl());two(f,'arm',3.6,14.4,-2.85,8.9,17,2.95,pl([1,0,0,0,0,1],lc),rz=4)
    f.box('body',-3.6,20.2,2.9,3.6,23.4,3.6,form(SHK,mid=3.4,power=3,hi=(.45,.35)))
    lb(f,'larm',3.5,16.8,-2.85,9.3,19.6,3.1,pl([1,0,0,0,0,1],lc),rz=10)
    oc=lambda c,m=3.6:cloth4(SAGE,mid=m,cut=c,folds=(.9,-.5,.5,-1.1,.3,.8,-.8,.1))
    # half-cape: a shoulder slab, a long fall outside the arm, slanted fronts turned on the corner
    lb(f,'larm',3.4,21.6,-2.95,9.1,25,3.2,oc(None,3.9),rz=-6,piv=(5,25,0));lb(f,'larm',3.4,18.6,-2.98,9.2,22.2,3.35,edge(oc([1,0,2,1,0,1,0]),SAGE[5]),rz=8)
    f.box('body',-5,22.4,-2.95,5,25.2,4.3,roll(SAGE,3.6),r=[('x',10),('z',-4)],piv=(0,24,-2.9));f.box('body',-4.4,24.4,-2.8,4.4,26,4,roll(SAGE,3,2),r=[('x',6),('z',3)],piv=(0,25,0))
    f.as_('L');baggy(f,SHK,1.5,.2)
    sg=lambda c,m=3.5:edge(cloth4(SAGE,mid=m,cut=c,folds=(.9,-.6,.5,-1,.2)),SAGE[5])
    pn(f,'lleg',.6,3,4.8,12.2,2.9,sg([0,2,0,1]),rx=11,rz=4);pn(f,'lleg',0,2.2,5,12.2,2.5,sg([1,0,2,0,3]),rx=8,rz=4,back=True);pn(f,'rleg',-4.8,4.6,-.2,12.2,2.5,sg([2,0,1,3,0]),rx=8,rz=-5,back=True)
    lb(f,'rleg',.7,5.6,-2.9,5.7,8.8,3.5,pl([1,0,0,0,1],lc),rz=9);lb(f,'rleg',.7,8.4,-2.8,5.2,12,3.2,pl(None,lc),rz=6);lb(f,'lleg',1.4,6.4,-2.85,5.6,9.2,2.8,pl([1,0,0,0,1],lc),rz=9);lb(f,'lleg',1.2,8.7,-2.75,5.2,12,2.75,pl(None,lc),rz=6)
    f.box('body',-4.75,11.1,-2.9,4.75,13.8,3.15,roll(SAGE,3.4));f.box('body',-3.6,10.4,3,-1.6,13.4,3.8,roll(SAGE,4.2));pn(f,'tailf',-3.4,6.4,-1.8,11.4,3.3,sg([1,0],4),rx=7,rz=-4)
    f.as_('B');wrapboots(f,LEA,SAGE,3.6);two(f,'leg',-.12,1.5,-2.55,4.3,4.6,2.6,pl());two(f,'leg',.4,1.2,2.5,4,6,3.3,pl([1,0,0,1]),rx=-4)
    return f
def flatcloak(f,pal=OCH):
    """placeholder cloak built to the same rule; the real one is made in its own thread"""
    c=lambda cut=None,m=3.6:cloth4(pal,mid=m,cut=cut,folds=(.9,-.6,.4,-1.1,.6,-.3,-.8,.3));f.as_('K')
    f.box('head',-5.6,34.9,-4.6,5.6,35.6,5.6,c(None,4.2))
    for s in(1,-1):
        f.box('head',*((5.4,33.2,-5.2,8.2,33.9,6.2) if s>0 else(-8.2,33.2,-5.2,-5.4,33.9,6.2)),c(None,4),r=[('z',-42*s)],piv=(s*6.8,33.9,0))
        f.box('head',*((6.5,23,-6,7.2,33.6,5.8) if s>0 else(-7.2,23,-6,-6.5,33.6,5.8)),c(),r=[('z',-3*s)],piv=(s*6.8,33.6,0))
    f.box('head',-5.9,34.7,5.2,5.9,35.6,7.4,c(None,4.4),r=[('x',8)],piv=(0,35.2,5.2))
    f.box('head',-6.6,23,-7.2,6.6,34.4,-6.5,c());f.box('head',-4.8,25,-9.2,4.8,33.4,-6.8,c(None,3.8),r=[('x',-14)],piv=(0,33.4,-6.8));f.box('head',-2.8,25,-10.8,2.8,30,-8.4,c(None,3.4),r=[('x',-20)],piv=(0,30,-8.4))
    for s in(1,-1):
        L=lambda x0,y0,z0,x1,y1,z1,p,r,pv:f.box('body',*((x0,y0,z0,x1,y1,z1) if s>0 else(-x1,y0,z0,-x0,y1,z1)),p,r=[('z',r*s)],piv=(s*pv[0],pv[1],0))
        L(3,24.8,-4.6,9.6,25.6,4.4,c(None,4.4),-16,(4,25.4));L(10.3,17.4,-4.8,10.9,24.2,4.6,c([0,2,1,0,1]),8,(10.4,24));L(10.4,5,-5.4,11,20,3.4,c([1,0,3,0,2]),6,(10.6,20))
        L(5.2,17.8,4.3,10.6,24.4,4.9,c([0,1,0,2]),3,(8,24.4))
    f.box('body',-10.4,17,-5.2,10.4,24.8,-4.5,c([1,0,2,0,1]),r=[('x',5)],piv=(0,24.8,-4.5));f.box('body',-10.8,4.4,-5.6,10.8,18.6,-5,c([2,0,1,3,0,1,0,2]),r=[('x',7)],piv=(0,18.6,-5))
    f.box('body',-6,22.6,-4.2,6,25.6,5.4,roll(pal,3.8),r=[('x',7)],piv=(0,24,-3))
    return f
SETS=[('Steel',steel),('Hepatizon',hepatizon),('Shakudo',shakudo)]
