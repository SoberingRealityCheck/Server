"""Twelfth round: the other nine sets, built like v11. Cloth makes the outline, one side carries the weight, metal sits where a fight needs it."""
from v11 import *
from v11 import BLK
from v9 import IRON,GLD,DIA,ELE,ADA,MOS,MUSH,SAD,MUST,OCH,SNOW,SLA,SOOT,WINE,NIT,dots,fade,mailp,briar,cap
def worn(p,t=.22,d=(150,138,120)):
    """an older, dustier version of a palette"""
    return [c*(1-t)+t*(.75*np.dot(c,(.3,.59,.11))+.25*np.array(d,float)) for c in p]
MUST,OCH,NIT,AEG=worn(MUST,.3),worn(OCH,.24),worn(NIT,.26),worn(AEG,.24)
FO=(.9,-.6,.5,-1,.3,.7,-.8,.1)
def cl(pal,cut=None,mid=3.7,dec=None,e=None):
    p=cloth4(pal,mid=mid,cut=cut,folds=FO,dec=dec);return edge(p,e) if e is not None else p
def plate(pal,cut=None,mid=3.1,power=3.6,e=5,dec=None,seams=()):
    p=form(pal,mid=mid,power=power,hi=(.45,.33),cut=cut,dec=dec,seams=seams);return edge(p,pal[e]) if e else p
def shell(p):return lambda k,w,h,rng:p(k,8,8,rng)
def strap(f,pal,rz,x=0,y=18.8,z1=3.6,w=.75):f.box('body',x-w,y-6.9,-2.95,x+w,y+6.5,z1,form(pal,mid=3.4,power=1.4,rim=False),r=[('z',rz)],piv=(x,y,0),faces='FBRL')
def bag(f,x,y,pal,w=3,h=3.8,z=1.4,r=8):f.box('body',x,y,z,x+w,y+h,z+2.5,form(pal,mid=3.8,power=2,seams=(.4,)),r=[('z',r)])
def belt2(f,pal,mid=2.8,buckle=None,y=11.2,h=1.9):
    f.box('body',-4.7,y,-2.9,4.7,y+h,3.1,form(pal,mid=mid,power=1.6))
    if buckle is not None:f.box('body',-1.1,y-.2,3,1.1,y+h+.2,3.5,form(buckle,mid=4,power=3))
def neck(f,pal,mid=3.5,pt=True,rz=0):
    f.box('body',-4.9,22.6,-2.95,4.9,25.2,4.2,roll(pal,mid),r=[('x',9),('z',rz)],piv=(0,24,-2.9))
    if pt:f.box('body',-2.4,20.9,3.7,2.4,25.7,4.2,roll(pal,mid-.5,1),r=[('z',45),('x',5)],piv=(0,23.3,3.9))
def sleeve(f,pal,mid=3.7,lo=15.4,cut=(0,1,0,2,1),dec=None,which='lr'):
    for s in which:lb(f,s+'arm',3.75,lo,-2.6,8.6,24.7,2.65,cloth4(pal,mid=mid,folds=FO,cut=list(cut),dec=dec),rz=1.5)
def tops(f,pal,which='lr',mid=4):
    for s in which:lb(f,s+'arm',3.7,21.4,-2.75,8.7,24.9,2.8,cl(pal,mid=mid),rz=-5,piv=(5,25,0))
def panels(f,p,lo=3,back=2.4,rx=9,q=None):
    pn(f,'lleg',.2,lo,4.8,12.3,2.9,p([0,1,0,2,0]),rx=rx,rz=3);pn(f,'rleg',-4.8,lo+1.4,-.6,12.3,2.9,p([1,0,2,0]),rx=rx-1,rz=-4)
    q=q or p;pn(f,'lleg',-.1,back,5,12.3,2.5,q([1,0,2,0,1]),rx=rx-1,rz=3,back=True);pn(f,'rleg',-5,back+.8,.1,12.3,2.5,q([0,2,0,1,0]),rx=rx-1,rz=-3,back=True)
import now as _now
from now import tex as _tex
TAT=[np.round(np.array((160,101,64))*g) for g in(.30,.44,.55,.65,.75,.86,.98,1.12)]    # Matcha's grey leather in the default leather dye
def _matcha(k):
    b=_tex(f'minecraft/textures/entity/equipment/{k}/leather.png');o=_tex(f'minecraft/textures/entity/equipment/{k}/leather_overlay.png');out=np.zeros_like(b)
    for y in range(b.shape[0]):
        for x in range(b.shape[1]):
            if o[y,x,3]:out[y,x]=o[y,x]
            elif b[y,x,3]:out[y,x,:3]=TAT[int(np.argmin([abs(b[y,x,0]/255-g) for g in(.30,.44,.55,.65,.75,.86,.98,1.12)]))];out[y,x,3]=255
    return out
STRAPS=[np.array(c,float) for c in(lambda o:sorted({tuple(int(v) for v in p[:3]) for p in o.reshape(-1,4) if p[3]},key=sum))(_tex('minecraft/textures/entity/equipment/humanoid/leather_overlay.png'))]
def leather():
    """Tattered Leather, after Matcha's own: a stitched mask, a crossed harness, torn shoulder pieces and bracers, ribbed trousers, low boots. Bare arms and shins."""
    f=G(5);body(f,shirt=SK,pants=SK);M,ML=_matcha('humanoid'),_matcha('humanoid_leggings');uv=_now.boxuv
    ST=[STRAPS[min(len(STRAPS)-1,int(i*len(STRAPS)/8))] for i in range(8)]
    h=lambda c=None,m=4.2:edge(plain(m,c),TAT[5])
    def plain(m,c=None):
        def p(k,w,hh,rng):
            L=np.array([[m+(.8 if y==0 else -.9 if y>hh*.7 else 0)+(-.8 if x%4==3 and k in'FBRL' else 0) for x in range(w)] for y in range(hh)]);return q(TAT,L,c if k in'FBRL' else None)
        return p
    s_=lambda m=3.6:form(ST,mid=m,power=1.4,rim=False)
    f.as_('H')                                                                  # only a stitched mask over nose and mouth, tied behind
    half=lambda o:(lambda k,w,hh,rng:hand(o,TAT,None)('F',w,hh,rng) if k=='F' else plain(3.6)(k,w,hh,rng))
    A=['4555','5655','4544','3443'];f.box('head',0,23.7,4.75,4.5,27,5.15,half(A),r=[('y',12)],piv=(0,25,5.1),faces='FRLTD');f.box('head',-4.5,23.7,4.75,0,27,5.15,half([r[::-1] for r in A]),r=[('y',-12)],piv=(0,25,5.1),faces='FRLTD')
    f.box('head',-.5,23.9,5.05,.5,26.6,5.4,s_(4.4))
    for s in(1,-1):f.box('head',*((4.15,24.2,-4.3,4.5,26.4,4.6) if s>0 else(-4.5,24.2,-4.3,-4.15,26.4,4.6)),lambda k,w,hh,rng:hand(['.......34','334444455','.......34'],TAT,None)('F',w,hh,rng) if k==('L' if s>0 else 'R') else base(1,1),faces='LR') if 0 else f.box('head',*((4.1,24.7,-4.4,4.5,25.8,4.4) if s>0 else(-4.5,24.7,-4.4,-4.1,25.8,4.4)),s_(3.6))
    f.box('head',-4.5,24.7,-4.55,4.5,25.8,-4.1,s_(3.6));f.box('head',-.9,24.3,-5,.9,26.2,-4.5,s_(5))
    f.as_('C');f.box('body',-4.35,12,-2.35,4.35,24.2,2.35,uv(M,16,16,8,12,4),faces='FBRL')
    bar=lambda x0,x1,y0,y1,z0,z1,a,px,py,m=3.6:f.box('body',x0,y0,z0,x1,y1,z1,s_(m),r=[('z',a)],piv=(px,py,0))
    bar(-4.9,4.9,16.4,17.7,2.4,3,-39,0,16.9);bar(-4.9,4.9,16.4,17.6,-2.95,-2.4,39,0,16.9)
    f.box('body',.6,15.6,2.7,4.3,19.4,3.3,h([0,1,0,2],4.4),r=[('z',12),('x',-3)],piv=(2.4,19,3));f.box('body',1.6,16.9,3.3,2.7,18,3.7,s_(5))
    f.box('body',-4.6,12,-2.65,4.6,13.5,2.75,s_(3.4),r=[('z',-2)],piv=(0,12.6,0))
    for x in(-3.2,2.2):f.box('body',x,23.7,-2.5,x+1,24.4,2.6,s_(4))
    lb(f,'larm',3.55,19.6,-2.75,8.9,22.6,2.85,h([1,1,0,0,1,1],3.8),rz=7);lb(f,'larm',3.6,21.4,-2.65,8.8,24.8,2.75,h(None,4.6),rz=-6,piv=(5,25,0))
    lb(f,'rarm',3.65,20.8,-2.55,8.6,24.7,2.6,h([1,1,0,0,1,1],4.4),rz=-6,piv=(5,25,0))
    for s,lo in(('l',13.2),('r',13.8)):
        lb(f,s+'arm',3.7,lo-.4,-2.45,8.6,lo+3.6,2.5,h(None,4.2),rz=2)
        lb(f,s+'arm',3.65,lo+1.1,-2.55,8.75,lo+2,2.6,s_(4),rz=2)
    f.as_('L')
    tr=lambda n:(lambda k,w,hh,rng:(lambda a:cutrows(a,n))(uv(ML,0,16,4,12,4)(k,w,hh,rng)))
    def cutrows(a,n):
        a=a.copy()
        for x in range(a.shape[1]):a[a.shape[0]-n[x%len(n)]:,x,3]=0
        return a
    lb(f,'rleg',-.1,0,-2.3,4.35,12.1,2.35,tr([4,4,5,5]));lb(f,'lleg',-.1,0,-2.3,4.35,12.1,2.35,tr([7,7,6,6]))
    lb(f,'rleg',1,7.4,2.3,3.4,9.8,2.75,h([0,1,0],5),rz=-7)                       # a sewn-on patch
    f.box('body',-4.7,11,-2.7,4.7,12.6,2.8,s_(3));f.box('body',.8,10.8,2.8,2.4,12.8,3.2,s_(5))
    f.as_('B')
    f_=lambda c,m=4:h(c,m)
    def bt(k,w,hh,rng):
        a=form(TAT,mid=3.9,power=1.6,rim=False)(k,w,hh,rng)
        if k in'FBRL':
            for x in range(a.shape[1]):a[:(0,2,1,0,1,2)[x%6],x,3]=0
        return a
    two(f,'leg',-.1,0,-2.4,4.45,5.6,2.45,bt);two(f,'leg',-.15,0,-2.55,4.6,1.5,3.1,form(TAT,mid=3,power=1.4));two(f,'leg',-.15,2.4,-2.6,4.6,3.2,2.65,s_(3.6))
    return f
def sturdy():
    """Courier, from the post roads: knotted headscarf, short open vest over bare arms, a light scarf, one strap and pouch, wrapped forearms. Nothing to slow a walk."""
    f=G(6);body(f,shirt=SK,pants=SAD[1:6]);f.as_('H')
    hs=lambda mid=3.8:roll(MUST,mid)
    f.box('head',-4.55,30,-4.55,4.55,32.7,4.55,cl(MUST,mid=3.8));f.box('head',-4.75,29.2,-4.75,4.75,30.7,4.75,edge(form(SAD,mid=3.6,power=1.6),SAD[5]),r=[('x',-3)],piv=(0,30,0))
    f.box('head',.9,29,-5.7,3.1,31,-4.6,hs(4));pn(f,'head',1.6,24.6,3.2,30.2,4.9,cl(MUST,[1,0],4),rx=9,rz=6,back=True,t=.3);pn(f,'head',.2,26,1.6,30.2,4.9,cl(MUST,[0,1],3.4),rx=13,rz=-7,back=True,t=.3)
    f.as_('C');vs=lambda c=None,sm=():edge(form(SAD,mid=3.5,power=1.8,cut=c,seams=sm),SAD[6])
    for a,b,rz in((1.5,4.5,3),(-4.5,-1.5,-3)):f.box('body',a,14.6,2.15,b,24.2,2.65,vs([0,0,1] if a>0 else [1,0,0]),r=[('z',rz)],piv=((a+b)/2,24,2.3))
    f.box('body',-4.4,14.2,-2.7,4.4,24.2,-2.2,vs([1,0,0,0,0,0,0,1],(.55,)))
    for x in(1,-1):f.box('body',*((4.05,14.6,-2.4,4.45,20.6,2.4) if x>0 else(-4.45,14.6,-2.4,-4.05,20.6,2.4)),vs())
    for x in(1,-1):f.box('body',*((2.2,23.8,-2.5,4.4,24.4,2.5) if x>0 else(-4.4,23.8,-2.5,-2.2,24.4,2.5)),form(SAD,mid=3.8,power=1.4))
    f.box('body',-4.6,22.9,-2.8,4.6,25,3.4,roll(MUST,4),r=[('x',7)],piv=(0,24,-2.8));pn(f,'body',-3.2,17.4,-1,23.6,3.1,cl(MUST,[2,0,1],4,e=SAD[3]),rx=3,rz=-6)
    sl=lambda m=4.2:cl(OAT,mid=m)
    two(f,'arm',3.8,20.4,-2.35,8.35,24.4,2.35,sl());two(f,'arm',3.65,19.6,-2.55,8.6,20.9,2.55,roll(OAT,4.4))
    lb(f,'larm',3.6,21.6,-2.75,9,24.8,2.85,edge(form(SAD,mid=3.7,power=2.6,dec=lambda k,a:a.__setitem__((a.shape[0]//2,a.shape[1]//2,slice(0,3)),IRON[7]) if k in'FL' else None),SAD[6]),rz=-7,piv=(5,25,0))
    lb(f,'larm',3.75,12.8,-2.4,8.45,16,2.4,edge(form(SAD,seams=(.5,),mid=3.4,power=1.8),SAD[5]));lb(f,'rarm',3.8,12.9,-2.35,8.4,15.2,2.35,roll(OAT,3.8))
    f.box('body',-.6,12,-2.95,.6,25,2.95,form(SAD,mid=2.6,power=1.2,rim=False),r=[('z',38)],piv=(0,18.8,0),faces='FBRL')
    f.as_('L');belt2(f,SAD,2.4,IRON);bag(f,-5.9,7.6,SAD,3.4,4.4,-1.8,-6)
    pn(f,'lleg',.4,7.6,4.7,11.8,2.5,cl(MUST,[2,1,0,1,3],3.9,e=SAD[3]),rx=5,rz=6);lb(f,'lleg',4.05,8.2,-2.4,4.4,11.8,2.5,cl(MUST,[1,0,2,0,1],3.6),rz=5);pn(f,'lleg',.2,8.4,4.8,11.8,2.2,cl(MUST,[1,2,0,1,0],3.6),rx=5,rz=5,back=True)
    lb(f,'rleg',-.05,4.6,-2.2,4.3,6.8,2.35,edge(form(SAD,mid=3.6,power=2),SAD[5]))
    f.as_('B');wrapboots(f,SAD,OAT,3.8);return f
def thorn(k,w,h,rng):
    a=form(LEA,mid=3.8,power=1.4,rim=False)(k,w,h,rng)
    if k in'FBRL':
        for x in range(a.shape[1]):
            if x%4==1 and h>1:a[-1,x,:3]=MOS[5]
    return a
def rings(p):
    """open mail like the game's own: every other pixel is a hole, solid along the top edge and over the shoulder"""
    def g(k,w,h,rng):
        a=p(k,w,h,rng).copy()
        if k in'TD':return a
        for y in range(1,a.shape[0]):
            for x in range(a.shape[1]):
                if (x+y)%2==0:a[y,x,3]=0
        return a
    return g
def chain():
    """Hermit, from the overgrown ruins, dressed to go unseen: one close layer of blackened mail over dark moss wool, tight sleeves and trousers, a short cowl on one shoulder, a bramble cord, a cloth over the mouth."""
    f=G(7);body(f,shirt=SK,pants=SK);f.as_('H')                                      # only a cloth over nose and mouth: two halves meeting on the nose, a torn point, mail along the jaw
    co=lambda c,m=3:cl(MOS,c,m,e=MOS[4])
    for s in(1,-1):f.box('head',*((0,22.6,4.8,4.6,27,5.2) if s>0 else(-4.6,22.6,4.8,0,27,5.2)),co([0,1,0,1] if s>0 else [1,0,1,0],3),r=[('y',13*s)],piv=(0,25,5.2),faces='FRLTD')
    f.box('head',-4.6,24.4,-4.5,4.6,26.8,4.4,lambda k,w,h,rng:roll(MOS,2.7)(k,w,h,rng),faces='RLB')
    for s in(1,-1):f.box('head',*((4.45,23.3,-1.4,4.95,25,4.6) if s>0 else(-4.95,23.3,-1.4,-4.45,25,4.6)),mailp(cut=[0,1,0],mid=1.7),r=[('z',5*s)],piv=(s*4.6,25,0))
    f.box('head',-1,24.8,-5.2,1,26.8,-4.5,roll(MOS,3.2));pn(f,'head',0,21.2,1.7,25.2,4.7,co([0,1],2.9),rx=12,rz=7,back=True,t=.3);pn(f,'head',-1.5,22.4,0,25.2,4.7,co([1,0],2.6),rx=15,rz=-7,back=True,t=.3)
    f.as_('C');ml=lambda c=None,m=2:rings(mailp(cut=c,mid=m))       # open rings straight over the skin, as the old mail was
    m=lambda c,mm=2.6:cl(MOS,c,mm,e=MOS[4])
    f.box('body',-4.31,11.6,-2.31,4.31,14.6,2.31,cloth4(MOS,mid=2,folds=(.5,-.4,.3,-.5,.4,-.6,.2,0)))
    lb(f,'larm',3.68,14.6,-2.33,8.33,24.33,2.33,cloth4(MOS,mid=2.2,folds=(.5,-.4,.3,-.6,.4)))
    f.box('body',-4.36,13.6,-2.36,4.36,24.3,2.36,ml([0,1,0,2,1,0,0,1,0]))
    lb(f,'rarm',3.66,15,-2.36,8.36,24.36,2.36,ml([1,0,2,0,1]))
    two(f,'arm',3.6,12.4,-2.43,8.43,16,2.43,roll(LEA,2.6))
    # the cowl: a slim roll at the neck, one flap over the left shoulder, a short point front and back
    f.box('body',-4.3,22.7,-2.7,4.3,24.7,3,roll(MOS,2.5),r=[('x',7)],piv=(0,24,-2.5))
    lb(f,'larm',3.55,19.4,-2.55,8.7,24.7,2.6,m([2,0,1,3,1]),rz=-3,piv=(5,24.6,0))
    pn(f,'body',-.6,17.4,4.3,23.6,2.55,m([4,3,1,0,1]),rx=2,rz=-6);pn(f,'body',-.8,16.4,4.3,23.6,2.45,m([4,2,1,0,1]),rx=1,rz=-6,back=True,t=.3)
    f.as_('L');wl=lambda:cloth4(MOS,mid=2,folds=(.5,-.4,.3,-.6,.4));lb(f,'lleg',-.05,1.2,-2.31,4.31,12.1,2.31,wl());lb(f,'rleg',-.05,1.2,-2.31,4.31,7.4,2.31,wl())
    lb(f,'rleg',-.1,6.4,-2.37,4.37,12.1,2.37,ml([1,2,0,1]))
    f.box('body',-4.5,11.2,-2.6,4.5,12.3,2.6,thorn)
    pn(f,'lleg',.6,6.6,4.4,11.8,2.4,m([2,0,1,3],2.7),rx=4,rz=4);pn(f,'lleg',0,5.8,4.4,11.8,2.35,m([3,1,0,2],2.5),rx=4,rz=4,back=True,t=.3)
    lb(f,'rleg',4.35,5.6,-.9,4.95,10.4,.6,form(LEA,mid=2.6,power=1.6),rz=1);lb(f,'rleg',4.3,10.2,-.6,5,11.8,.3,form(IRON,mid=2.6,power=1.6),rz=1)      # a knife, flat on the thigh
    f.as_('B');two(f,'leg',-.08,0,-2.36,4.36,4.6,2.36,roll(LEA,2.4));two(f,'leg',-.12,0,-2.45,4.45,1.1,2.8,form(LEA,mid=2.3,power=1.4))
    two(f,'leg',-.12,3.5,-2.44,4.45,4.6,2.44,roll(MOS,2.5));two(f,'leg',-.1,1.9,-2.41,4.41,2.9,2.41,roll(MOS,2.2))                                          # moss binding
    return f
def copper():
    """Coppersmith, from island workshops: a Greek crested helmet, a breastplate gone green, a key-hemmed drape thrown over one shoulder."""
    f=G(2);body(f,shirt=AEG[1:6],pants=LEA[1:6]);f.as_('H')
    f.box('head',-4.8,24.2,-4.8,4.8,32.8,4.8,hand(['24677642','35566553','57777775','6......6','5......5','46....64','35....53','.v....v.'],COP,form(COP,seams=(.34,),tw=8,th=8,hi=(.45,.22),cut=[0,0,1,2,2,1,0,0],dec=verd(.35)),{'v':VER[4]}))
    f.box('head',-.7,27,4.7,.7,31,5.5,form(COP,mid=5,power=2),faces='FRLTD')
    for s in(1,-1):f.box('head',*((2.2,23.4,4.4,5.1,28.4,5) if s>0 else(-5.1,23.4,4.4,-2.2,28.4,5)),edge(form(COP,mid=4,power=2.4,dec=verd(.5)),COP[6]),r=[('y',14*s),('z',5*s)],piv=(s*5,28,4.6))
    f.box('head',-5,24,-5.5,5,27,-4.8,edge(form(COP,mid=3.4,power=3,dec=verd(.5)),VER[4]),r=[('x',15)],piv=(0,27,-4.8))
    hr=cloth4(AEG,mid=4.2,folds=(.9,-.9,.4,-1.1));f.box('head',-.8,32.6,-3.4,.8,34.9,4.2,hr,r=[('x',-4)],piv=(0,33,0));f.box('head',-.8,28.8,-5.9,.8,34.4,-3.2,hr);f.box('head',-.7,26,-5.9,.7,29.6,-5.2,hr,r=[('x',4)],piv=(0,29.6,-5.4))
    f.as_('C');CR=COT[6];key=lambda r:woven('key',(r,),col=CR);coat(f,AEG,mid=3.5,lo=17,cut=(0,))
    MUS=['5665.5665','466555664','457656754','345545543','356656653','345545543','v4555554v','wvv444vvw','.wwvvvww.'];MUS=[r.replace('.','5') if i<8 else r for i,r in enumerate(MUS)]
    BK=[r.replace('7','6') for r in ['456555654','356656653','345656543','345555543','344555443','334555433','v3444443v','wvv333vvw','.wwvvvww.']]
    f.box('body',-4.3,14,-2.95,4.3,22.8,3.5,lambda k,w,h,rng:hand(MUS if k=='F' else BK,COP,None,{'v':VER[3],'w':VER[5]})('F',w,h,rng) if k in'FB' else form(COP,mid=3.6,dec=verd(.4))(k,w,h,rng))
    pt=lambda:edge(form(COP,mid=3.4,power=3.6,hi=(.45,.33),dec=verd(.45,2)),VER[5])
    lb(f,'rarm',3.5,18.8,-2.85,9.3,21.6,3.1,pt(),rz=9);lb(f,'rarm',3.5,21,-2.95,9,24.9,3.2,pt(),rz=-9,piv=(5,25,0))
    for i in(0,2,4):lb(f,'rarm',4+i*.95,16.6,2.35,5.4+i*.95,19.4,2.85,edge(form(LEA,mid=3.6,power=1),COP[6]),rx=-6)
    d=lambda c,r=-4,m=3.8:cl(AEG,c,m,dec=key(r))
    tops(f,AEG,'l',4.2);lb(f,'larm',3.45,12.8,-3,9.1,21.6,3.4,d([0,0,1,0,0,0,1]),rz=6)
    pn(f,'body',1,17.6,4.9,24.6,3.6,d([2,1,0,0]),rx=2,rz=-10);pn(f,'body',-3.4,13.6,4.9,24.6,2.7,d([2,1,0,0,0,1,0,0,0]),rx=1,rz=-9,back=True,t=.3)
    f.box('body',1.4,21.4,3.6,3.4,23.4,4.5,form(COP,mid=4.6,power=3,dec=None),r=[('z',45)])
    lb(f,'rarm',3.7,12.6,-2.65,8.7,16,2.7,edge(form(LEA,mid=3.4,power=2,seams=(.5,)),LEA[5]));lb(f,'larm',3.7,12.4,-2.6,8.6,14,2.6,form(LEA,mid=3,power=1.6))
    f.as_('L');baggy(f,LEA,2.8,.2);panels(f,lambda c:d([min(v,1) for v in c]),5,4.4,10)
    st=lambda:edge(form(LEA,mid=3.8,power=1.2),COP[6])
    for i in range(3):
        for s in'lr':
            x=.1+i*1.7;pn(f,s+'leg',*((x,7.6,x+1.4) if s=='l' else(-x-1.4,7.6,-x)),12.2,3.3,st(),rx=11);pn(f,s+'leg',*((x,7.8,x+1.4) if s=='l' else(-x-1.4,7.8,-x)),12.2,2.6,st(),rx=10,back=True)
    for z in(-2,.2):two(f,'leg',4.6,7.6,z,5,12.2,z+1.7,st(),rz=9)
    belt2(f,LEA,2.6,COP)
    f.as_('B');wrapboots(f,LEA,AEG,3.4);f.as_('L');two(f,'leg',.1,2.6,2.2,4.4,8,3.3,edge(form(COP,hi=(.45,.3),power=3,dec=verd(.4)),COP[6]),rx=-3);return f
def iron():
    """Caravan guard, from the trade routes: a wound turban with its tail flying, ox horns, an iron yoke and one huge shoulder, wide ochre trousers."""
    f=G(8);body(f,shirt=OCH[1:6],pants=OCH[0:5]);f.as_('H');W=lambda o=0,m=3.6:roll(OCH,m,o)
    cap(f,OCH,['34543454','54345434','45434543','3......3','2......2','45443544','34555443','.234432.'],side=shell(W(0,3.2)),x=4.6,y1=32.6,z=4.6)
    f.box('head',-5.3,29.8,-5.3,5.3,32.2,5.1,W(1,3.8),r=[('z',5)]);f.box('head',-5,31.6,-5,5,33.8,4.8,W(2,4.2),r=[('z',-6),('x',4)]);f.box('head',-3,33.2,-3,3,34.6,3,W(0,4.4))
    f.box('head',-2.3,29.2,5,2.3,33,5.7,edge(form(IRON,mid=3.6,power=4,cut=[1,0,0,0,1]),IRON[6]),r=[('x',-5)],piv=(0,31,5))
    for s in(1,-1):
        for x0,y0,l,a,m in((1.8,30.6,3,66,4),(3.9,31.6,2.6,28,5)):f.box('head',s*x0-.6,y0,4.9,s*x0+.6,y0+l,6,form(BONE,mid=m,power=1),r=[('z',-a*s)],piv=(s*x0,y0,5.4))
    pn(f,'head',-1,22.8,3,30.6,4.9,cl(OCH,[1,0,2,0],3.8,e=OCH[6]),rx=5,rz=-7,back=True)
    f.as_('C');coat(f,OCH,mid=3.4,lo=12.8,cut=(0,1,0,0,1));stud=lambda k,a:[a.__setitem__((1,x,slice(0,3)),IRON[7]) for x in(1,a.shape[1]-2)] if k in'FB' and a.shape[0]>2 else None
    ip=lambda c=None,d=None,m=3:plate(IRON,c,m,3.6,5,d)
    f.box('body',-4.4,18.6,-2.95,4.4,22.6,3.5,ip(None,stud));f.box('body',-3.8,15.8,-2.85,3.8,19.2,3.4,ip([1,0,0,0,0,0,0,1],stud),r=[('x',2)],piv=(0,19,0));f.box('body',-3,13.4,-2.75,3,16.4,3.2,ip([1,0,0,0,0,1]),r=[('x',3)],piv=(0,16,0))
    lb(f,'rarm',3.5,15,-2.8,9.5,17.9,3,ip([1,0,0,0,0,1]),rz=10);lb(f,'rarm',3.5,17.4,-2.9,9.5,20.4,3.1,ip(),rz=8);lb(f,'rarm',3.5,19.8,-3,9.3,22.8,3.2,ip(),rz=5);lb(f,'rarm',3.5,22,-3.1,9,25,3.3,ip(None,stud,3.4),rz=-9,piv=(5,25,0))
    tops(f,OCH,'l');lb(f,'larm',3.6,14.8,-2.85,8.9,21.8,2.95,cl(OCH,[0,1,0,0,2,0],3.8),rz=6);two(f,'arm',3.7,12.4,-2.65,8.7,15.6,2.7,edge(form(LEA,mid=3.2,power=1.8),IRON[5]))
    neck(f,OCH,4)
    f.as_('L');baggy(f,OCH,3.4,1.4)
    lb(f,'rleg',.7,6.2,-2.8,5.7,9.2,3.3,ip([1,0,0,0,1]),rz=9);lb(f,'rleg',.7,8.6,-2.8,5.2,12,3.2,ip(),rz=6)
    f.box('body',-4.85,10.8,-2.95,4.85,13.6,3.2,roll(MUST,3.2));f.box('body',1.4,10.4,3,3.6,13.2,3.9,roll(MUST,4));pn(f,'lleg',.8,4.6,3,12,3.4,cl(MUST,[1,0],4),rx=9,rz=5);pn(f,'lleg',2.6,6.4,4.4,12,3.3,cl(MUST,[0,2],3.4),rx=10,rz=9)
    f.as_('B');wrapboots(f,LEA,OCH,4.2);two(f,'leg',.3,0,2.2,4.3,2.2,3.7,ip());return f
def gold():
    """Burned heir, dressed for the desert: a broken circlet, one gold shoulder over a scorched cropped sleeve, a strap across an open chest, a broad gold belt, loose trousers, tall gold greaves."""
    f=G(9);body(f,shirt=SK,pants=BONE[2:7]);f.as_('H')
    g=lambda c=None,m=3.6,se=():edge(form(GLD,seams=se,mid=m,power=3,hi=(.45,.35),cut=c),GLD[6]);b=lambda c=None,n=2,m=4.5:cl(BONE,c,m,dec=fade(SOOT,n))
    fr=lambda hi=3.6:(lambda k,w,h,rng:framed(k,w,h,rng,hi))                    # black field in a gold frame
    for z,rz in((4.55,-3),(-5.05,3)):f.box('head',-5,29.4,z,5,31,z+.5,g(),r=[('z',rz)],piv=(0,30,0))
    for s in(1,-1):f.box('head',*((4.55,29.4,-5,5.05,31,5) if s>0 else(-5.05,29.4,-5,-4.55,31,5)),g(),piv=(0,30,0),r=[('z',-3*s*0)])
    f.box('head',-1.2,29,4.9,1.2,31.4,5.5,form(GLD,mid=5,power=2),r=[('z',45)])
    for x,z,l,a in((-3.9,4.8,2.2,8),(-2,4.8,1,-6),(3.2,4.8,2.9,-8),(4.8,1.6,1.7,-6),(-4.8,.6,2.6,6),(-2.6,-4.8,1.8,-4),(2.4,-4.8,.8,6)):f.box('head',x-.55,30.6,z-.28,x+.55,30.8+l,z+.28,form(GLD,mid=5,power=1.4),r=[('z',a)],piv=(x,30.6,z))
    f.box('head',-1.4,28.8,-5.7,1.4,31.2,-4.9,roll(BONE,4.6));pn(f,'head',.1,24.3,2,29.4,5,b([0,1],2),rx=4,rz=5,back=True,t=.3);pn(f,'head',-1.7,25.4,-.1,29.4,5,b([1,0],2,4),rx=6,rz=-6,back=True,t=.3)
    f.as_('C')
    f.box('body',-3.3,23.2,-2.6,3.3,24.7,2.8,g());                                  # collar
    # cropped cloth on one side, slanting to the breastbone, with half a breastplate on it; the back is plated
    f.box('body',-4.5,16.8,-2.5,4.5,24.2,2.5,lambda k,w,h,rng:cropcloth(k,w,h,rng,BONE,SOOT))
    f.box('body',-4.4,18.6,2.5,.6,23.4,3.3,hand(['55677','67765','56654','.3443','..332'],GLD,form(GLD,mid=3.2)),r=[('z',8)],piv=(-2,21,3))
    f.box('body',-3.9,17.4,-3,3.9,23.2,-2.4,edge(form(GLD,seams=(.5,),mid=3.4,power=3,hi=(.45,.35),cut=[3,2,1,0,0,1,2,3]),GLD[6]))
    f.box('body',-.75,11.4,-2.85,.75,25.4,2.95,form(SOOT,mid=3.4,power=1.4,rim=False),r=[('z',38)],piv=(0,18.6,0),faces='FBRL');f.box('body',-1.1,17.6,2.9,1.1,19.8,3.5,form(GLD,mid=4.6,power=2),r=[('z',38)])
    lb(f,'rarm',3.65,14.8,-2.6,8.7,22,2.7,b([1,0,2,0,1],2),rz=2)
    lb(f,'rarm',3.5,17.4,-2.85,9.4,20,3,g([1,0,0,0,0,1]),rz=11);lb(f,'rarm',3.5,19.4,-2.95,9.4,22.2,3.15,g(),rz=7);lb(f,'rarm',3.5,21.6,-3,9,25,3.3,fr(4),rz=-9,piv=(5,25,0))
    lb(f,'larm',3.8,21,-2.4,8.4,22,2.4,form(SOOT,mid=3,power=1.6));two(f,'arm',3.7,12.3,-2.6,8.6,16.4,2.65,fr(),rz=1)
    f.as_('L')
    p=lambda n:cloth4(BONE,mid=4.5,folds=(.8,-.6,.4,-.9,.6,-.3),dec=fade(SOOT,n) if n else None)
    two(f,'leg',-.05,9.4,-2.4,4.5,12.1,2.4,p(0));two(f,'leg',-.05,5.4,-2.85,5.5,10,3.05,p(0),rz=5);two(f,'leg',-.02,4.4,-2.5,4.8,6.4,2.7,p(2))
    f.box('body',-4.75,12.6,-2.8,4.75,14.2,2.9,roll(BONE,4.4),r=[('z',-3)],piv=(0,13,0));f.box('body',-4.85,10.9,-2.95,4.85,13,3.2,g(None,3.9));f.box('body',-1.3,10.7,3.1,1.3,13.3,3.7,form(GLD,mid=5,power=2),r=[('z',45)])
    for q in'lr':lb(f,q+'leg',2.2,7,-2.3,5.4,11.8,2.6,fr(),rz=9,piv=(4.6,11.8,0))
    pn(f,'tailb',-3.4,6.4,3.4,11.6,2.6,b([2,0,1,3,0,1,2],2),rx=9,back=True)
    f.as_('B');two(f,'leg',-.1,1.4,-2.5,4.5,5,2.6,edge(form(SOOT,mid=2.8,power=1.6),SOOT[4]));two(f,'leg',-.15,0,-2.6,4.7,1.6,3.4,form(GLD,mid=3,power=2));two(f,'leg',.9,0,3.2,3.6,1.1,4.1,form(GLD,mid=4,power=2))
    two(f,'leg',.1,1.2,2.3,4.3,6,3.2,g(None,3.6,(.5,)),rx=-4);two(f,'leg',.5,5,2.7,3.9,7.2,3.6,g([1,0,0,1],4.4),rx=-8);return f
def framed(k,w,h,rng,m=3.6):
    a=form(GLD,mid=m,power=3)(k,w,h,rng)
    if k in'FBRL' and h>2 and w>2:
        for y in range(1,h-1):
            for x in range(1,w-1):a[y,x,:3]=SOOT[3 if (y==1) else 2]
        if w>=5 and h>=4:a[h//2,w//2,:3]=GLD[5]
        a[-1,:,3]=254;a[-1,:,:3]=GLD[6]
    return a
def cropcloth(k,w,h,rng,pal,burn):
    """cloth over the wearer's right half, its edge falling away toward the left hip"""
    a=cl(pal,None,4.5)(k,w,h,rng)
    for y in range(h):
        for x in range(w):
            t={'F':x/w,'B':1-x/w,'R':0,'L':1}.get(k)                             # 0 at the plated shoulder, 1 at the bare one
            if t is None:
                a[y,x,3]=0;continue
            lim=h*(1-.8*t)-(1 if (x*5)%3==0 else 0)
            if t>.75 or y>=lim:a[y,x,3]=0
            elif y>=lim-1.3:a[y,x,:3]=burn[2+(x%2)]
    return a
def diamond():
    """Climber, from the high passes: a plain crystal bear mask in a fur hood, a coil of rope, cut blue shards on one shoulder, furred boots."""
    f=G(10);body(f,shirt=SLA[1:6],pants=SLA[0:5]);f.as_('H')
    fr=lambda c=(0,1,0,0):fur(SNOW,mid=4.3,cut=c);dm=lambda c=None,m=3.4,se=():edge(form(DIA,seams=se,mid=m,power=3.6,hi=(.45,.3),cut=c),DIA[6])
    # a mask made the way Hepatizon's is: two halves folded on the nose, a torn outline; blunt and broad where the coyote is narrow
    # around it a hood of slate fur with a thick white ruff
    f.box('head',-4.8,24,-4.9,4.8,32.8,4.4,lambda k,w,h,rng:cl(SLA,mid=2.4)('F',w,h,rng) if k=='F' else fur(SLA,mid=4,cut=(0,))(k,w,h,rng))
    f.box('head',-3.6,32.5,-4.2,3.6,33.8,3.4,fur(SLA,mid=4.6))
    f.box('head',-5.4,32,2.9,5.4,34.3,5,fr((0,1,0,0,1)),r=[('x',-5)],piv=(0,33,4));f.box('head',-4.6,22.6,3,4.6,24.4,5,fr((0,1,1,0)))
    M_=['..3455','.34555','344566','kk4556','kkkk55','4kkkkk','.4kk45','..3445','..2345','...234']      # two slanted eyes, joined by one dark row
    for s in(1,-1):
        g=lambda k,w,h,rng,s=s:hand(M_ if s<0 else [r[::-1] for r in M_],DIA,None,{'k':BLK})('F',w,h,rng) if k in'FB' else base(1,1)
        x0,x1=(0,5.5) if s>0 else(-5.5,0);f.box('head',x0,23.3,5.35,x1,33.1,5.8,g,r=[('y',17*s)],piv=(0,28,5.8),faces='FB')
        f.box('head',s*3.7-1,31.4,5,s*3.7+1,33.8,5.6,hand(['56','45','34'] if s>0 else['65','54','43'],DIA,form(DIA,mid=3.4)),r=[('z',-12*s),('x',-8)],piv=(s*3.7,31.4,5.3))
        f.box('head',*((4.5,23.4,2.9,6,32.8,5) if s>0 else(-6,23.4,2.9,-4.5,32.8,5)),fr((0,1)),r=[('z',2*s)],piv=(s*4.8,32.6,3.5))
    f.box('head',-5,23.2,-5.5,5,25.4,-4.6,fr((0,1,0,1,1)),r=[('x',3)],piv=(0,25.4,-4.8))
    f.as_('C');coat(f,SLA,mid=3.4,lo=13.8,cut=(0,));ic=lambda c=None,m=3.4:edge(form(DIA,mid=m,power=4.4,hi=(.4,.3),cut=c),DIA[6])
    f.box('body',-3.9,17,2.4,3.9,22.8,3.6,hand(['35677642','24677653','14566543','35542467','24431356','.332024.'],DIA,form(DIA)));f.box('body',-2.3,14.6,2.5,2.3,19.2,3.5,hand(['56776','45665','34554','23443','66666'],DIA,form(DIA)),r=[('z',-45)],piv=(0,16.9,3))
    f.box('body',-4,17.8,-3,4,22.8,-2.3,ic(None));f.box('body',-3.2,14.6,-2.95,3.2,18.4,-2.2,ic([2,1,0,0,1,2]))
    lb(f,'rarm',3.5,16.6,-2.8,9.4,19.4,3,ic([2,0,1,0,2,0]),rz=11);lb(f,'rarm',3.5,18.8,-2.9,9.4,21.8,3.1,ic([0,2,0,1,0,2]),rz=8);lb(f,'rarm',3.5,21.2,-3,9,24.9,3.2,ic(None,3.8),rz=-9,piv=(5,25,0));f.box('rarm',-9.4,20,-1.4,-7,22.4,1.4,ic(None,5),r=[('z',45)],piv=(-8,22,0)) if 0 else None
    tops(f,SNOW,'',4);lb(f,'larm',3.5,20,-2.9,9,24.9,3.1,fr((1,0,2,0,1)),rz=-4,piv=(5,25,0));lb(f,'larm',3.6,15.4,-2.75,8.8,21,2.85,cl(SLA,[0,1,0,0,1],3.8),rz=4)
    two(f,'arm',3.6,13.8,-2.8,8.8,15.8,2.9,fr((0,1,0)));two(f,'arm',3.75,12.3,-2.5,8.5,14,2.5,form(LEA,mid=3.2,power=1.6))
    for o in(0,):f.box('body',-.7+o,12.6-o*.4,-3.05,.6+o,25+o*.2,3.95-o*.1,rope,r=[('z',40)],piv=(0,18.8,0),faces='FBRL')
    f.box('body',-4.9,22.6,-2.95,4.9,25.3,4.2,fr((0,1,0,0,1)),r=[('x',8)],piv=(0,24,-2.9))
    f.as_('L');baggy(f,SLA,3.2,.7);c=lambda k,m=3.7:cl(SLA,k,m,e=SNOW[3])
    pn(f,'rleg',-4.8,6,-.6,12.3,2.9,c([0,1,0,2]),rx=9,rz=-5);pn(f,'lleg',-.1,5.2,5,12.3,2.5,c([0,1,0,2,0]),rx=9,rz=3,back=True);pn(f,'rleg',-5,5.8,.1,12.3,2.5,c([1,0,2,0,1]),rx=9,rz=-3,back=True)
    lb(f,'lleg',.7,6.2,-2.8,5.6,9.2,3.3,ic([1,0,2,0,1]),rz=9);lb(f,'lleg',.7,8.6,-2.8,5.2,12,3.2,ic(),rz=6);belt2(f,LEA,2.8);bag(f,-5.6,8,LEA,2.8,3.8,-1.4,-8)
    f.box('body',2.2,9,3.1,3,12.2,3.8,form(IRON,mid=4.6,power=2),r=[('z',12)]);f.box('body',1.2,11.4,3.2,4,12.2,3.9,form(IRON,mid=5,power=2),r=[('z',12)])
    f.as_('B');wrapboots(f,LEA,SLA,4);two(f,'leg',-.2,3.2,-2.85,5,5.4,3.1,fr((0,1,0,2)),rz=2);return f
def silk(pal,mid=4,amp=1.1,per=5.5,lean=0,o=0,hem=None,keep=None,drop=None):
    """smooth cloth: a few broad folds in whole steps of shade, no weave, one clean line along the hem; keep(k,x,y,w,h) cuts it along a line"""
    def p(k,w,h,rng):
        a=base(w,h);ph={'F':0,'L':.3,'B':.55,'R':.8,'T':0,'D':0}[k]
        for y in range(h):
            for x in range(w):
                if keep and k in'FBRL' and not keep(k,x+.5,y+.5,w,h):continue
                if drop and k in'FBRL' and y>=h-drop[x%len(drop)]:continue
                c=np.sin(2*np.pi*((x+o+lean*y)/per+ph));l=mid+amp*(1 if c>.45 else 0 if c>-.35 else -1)-(1 if y>h*.72 and h>7 else 0)
                if k=='T':l=mid+.6
                a[y,x,:3]=pal[int(np.clip(round(l),0,7))];a[y,x,3]=255
        return a
    return edge(p,hem) if hem is not None else p
def electrum():
    """Pilgrim, from the desert shrines: pale plate over a short night-blue robe, a veil, and a moth spread over the breastplate."""
    f=G(11);body(f,shirt=NIT[1:6],pants=NIT[0:5]);f.as_('H')
    cap(f,NIT,['34454343','45565443','4......3','3......3','3......3','45555554','34455443','.234432.'],side=silk(NIT,3.6,.8,6),x=4.6,y1=32.7,z=4.6)
    pn(f,'head',-4.4,22.2,4.4,27.2,4.7,silk(NIT,4,.8,5,hem=ELE[4],drop=[1,0,0,0,0,0,0,0,1]),rx=5)
    pn(f,'head',-4.8,21.4,4.8,32,4.7,silk(NIT,3.7,.9,5,hem=NIT[5]),rx=6,back=True)
    e=lambda c=None,m=3.7,d=None:edge(form(ELE,mid=m,power=2.6,hi=(.45,.35),cut=c,dec=d),ELE[6])
    f.box('head',-5,30,4.5,5,31.6,5.1,e());f.box('head',-5,30,-5.1,5,31.6,-4.5,e())
    for s in(1,-1):f.box('head',s*4.8-.3,30,-5,s*4.8+.3,31.6,5,e())
    f.box('head',-1.3,29.6,5,1.3,32.2,5.7,form(ELE,mid=5,power=2),r=[('z',45)])
    for s in(1,-1):
        for i,(x,y,a) in enumerate(((1,31.4,38),(2.7,32.8,14))):f.box('head',s*x-.5,y,4.7,s*x+.5,y+2.2,5.2,form(ELE,mid=5+i,power=1),r=[('z',-a*s)],piv=(s*x,y,5))
    f.as_('C')
    f.box('body',-4.45,11.2,-2.45,4.45,24.3,2.45,silk(NIT,3.4,.8,6));two(f,'arm',3.85,16,-2.45,8.45,24.35,2.45,silk(NIT,3.4,.8,5));two(f,'arm',3.75,21.4,-2.6,8.6,24.4,2.6,silk(NIT,4,.8,5))
    n=lambda c,m=3.8:silk(NIT,m,.9,5,hem=ELE[4],drop=c)
    two(f,'arm',3.5,16.4,-2.85,9,21.8,3,n(None),rz=4)
    P=lambda c=None,m=3.1,se=():edge(form(ELE,seams=se,mid=m,power=2.4,hi=(.45,.32),cut=c),ELE[6])
    two(f,'arm',3.75,12.3,-2.6,8.55,15.3,2.6,P(None,3.3));two(f,'arm',3.6,14.7,-2.8,8.9,17.4,2.85,P([1,0,0,0,1],3.7),rz=4)
    # breastplate and back plate, a band darker than the wings on them, then two waist lames
    f.box('body',-4.3,17,-2.8,4.3,23.4,2.95,P([2,1,0,0,0,0,0,1,2],1.7));f.box('body',-4.4,14.6,-2.75,4.4,17.6,2.85,P(None,2.9));f.box('body',-4.55,12.6,-2.85,4.55,15.2,2.95,P(None,2.5))
    f.box('body',-1,14.6,3,1,23,4,hand(['676','565','474','565','474','363'],ELE,form(ELE,mid=4)));
    WG=['77666.','676567','561176','561176','456765','.34554'];LW=['56665','56116','5611.','.455.','..3..']
    for s in(1,-1):
        w=lambda R,s=s:(lambda k,ww,h,rng:hand(R if (k=='F')==(s>0) else [r[::-1] for r in R],ELE,None)('F',ww,h,rng) if k in'FB' else base(1,1))
        f.box('body',*((.6,18.2,3,5.3,23.4,3.4) if s>0 else(-5.3,18.2,3,-.6,23.4,3.4)),w(WG),r=[('z',12*s),('y',10*s)],piv=(s*.6,20,3.2),faces='FB')
        f.box('body',*((.5,14.4,2.9,4.6,18.8,3.3) if s>0 else(-4.6,14.4,2.9,-.5,18.8,3.3)),w(LW),r=[('z',-10*s),('y',8*s)],piv=(s*.6,18,3.1),faces='FB')
        f.box('body',*((.1,17.6,-2.9,4.6,23,-2.5) if s>0 else(-4.6,17.6,-2.9,-.1,23,-2.5)),w(WG),r=[('z',8*s)],piv=(s*.4,20,-2.7),faces='FB')
        f.box('body',*((.1,13.8,-2.85,4,18.2,-2.45) if s>0 else(-4,13.8,-2.85,-.1,18.2,-2.45)),w(LW),r=[('z',-8*s)],piv=(s*.4,18,-2.7),faces='FB')
    lb(f,'larm',3.6,18,-2.95,9.2,20.7,3.1,P([1,0,0,0,0,1],2.8),rz=9);lb(f,'larm',3.5,20,-2.95,9.3,22.6,3.15,P([0,0,1,1,0,0],3.2),rz=8);lb(f,'rarm',3.6,20.4,-2.9,8.9,22.6,3,P([1,0,0,0,0,1],2.9),rz=7);lb(f,'rarm',3.55,21.9,-2.95,8.7,24.9,3.1,e(),rz=-7,piv=(5,25,0));lb(f,'larm',3.5,21.8,-3,9,24.9,3.2,e(),rz=-8,piv=(5,25,0));f.box('body',-4.7,22.8,-2.95,4.7,25,3.8,roll(NIT,3.9),r=[('x',7)],piv=(0,24,-2.9))
    f.as_('L');baggy(f,NIT,2.6,.2);panels(f,lambda c:n(None),5,4.6,10)
    f.box('body',-4.85,11,-2.95,4.85,13,3.2,e());pn(f,'tailf',-1.7,4,1.7,11.6,3.7,silk(NIT,4.8,.6,4,hem=ELE[5]),rx=9)
    for s in'lr':lb(f,s+'leg',1.4,6.2,-2.9,5.5,9.4,3.1,P([1,0,0,1],2.8),rz=9);lb(f,s+'leg',1.2,8.7,-2.85,5.2,12.1,3.2,P(None,3.6),rz=6)
    f.as_('B');wrapboots(f,LEA,NIT,3.6);two(f,'leg',-.15,1.4,-2.55,4.2,4.4,2.6,P(None,2.9));two(f,'leg',.3,1.2,2.4,3.9,6.2,3.2,P([1,0,0,1],3.8),rx=-3);return f
def adamant():
    """Old-world knight, from the ring: black ribbed plate with pointed arches, swept shoulders and a high collar, wine cloth in rags."""
    f=G(12);body(f,shirt=WINE[1:6],pants=WINE[0:5]);f.as_('H')
    def rib(k,a):
        if k in'FBRL':
            for x in range(1,a.shape[1],2):a[1:,x,:3]=a[1:,x,:3]*.55
    f.box('head',-4.6,23.4,-4.7,4.6,32.8,4.4,form(ADA,mid=4,power=3,tw=8,th=8,dec=rib))
    V=['.4576','45677','56k67','56k66','5kk56','45646','.3445','..345','...34']
    for s in(1,-1):
        g=lambda k,w,h,rng,s=s:hand(V if s<0 else [r[::-1] for r in V],ADA,None,{'k':BLK})('F',w,h,rng) if k in'FB' else form(ADA,mid=4)(k,w,h,rng)
        f.box('head',*((0,23.4,5.4,5.2,32.8,5.9) if s>0 else(-5.2,23.4,5.4,0,32.8,5.9)),g,r=[('y',18*s)],piv=(0,28,5.9),faces='FB')
        f.box('head',*((1.6,30.8,-3.6,2.6,34.2,4) if s>0 else(-2.6,30.8,-3.6,-1.6,34.2,4)),form(ADA,mid=4.4,power=2),r=[('z',14*s),('x',-5)],piv=(s*2,32,0))
    f.box('head',-.7,31,-4.8,.7,34.9,5.4,form(ADA,mid=5,power=2),r=[('x',-3)],piv=(0,33,0))
    f.box('head',-4.4,21.8,-4.95,4.4,26,-4.72,cl(WINE,[1,3,0,2,0,1,3,0,2],3.8))
    f.as_('C');coat(f,WINE,mid=3.4,lo=14);a=lambda c=None,m=3.4,d=None:edge(form(ADA,mid=m,power=3.4,hi=(.45,.33),cut=c,dec=d),ADA[6])
    f.box('body',-4.4,18.4,-2.95,4.4,23,3.4,a(None,3.4))
    RB=['667766','.5665.','667766','.5665.','.6776.','..56..']
    for y,w in((16.6,4),(14.8,3.4),(13.2,2.8)):f.box('body',-w,y,-2.9,w,y+1.4,3.4,form(ADA,mid=4.4,power=2.4))
    f.box('body',-.7,13,-3,.7,23,4,form(ADA,mid=4.8,power=2))
    for s in'lr':
        big=s=='l';A=lambda c:a(c,3.5)
        lb(f,s+'arm',3.5,(15.4 if big else 17.6),-2.7,9.1,(18.6 if big else 20.4),2.9,A([3,1,0,0,1,3]),rz=7)
        if big:lb(f,s+'arm',3.5,18,-2.8,9.1,21.2,3,A([3,1,0,0,1,3]),rz=5)
        lb(f,s+'arm',3.5,20.4,-3,9.2,24.9,3.2,A([2,1,0,0,1,2]),rz=-7,piv=(5,25,0))
        lb(f,s+'arm',3.65,12.3,-2.7,8.8,16,2.8,a(None,3.6),rz=2)
    for s in(1,-1):f.box('body',*((3.3,22.8,-2.9,3.9,25.6,2.6) if s>0 else(-3.9,22.8,-2.9,-3.3,25.6,2.6)),a(),r=[('z',-14*s)],piv=(s*3.6,23,0))
    f.box('body',-4,22.6,3,4,24.8,3.7,a(),r=[('x',-8)],piv=(0,22.6,3))
    f.as_('L');baggy(f,WINE,2.8,.2);w=lambda c,m=3.7:cl(WINE,[v*2 for v in c],m,e=WINE[5]);panels(f,w,2.2,1,9)
    for s in'lr':lb(f,s+'leg',.7,5.4,-2.8,5.6,8.8,3.3,a([3,1,0,1,3]),rz=9);lb(f,s+'leg',.7,8.2,-2.8,5.2,12,3.2,a(),rz=6)
    belt2(f,ADA,3.6,ELE)
    f.as_('B');wrapboots(f,ADA,WINE,4.6);two(f,'leg',.4,.8,2.2,4.2,4.8,3.4,a([2,0,0,2]),rx=-5);return f
NEW=[('Leather',leather),('Sturdy Leather',sturdy),('Chainmail',chain),('Copper',copper),('Iron',iron),('Gold',gold),('Diamond',diamond),('Electrum',electrum),('Adamant',adamant)]
import v11
leather.bare=True;sturdy.bare=True;gold.bare=True;chain.bare=True                                       # the player's own arms show
SETS=dict(NEW+v11.SETS);DYE={'Leather':dict(H=[TAT],C=[TAT],L=[TAT],B=[TAT]),'Sturdy Leather':dict(H=[MUST],C=[MUST],L=[MUST],B=[OAT]),'Chainmail':dict(H=[MOS],C=[MOS],L=[MOS],B=[MOS]),
 'Copper':dict(H=[AEG],C=[AEG],L=[AEG],B=[AEG]),'Iron':dict(H=[OCH],C=[OCH],L=[OCH],B=[OCH]),'Gold':dict(H=[BONE],C=[BONE],L=[BONE],B=[BONE]),'Diamond':dict(H=[SLA],C=[SLA],L=[SLA],B=[SLA]),
 'Electrum':dict(H=[NIT],C=[NIT],L=[NIT],B=[NIT]),'Adamant':dict(H=[WINE],C=[WINE],L=[WINE],B=[WINE]),'Steel':dict(H=[IND],C=[IND],L=[IND],B=[IND]),
 'Hepatizon':dict(H=[COT],C=[COT],L=[SAND],B=[OAT]),'Shakudo':dict(H=[SAGE],C=[SAGE],L=[SAGE],B=[SAGE])}
if __name__=='__main__':
    import sys
    im=Image.new('RGB',(5*400,4*520),(203,205,196));pose(IDLE)
    for i,(n,fn) in enumerate(NEW):
        if len(sys.argv)>1 and n[0] not in sys.argv[1]:continue
        for j,y in enumerate((-30,152)):f=fn();r=f.render(yaw=y,sc=13,W=400,H=520,cy=17.7);im.paste(r,(i%5*400,(i//5*2+j)*520),r)
        print(n,f.n-6)
    im.save('h.png')
