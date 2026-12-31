"""Fourth round. Matcha's own ramps (8 steps, near black to near white), its centred highlights, bright rim over dark
step, checker blending, curved cut lower edges, and vanilla texel layout. Helmets stay inside the vanilla helmet box."""
import numpy as np
from fig import *
import now
from now import tex,boxuv,F2
STEEL=P('2f2b30','3f3b3f','4a464b','5b565b','7c7b7c','a4a2a4','cccacc','f7f3f9')
COP=P('612815','823b24','9c4e31','b75635','cc6542','e77c56','ffb17c','ffd9ae')
PLUM=P('382834','453040','563849','73475a','965773','b46f8d','c887a3','ffd9ae')
VER=P('1f4a41','2a6153','387a66','4a9680','62b196','86cbae','b4e6cb','dcf7e4')
GOLD=P('5c3208','7c4a0e','9c6414','c28a1e','e0ac30','f3cd56','fdec92','fffbd6')
LEA=P('2c1e16','3a291d','503b2c','624632','7f5c46','a0754f','c69d6e','e4c79a')
IND=P('171a2b','20253b','2b3250','3a4469','4e5b86','6a79a4','8f9dc2','bcc7de')
OAT=P('4a3c2f','65543f','837055','a08c6c','bda988','d6c5a3','ebdfc3','fbf5e4')
STR=P('4a3513','6a4e1f','8a6a2c','ab873c','c8a552','e0c274','f2dd9c','fff3cb')
CRI=P('34100f','4e1816','6e2420','92332b','b54a3b','d06a55','e8957d','f8c4ad')
def q(pal,L,cut=None,over=None):
    """levels -> colours; half steps become Matcha's checker"""
    h,w=L.shape;i=np.zeros((h,w),int)
    for y in range(h):
        for x in range(w):
            b=int(np.floor(L[y,x]));f=L[y,x]-b;i[y,x]=b+(1 if f>.68 or (f>.34 and (x+y)%2) else 0)
    a=fill(pal,np.clip(i,0,len(pal)-1))
    if over is not None:over(a)
    if cut is not None:
        for x in range(w):
            n=cut[x%len(cut)]
            if n:a[h-n:,x,3]=0
    return a
def form(pal,seams=(),hi=(.42,.28),power=3.4,mid=3.1,cut=None,dec=None,tw=None,th=None,rim=True,top=9):
    """a raised, polished form: one centred highlight, light upper rim, dark under-edge; seams split it into lames"""
    def f(k,w,h,rng):
        if k in'FB':w,h=tw or w,th or h
        elif k in'RL':h=th or h
        else:w=tw or w
        L=np.zeros((h,w))
        if k in'TD':
            for y in range(h):
                for x in range(w):
                    e=min(x,y,w-1-x,h-1-y);L[y,x]=(5.6 if e==0 else 2.6+(1.2 if (x+y)%2 else 0)) if k=='T' else 1
            if k=='T' and w>3 and h>3:L[h//2-1,w//2-1]=min(7,top+1);L[h//2-1,w//2]=6;L[h//2,w//2-1]=6
            if k=='T' and (w<4 or h<4):L[:]=5;L[0]=6
            return q(pal,L)
        s=sorted(set([0]+[int(round(v*h)) for v in seams]+[h]))
        side=0 if k=='F' else -.5
        cx=hi[0] if k in'FL' else (1-hi[0] if k=='R' else .5)
        for a,b in zip(s,s[1:]):
            n=b-a
            for y in range(a,b):
                for x in range(w):
                    dx=(x+.5)/w-cx;dy=(y-a+.5)/n-hi[1]
                    v=mid+side+power*np.exp(-(dx/.26)**2-(dy/.34)**2)-(1.5*max(0,(y-a+.5)/n-.55)*2)
                    if x in(0,w-1) and w>3:v-=.9
                    if rim and y==a:v+=1.1
                    if y==b-1 and n>1:v-=1.6
                    L[y,x]=min(v,top)
        return q(pal,L,cut if k in'FBRL' else None,(lambda a:dec(k,a)) if dec else None)
    return f
def cloth4(pal,folds=(0,1.4,.4,-1.2,-.2,1.0,-1.4,.2),mid=3.0,cut=None,dec=None,tw=None):
    """heavy cloth: lit fold ridges beside dark creases, lighter on top, darker at the hem"""
    def f(k,w,h,rng):
        if tw and k in'FBTD':w=tw
        L=np.zeros((h,w));o={'F':0,'R':3,'B':5,'L':2,'T':0,'D':0}[k]
        for y in range(h):
            for x in range(w):
                t=(y+.5)/h;L[y,x]=mid+folds[(x+o+(1 if y>h*.55 else 0))%len(folds)]*(.55+.6*t)+1.5*max(0,.4-t)*2-1.6*max(0,t-.6)
                if y==0:L[y,x]+=1
        if k=='T':L[:]=4.6;L[0]=5.4
        if k=='D':L[:]=.5
        return q(pal,L,cut if k in'FBRL' else None,(lambda a:dec(k,a)) if dec else None)
    return f
def hand(rows,pal,other,extra={}):
    """hand-drawn front, digits are ramp steps, '.' is a hole"""
    def f(k,w,h,rng):
        if k!='F':return other(k,w,h,rng)
        a=base(len(rows[0]),len(rows))
        for y,r in enumerate(rows):
            for x,c in enumerate(r):
                if c!='.':a[y,x,:3]=extra[c] if c in extra else pal[int(c)];a[y,x,3]=255
        return a
    return f
BLK=hx('0e0c10')
CLOAK=0 # 1: cloth worn, big shoulders hidden; 2: hood up too, crest hidden
def verd(level,o=0):
    """bright verdigris gathered at the lower edge, running up in uneven tongues"""
    T=[1,3,0,1,2,0,0,2,4,1,0,1]
    def d(k,a):
        h,w=a.shape[:2]
        if k=='T':
            for x,y,c in((0,h-1,3),(1,h-1,4),(0,h-2,3),(w-1,0,3),(w-2,0,4)):
                if w>4:a[y,x,:3]=VER[c]
            return
        if k=='D':a[...,:3]=VER[1];return
        for x in range(w):
            n=max(0,min(h,int(round(h*level*.4))+T[(x+o+'FRBL'.index(k)*5)%12]-1))
            for j in range(n):a[h-1-j,x,:3]=VER[[1,3,4,5,4,3][min(j,5)] if j<n-1 else 5]
    return d
def M(f,name,ns,part,which='o',only=None):
    """Matcha's own painted shell, untouched"""
    o=tex(f'{ns}/textures/entity/equipment/humanoid/{name}.png');l=tex(f'{ns}/textures/entity/equipment/humanoid_leggings/{name}.png')
    if part=='legs':
        F2.g(f,'body',-4,12,-2,4,24,2,.5,boxuv(l,16,16,8,12,4));F2.g(f,'rleg',-4,0,-2,0,12,2,.5,boxuv(l,0,16,4,12,4));F2.g(f,'lleg',0,0,-2,4,12,2,.5,boxuv(l,0,16,4,12,4,True))
    if part=='boots':
        F2.g(f,'rleg',-4,0,-2,0,12,2,1,boxuv(o,0,16,4,12,4));F2.g(f,'lleg',0,0,-2,4,12,2,1,boxuv(o,0,16,4,12,4,True))
    if part=='body':F2.g(f,'body',-4,12,-2,4,24,2,1,boxuv(o,16,16,8,12,4))
    if part=='arms':
        F2.g(f,'rarm',-8,12,-2,-4,24,2,1,boxuv(o,40,16,4,12,4));F2.g(f,'larm',4,12,-2,8,24,2,1,boxuv(o,40,16,4,12,4,True))
class G(F2):
    own=None
    def as_(s,k):s.own=k;return s
RU=P('4a2a20','703c26','92532f')
def rust(x0):
    def d(k,a):
        h,w=a.shape[:2]
        if k in'FR':
            for x,y,c in((0,h-2,1),(1,h-2,2),(1,h-3,1),(0,h-3,0),(2,h-2,0)):
                if x0+x<w:a[y,x0+x,:3]=RU[c]
    return d
def rope(k,w,h,rng):return fill(STR,np.array([[ [6,4,2,1][(x+y)%4] for x in range(w)] for y in range(h)]))
def steel():
    f=G(1);body(f)
    f.as_('H');side=form(STEEL,seams=(.38,.5),tw=8,th=8,hi=(.4,.25))
    f.box('head',-5,23.4,-5,5,33,5,hand(['35677542','24566431','12233210','56777765','1kkkkkk1','35675432','23564321','.234321.'],STEEL,side,{'k':BLK}))
    if CLOAK<2:f.box('head',-1,30.8,-5.3,1,34.6,5.5,form(STEEL,power=2.5,mid=4))
    f.as_('C');M(f,'steel','matcha','body');M(f,'steel','matcha','arms')
    for s_,pt in(() if CLOAK else ((1,'larm'),(-1,'rarm'))):
        a=(3.4,10.4);x0,x1=a if s_>0 else (-a[1],-a[0])
        f.box(pt,x0,18.2,-3,x1,25,3.6,form(STEEL,seams=(.36,.68),hi=(.45,.4),power=3.6,cut=[1,0,0,0,0,0,1],dec=rust(3) if s_>0 else None),r=[('z',-14*s_)],piv=(4*s_,25,0))
    f.as_('L');M(f,'steel','matcha','legs')
    f.box('body',-5,11,-3,5,13.4,3.1,rope)
    mir(f,'leg',-.1,3.4,-2.8,4.8,12,2.8,cloth4(IND,cut=[2,0,1,3,0,1,0,2]))
    mir(f,'leg',.5,6.4,-3,5.4,12,3.3,form(STEEL,seams=(.5,),hi=(.45,.4),cut=[1,0,0,0,1]),r=[('z',4)],piv=(2,12,0))
    f.box('body',-1.9,2.6,3.1,1.9,12,3.6,cloth4(IND,mid=3.6,cut=[3,0,1,4]),r=[('x',-5)],piv=(0,12,3.2))
    f.as_('B');M(f,'steel','matcha','boots')
    return f
def copper():
    f=G(2);body(f,shirt=OAT[1:6],pants=IND[1:6])
    f.as_('H');side=form(COP,seams=(.34,),tw=8,th=8,hi=(.45,.22),cut=[0,0,1,2,2,1,0,0],dec=verd(.35))
    f.box('head',-5,23.4,-5,5,33,5,hand(['24677642','35566532','12222221','56677654','2......1','34....21','v34..32v','.v3..2v.'],COP,side,{'v':VER[4]}))
    if CLOAK<2:f.box('head',-3.6,32.8,-3.6,3.6,34.4,3.6,form(COP,mid=4,power=2.5));f.box('head',-1,34.4,-1,1,35.6,1,form(COP,mid=5))
    f.as_('C')
    f.box('body',-4.9,15,-3,4.9,23.8,3,hand(['.23....32.','3455335543','2466776532','2456776421','1345665321','1123443211','4566665543','v23454321v','vw234432vw','.vwv33vwv.'],COP,form(COP,seams=(.62,),tw=10,cut=[1,0,0,0,0,0,1],dec=verd(.4)),{'v':VER[3],'w':VER[5]}))
    f.box('body',-4.7,23.2,-3,4.7,25.2,3.4,cloth4(CRI,mid=3.4))
    if not CLOAK:f.box('larm',3.8,18.8,-3,9.6,25,3.6,form(COP,seams=(.62,),hi=(.45,.35),power=4,cut=[1,0,0,0,0,1],dec=verd(.45,2)))
    if not CLOAK:f.box('larm',9.4,20,-2.2,10.7,24.2,2.8,form(COP,mid=4,power=3,dec=verd(.3)))
    f.box('rarm',-8.7,16.8,-2.6,-3.6,24.7,2.6,cloth4(OAT,mid=3.6,cut=[0,1,0,2,1]))
    f.as_('L')
    f.box('body',-4.8,11,-2.9,4.8,13,2.9,form(LEA,mid=3,power=1.5))
    def ap(k,a):
        if k in'FB':a[1,:,:3]=LEA[1];a[5,1:4,:3]=LEA[1];a[4,1:4,:3]=LEA[6];a[4,2,:3]=COP[6];a[3,2,:3]=COP[7];a[5,2,:3]=COP[3]
    f.box('body',-4,3,3,4,13.4,3.6,cloth4(LEA,mid=3.3,folds=(.4,.9,.3,-.6,.2,.8,-.7,-.2),cut=[2,0,1,0,0,2,1,3],dec=ap),r=[('x',-5)],piv=(0,13.4,3))
    mir(f,'leg',-.1,2.6,-2.6,4.6,11.4,2.6,cloth4(IND))
    f.as_('B');M(f,'copper','minecraft','boots')
    return f
def shakudo():
    f=G(3);body(f,shirt=OAT[1:6],pants=OAT[1:6])
    f.as_('H');side=form(PLUM,seams=(.34,.56,.78),tw=8,th=8,hi=(.45,.3),top=6)
    f.box('head',-5,23.4,-5,5,33,5,hand(['23566532','34677643','12333321','g55gg55g','2......2','36....43','2accbba2','.abbaab.'],PLUM,side,{'g':GOLD[5],'a':IND[2],'b':IND[4],'c':IND[5]}))
    # small gold crescent, the only thing that rises above the helmet
    cres=['6........5','65......54','465....543','.45655432.','..344321..']
    if CLOAK<2:f.box('head',-5,30.6,5.1,5,35.6,5.5,lambda k,w,h,rng:hand([r[::-1] for r in cres] if k=='B' else cres,GOLD,None)('F',w,h,rng) if k in'FB' else base(1,1),faces='FB')
    f.as_('C');v=['4a54..55a4','3ba5445ab3','24ba33ab42','235ba3b532','1245bab421','2134abba31','2123.4bba2','31234234ba','2212323431','3221223321','2321122321','1211112211'];v=[r.replace('.','3') for r in v]
    f.box('body',-4.9,12.4,-3,4.9,24.6,3,hand(v,PLUM,cloth4(PLUM,mid=3.2,tw=10),{'a':OAT[4],'b':OAT[6]}))
    mir(f,'arm',3.7,20,-2.9,9.3,25,2.9,form(PLUM,seams=(.4,.7),hi=(.45,.4),power=3.8,top=6))
    mir(f,'arm',3.7,14,-2.7,8.8,21,2.7,cloth4(PLUM));mir(f,'arm',3.5,11.4,-3,9.4,17.4,3.8,cloth4(PLUM,mid=3.4,cut=[0,1,2,0,0,3,1,0]))
    f.as_('L')
    def sash(k,a):
        if k in'TD':return
        for x in range(a.shape[1]):a[0,x,:3]=CRI[5 if x%4 else 6];a[1,x,:3]=OAT[6] if x%4<2 else CRI[2];a[2:,x,:3]=CRI[3 if x%4 else 2]
    f.box('body',-5,11,-3,5,14,3.2,form(CRI,dec=sash))
    mir(f,'leg',-.1,1,-3,5.1,12,3.1,cloth4(PLUM,mid=3.1,cut=[0,3,1,0,2,4,0,1]),r=[('z',2.5)],piv=(2,12,0))
    f.as_('B');mir(f,'leg',-.2,0,-2.6,4.6,2,3,form(STR,mid=3.5,power=2))
    return f
WOOL=P('2e231a','443426','5d4934','776046','917858','ab9170','c4ab88','d9c4a2')
def cloaked(fn,up):
    """stand-in for the hooded cloak, built from the sizes its thread sent; hood folded or raised"""
    global CLOAK
    CLOAK=2 if up else 1
    try:f=fn()
    finally:CLOAK=0
    c=lambda **k:cloth4(WOOL,mid=3.2,**k);cut=[0,1,2,0,3,1,0,0,2,1]
    f.box('body',-11.4,21,-4.8,11.4,25.9,4.2,c())
    f.box('body',-11.4,4,-4.4,11.4,22,-3.3,c(cut=cut),r=[('x',5)],piv=(0,22,-3.3))
    for q in(1,-1):
        x0,x1=(9,11.4) if q>0 else (-11.4,-9);f.box('body',x0,5,-4.4,x1,22,4,c(cut=cut),r=[('z',3*q)],piv=(10*q,22,0))
    if up:
        f.box('head',-5.8,23.6,-5.8,5.8,33.8,4.6,c(),faces='BRL');f.box('head',-5.8,33.1,-5.8,5.8,34.2,5.6,c());f.box('head',-3.6,29,-7.4,3.6,33.4,-5.6,c())
        for q in(1,-1):f.box('head',min(q*4.9,q*5.9),23.6,4.4,max(q*4.9,q*5.9),33.4,5.6,c())
    else:f.box('body',-5.2,21.2,-8.6,5.2,26.2,-4,c(),r=[('x',8)])
    return f
SETS=[('Copper',copper),('Steel',steel),('Shakudo',shakudo)]
