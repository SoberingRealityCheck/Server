"""Fifth round. A tunic first, metal shaped and strapped over it. One origin, purpose, theme and palette per set."""
import v4
from v4 import *
HEP=P('2f1d1e','42272a','5a3a34','74503e','94694c','b98a5f','dcb27e','ffe0ae')
SAGE=P('232d25','31402f','45583f','5e7353','7a8f6a','9bae87','bfcdaa','e2e9cd')
SAND=P('4b2f20','69432b','8a5a39','a8744b','c49265','dab086','edd0aa','fbe9cf')
BONE=P('5b4f40','7a6b56','9b8a70','b9a78a','d3c3a6','e6dac1','f4ecd9','fffaf0')
BRICK=P('3a1416','561d1b','752a22','96392b','b34e38','ca694c','de8c6c','f2b797')
TRQ=P('12383c','1c5557','2a7a78','3f9e97','5fc0b4','8edccd','bdf0e2','e8fff8')
FUR=P('3b2e24','574536','75604b','937b61','b0997c','cbb79a','e2d3ba','f6ecd9')
def tunic(f,p,pl=None,sleeve=14.5,e=.45):
    f.box('body',-4-e,11.2,-2-e,4+e,24.3,2+e,p);mir(f,'arm',4-e+.3,sleeve,-2-e,8+e,24.35,2+e,pl or p)
def straps(f,xs=(-3.6,2.2),pal=LEA,w=1.4,lo=12):
    """leather harness that carries the plate, over both shoulders and down the back"""
    for x in xs:f.box('body',x,lo,-2.75,x+w,24.7,2.75,form(pal,mid=3,power=1.2,rim=False,dec=lambda k,a:a.__setitem__((slice(1,None,4),0,slice(0,3)),pal[1]) if k in'FB' else None))
def band(f,part,y,pal=LEA,x0=3.55,x1=8.75,z=2.85,h=1.2):
    """one strap round a limb"""
    s=-1 if part[0]=='r' else 1;a,b=(x0,x1) if s>0 else (-x1,-x0);f.box(part,a,y,-z,b,y+h,z,form(pal,mid=2.8,power=1,rim=False))
def quilt(pal,cut=None,mid=3.3):
    """padded cloth: stitched lozenges"""
    def f(k,w,h,rng):
        L=np.zeros((h,w))
        for y in range(h):
            for x in range(w):L[y,x]=mid+(.9 if (x+y)%4==1 else 0)-(1.5 if (x+y)%4==0 or (x-y)%4==0 else 0)-1.1*max(0,(y+.5)/h-.6)*2+(.8 if y==0 else 0)
        if k=='T':L[:]=4.4
        return q(pal,L,cut if k in'FBRL' else None)
    return f
def fur(pal,mid=4.2,cut=(1,0,2,0,1,0,0,2)):
    def f(k,w,h,rng):
        L=np.array([[mid+[.9,-.6,.2,1.3,-1,.4][(x*2+y*3)%6]-1.6*(y/max(1,h-1)) for x in range(w)] for y in range(h)])
        return q(pal,L,cut if k in'FBRL' and h>2 else None)
    return f
def panel(f,x0,x1,y0,y1,p,z=3.0,r=-4):f.box('body',x0,y0,z,x1,y1,z+.45,p,r=[('x',r)],piv=((x0+x1)/2,y1,z),faces='FBRL')
def shoes(f,p,h=3.2):mir(f,'leg',-.1,0,-2.7,4.7,h,3,p)
def skirt(f,p,lo=6.5,flare=3,e=.7):mir(f,'leg',-.1,lo,-2-e,4+e+.2,12,2+e,p,r=[('z',flare)],piv=(2,12,0))
def legs(f,p,lo=2.6):mir(f,'leg',.0,lo,-2.4,4.4,11.6,2.4,p)
HELM_C=lambda f:None
def copper():
    """Tinker. Origin: workshops of the mining towns. A kettle for a helmet, pot lids for plates, over a linen shirt and apron."""
    f=G(2);body(f,shirt=OAT[1:6],pants=IND[1:6]);f.as_('H')
    side=form(COP,seams=(.34,),tw=8,th=8,hi=(.45,.22),cut=[0,0,1,2,2,1,0,0],dec=verd(.35))
    f.box('head',-5,23.4,-5,5,33,5,hand(['24677642','35566532','12222221','56677654','2......1','34....21','v34..32v','.v3..2v.'],COP,side,{'v':VER[4]}))
    f.as_('C');tunic(f,cloth4(OAT,mid=3.8),cloth4(OAT,mid=3.8,cut=[0,1,0,0,1]),17.5)
    straps(f)
    f.box('body',-4.7,23,-2.9,4.7,25,3.2,cloth4(CRI,mid=3.6))
    f.box('body',-3.4,15,2.2,3.4,22.6,3.4,hand(['.235532.','23566532','35677643','24566542','23455431','v344332v','wv3322vw','.wvvvvw.'],COP,form(COP,mid=3),{'v':VER[3],'w':VER[5]}))
    f.box('larm',3.8,19.4,-2.9,9.4,25,3.1,form(COP,seams=(),hi=(.45,.35),power=4,cut=[1,0,0,0,0,1],dec=verd(.4,2)),r=[('z',-13)],piv=(5,25,0))
    band(f,'larm',17.6);f.box('rarm',-8.8,13.4,-2.8,-3.6,16.6,2.8,form(LEA,mid=3.4,power=2,dec=lambda k,a:a.__setitem__((1,slice(1,None,2),slice(0,3)),LEA[6]) if k in'FBRL' else None))
    f.as_('L');legs(f,cloth4(IND,mid=3.2))
    f.box('body',-4.8,11,-2.8,4.8,13,2.9,form(LEA,mid=3,power=1.5))
    def ap(k,a):
        if k=='F':a[1,:,:3]=LEA[1];a[5,1:4,:3]=LEA[1];a[4,1:4,:3]=LEA[6];a[3:5,2,:3]=[COP[7],COP[5]]
    panel(f,-4,4,3.4,13,cloth4(LEA,mid=3.6,folds=(.4,.9,.3,-.6,.2,.8,-.7,-.2),cut=[2,0,1,0,0,2,1,3],dec=ap))
    f.as_('B');shoes(f,form(LEA,mid=3.3,power=2),4.2);mir(f,'leg',.1,0,1.4,4.8,2,3.4,form(COP,mid=4,dec=verd(.4)))
    return f
def steel():
    """Gatekeeper. Origin: the last walled towns. The gate itself, worn: bars, studs and stacked plate over a padded blue coat."""
    f=G(1);body(f,shirt=IND[1:6],pants=IND[0:5]);f.as_('H')
    side=form(STEEL,seams=(.38,.5),tw=8,th=8,hi=(.4,.25))
    f.box('head',-5,23.4,-5,5,33,5,hand(['35677542','24566431','12233210','56777765','1kkkkkk1','36k6k6k3','25k5k5k2','.4k4k4k.'],STEEL,side,{'k':BLK}))
    f.box('head',-1,30.8,-5.3,1,34.6,5.5,form(STEEL,power=2.5,mid=4))
    f.as_('C');tunic(f,quilt(IND),quilt(IND),13.4)
    straps(f,(-4.2,2.8))
    f.box('body',-3.8,14.6,2.2,3.8,23.4,3.4,hand(['56777765','2kkkkkk1','56k66k54','45k55k43','46k66k43','35k55k32','34k44k32','56777654','12222211'],STEEL,form(STEEL),{'k':STEEL[0]}))
    if 1:
        for s_,pt in((1,'larm'),(-1,'rarm')):
            a=(3.6,9.6);x0,x1=a if s_>0 else (-a[1],-a[0])
            f.box(pt,x0,18.4,-2.9,x1,25,3.1,form(STEEL,seams=(.36,.68),hi=(.45,.4),power=3.6,cut=[1,0,0,0,0,0,1],dec=rust(3) if s_>0 else None),r=[('z',-12*s_)],piv=(4*s_,25,0))
    mir(f,'arm',3.6,12.8,-2.8,8.8,16.4,2.8,form(STEEL,seams=(.5,)))
    f.box('body',-3.8,14.6,-3.0,3.8,23.4,-2.2,lambda k,w,h,rng:hand(['56777765','2kkkkkk1','45k55k43','45k55k43','35k55k32','34k44k32','34k44k32','45666543','12222211'],STEEL,None,{'k':STEEL[0]})('F',w,h,rng) if k=='B' else form(STEEL)(k,w,h,rng))
    f.as_('L');legs(f,cloth4(LEA,mid=2.8));skirt(f,quilt(IND,cut=[2,0,1,3,0,1,0,2]),5.4)
    f.box('body',-5,11,-3,5,13.4,3.2,rope)
    mir(f,'leg',.3,7.4,-2.75,5.5,12,3.3,form(STEEL,seams=(.5,),hi=(.45,.4),cut=[1,0,0,0,1]),r=[('z',5)],piv=(2,12,0))
    f.as_('B');shoes(f,form(STEEL,seams=(.5,),hi=(.45,.4)),4.2)
    return f
def shakudo():
    """Moon healer. Origin: hill temples. Plum metal in small laced plates over an undyed robe with a sage lining."""
    f=G(3);body(f,shirt=BONE[1:6],pants=SAGE[1:6]);f.as_('H')
    side=form(PLUM,seams=(.34,.56,.78),tw=8,th=8,hi=(.45,.3),top=6)
    f.box('head',-5,23.4,-5,5,33,5,hand(['23566532','34677643','12333321','g55gg55g','2......2','36....43','2accbba2','.abbaab.'],PLUM,side,{'g':GOLD[5],'a':SAGE[2],'b':SAGE[4],'c':SAGE[5]}))
    cres=['6........5','65......54','465....543','.45655432.','..344321..']
    if v4.CLOAK<2:f.box('head',-5,30.6,5.1,5,35.6,5.5,lambda k,w,h,rng:hand([r[::-1] for r in cres] if k=='B' else cres,GOLD,None)('F',w,h,rng) if k in'FB' else base(1,1),faces='FB')
    f.as_('C');v=['5a64444a45','4ba5445ab4','35ba55ab43','346ba6b543','2456bab432','23456ba432','2345.5ba42','23454345b3','2345434543','2344433433','1234322332','1223322322'];v=[r.replace('.','5') for r in v]
    f.box('body',-4.6,11.6,-2.6,4.6,24.4,2.7,hand(v,BONE,cloth4(BONE,mid=4.2,tw=10),{'a':SAGE[2],'b':SAGE[4]}))
    mir(f,'arm',3.7,14,-2.6,8.7,24.4,2.6,cloth4(BONE,mid=4.2));mir(f,'arm',3.5,11.4,-3,9.4,17.6,3.8,cloth4(BONE,mid=4.2,cut=[0,1,2,0,0,3,1,0],dec=lambda k,a:a.__setitem__((0,slice(None),slice(0,3)),SAGE[4]) if k in'FBRL' else None))
    lace=lambda k,a:[a.__setitem__((y,slice(1,None,3),slice(0,3)),GOLD[5]) for y in range(2,a.shape[0],2)] if k in'FBRL' else None
    mir(f,'arm',3.6,19.2,-2.9,9.5,25,3.1,form(PLUM,seams=(.34,.68),hi=(.45,.4),power=3.6,top=6,dec=lace))
    f.box('body',-3.4,14,2.3,3.4,17.6,3.4,form(PLUM,seams=(.5,),hi=(.45,.4),top=6,dec=lace))
    f.as_('L');legs(f,cloth4(SAGE,mid=3.2),1.4)
    def sash(k,a):
        if k in'TD':return
        for x in range(a.shape[1]):a[0,x,:3]=SAGE[5];a[1,x,:3]=BONE[6] if x%4<2 else PLUM[3];a[2:,x,:3]=SAGE[2]
    skirt(f,cloth4(BONE,mid=4.0,cut=[0,3,1,0,2,4,0,1]),1.4,2.5,.8)
    f.box('body',-5,11,-3,5,14,3.2,form(SAGE,dec=sash))
    f.as_('B');mir(f,'leg',-.2,0,-2.6,4.6,2,3,form(STR,mid=3.5,power=2))
    return f
def hepatizon():
    """Coyote runner. Origin: the desert roads. A beaten coyote mask and claw-shaped plates over a short brick-red tunic."""
    f=G(4);body(f,shirt=BRICK[1:6],pants=SAND[1:6]);f.as_('H')
    side=form(HEP,seams=(),tw=8,th=8,hi=(.45,.3),cut=[0,1,2,1,2,3,2,1])
    f.box('head',-5,23.4,-5,5,33,5,hand(['24677642','35677653','13566531','2kk55kk2','44k44k44','cb4554bc','.cb44bc.','..bccb..'],HEP,side,{'k':BLK,'b':BONE[4],'c':BONE[6]}))
    f.box('head',-1.5,25.4,4.8,1.5,28.2,7.4,lambda k,w,h,rng:hand(['5k5','ckc','bcb'],HEP,None,{'k':BLK,'b':BONE[4],'c':BONE[6]})('F',w,h,rng) if k=='F' else form(HEP,mid=4,power=2)(k,w,h,rng))
    if v4.CLOAK<2:
        for s_ in(1,-1):
            ear=['.6..','.65.','5a5.','5aa4','4aa4'];g=lambda k,w,h,rng,s_=s_:hand([r if (k=='F')==(s_>0) else r[::-1] for r in ear],HEP,None,{'a':HEP[1]})('F',w,h,rng) if k in'FB' else form(HEP,mid=3)(k,w,h,rng)
            f.box('head',s_*3.1-1.9,32.4,.8,s_*3.1+1.9,37.4,1.8,g,r=[('z',-6*s_)],piv=(s_*3,32,1.5),faces='FB')
    f.as_('C');hem=lambda k,a:a.__setitem__((-4,slice(None),slice(0,3)),BONE[5]) if k in'FBRL' and a.shape[0]>3 else None
    tunic(f,cloth4(BRICK,mid=3.6),cloth4(BRICK,mid=3.6,cut=[0,1,0,0,1]),18)
    f.box('body',-4.8,22.6,-2.95,4.8,25,3.3,fur(BONE,mid=4.4,cut=(0,)))
    f.box('body',-3.4,15.4,2.2,3.4,22.6,3.3,hand(['24677642','35677653','24566542','.355553.','..3443..','...22...'],HEP,form(HEP)))
    f.box('body',-3.8,12.4,-2.8,-2.4,24.6,2.7,form(LEA,mid=3,power=1.2,rim=False),r=[('z',26)],piv=(-1,18.5,0))
    if not v4.CLOAK:f.box('rarm',-9.4,18.6,-3,-3.8,25,3.3,form(HEP,seams=(.45,),hi=(.45,.4),power=3.6,cut=[2,0,1,2,0,1,2]),r=[('z',8)],piv=(-4,25,0))
    mir(f,'arm',3.65,12.8,-2.7,8.7,17,2.7,form(LEA,seams=(.5,),mid=3.6,power=1.5))
    f.as_('L');legs(f,cloth4(SAND,mid=3.4),2);skirt(f,cloth4(BRICK,mid=3.5,cut=[1,0,0,2,0,1,0,1],dec=hem),6.6,4,.6)
    f.box('body',-4.9,11,-2.9,4.9,13.4,3.1,form(LEA,mid=3,power=1.4,dec=lambda k,a:a.__setitem__((slice(0,2),slice(3,5),slice(0,3)),TRQ[4]) if k=='F' else None))
    mir(f,'leg',.4,2.8,1.4,4.4,8.2,3,form(HEP,hi=(.45,.3),cut=[1,0,0,1]))
    f.as_('B');shoes(f,form(LEA,mid=3.2,power=2,dec=lambda k,a:a.__setitem__((-1,slice(1,None,2),slice(0,3)),HEP[7]) if k=='F' else None),3)
    return f
SETS=[('Copper',copper),('Steel',steel),('Shakudo',shakudo),('Hepatizon',hepatizon)]
if __name__=='__main__':
    im=Image.new('RGB',(4*420,2*560),(203,205,196))
    for j,(n,fn) in enumerate(SETS):
        for i,y in enumerate((-32,150)):r=fn().render(yaw=y,sc=14,W=420,H=560,cy=18);im.paste(r,(j*420,i*560),r)
    im.save('v5.png')
