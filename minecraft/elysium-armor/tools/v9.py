"""Ninth round: the other eight sets, in round 8's style. A tunic first, metal strapped over it, one origin and palette each."""
import v8
from v8 import *
IRON=P('1f1f20','2e2d2d','403e3c','54514d','6c6863','8c8780','b4afa6','dfdad0')
GLD=P('5e300a','9a550a','b26411','d07b18','e9b115','fad64a','fdf55f','fffbd6')
DIA=P('0d4e60','11627a','1c7e9a','1a97aa','20bcc5','4ae9ed','a1fbf5','ffffff')
ELE=P('5b412e','7a6146','907a56','baa16a','dbcc83','ebe3a1','fff8c3','fcfcfc')
ADA=P('140e12','21181b','2e2629','3d3639','4d494d','6d686c','9a9398','d4ccd0')
MOS=P('1d2414','2b351b','3d4a25','526233','6d7f45','8fa05f','b5c286','dde4b8')
MUSH=P('3d2014','5a2f1c','7d4527','a05f36','c08050','d9a576','eccba4','fbeed8')
SAD=P('33190c','4c2813','6b3a1c','8c5029','ab6a3a','c98c58','e2b384','f7dcb9')
MUST=P('4a3208','69490e','8d6517','b18424','cda23b','e2be60','f1d890','fdf0c4')
OCH=P('4a260c','6c3a12','91531c','b36e2b','cf8c42','e3ab66','f1cb95','fde8c8')
SNOW=P('5c6673','7f8b98','a3aeb9','c3ccd4','dce3e8','edf1f4','f8fafb','ffffff')
SLA=P('1c2129','2a323d','3b4653','4f5d6c','687889','8a9aaa','b4c0cb','dde4ea')
SOOT=P('0f0d0d','1c1918','2b2624','3c3531','51483f','6e6255','958775','c4b8a4')
WINE=P('17090d','260e15','3a151f','51202c','6c2e3c','8c4453','b36d78','dcadb2')
NIT=P('0c0d22','141636','1e224e','2b3270','3f4b94','6474b8','98a6d8','d3dbf4')
def coat(f,p,sl=None,mid=3.6,lo=15.5,dec=None,sdec=None,cut=(0,1,0,0,1),folds=(.7,-.5,.4,-.6,.8,-.9,.2,0)):
    """the tunic every set starts from"""
    f.box('body',-4.45,11.2,-2.45,4.45,24.3,2.45,cloth4(p,mid=mid,folds=folds,tw=9,dec=dec))
    mir(f,'arm',3.85,lo,-2.45,8.45,24.35,2.45,cloth4(sl or p,mid=mid,folds=folds,dec=sdec,cut=list(cut)))
def cap(f,pal,rows,extra={},side=None,x=5,y0=23.4,y1=33,z=5):f.box('head',-x,y0,-z,x,y1,z,hand(rows,pal,side or form(pal,tw=8,th=8,hi=(.45,.25)),extra))
def pads(f,p,lo=19,x=9.4,t=11,only=None):
    for s_,pt in((1,'larm'),(-1,'rarm')):
        if only and pt!=only:continue
        a=(3.7,x);x0,x1=a if s_>0 else (-a[1],-a[0]);f.box(pt,x0,lo,-2.9,x1,25,3.1,p,r=[('z',-t*s_)],piv=(5*s_,25,0))
def cuffs(f,p,lo=12.8,hi=16.4):mir(f,'arm',3.65,lo,-2.75,8.75,hi,2.8,p)
def belt(f,pal,buckle=None,mid=2.8):f.box('body',-4.9,11,-2.95,4.9,13.2,3.1,form(pal,mid=mid,power=1.4,dec=(lambda k,a:a.__setitem__((slice(0,2),slice(3,5),slice(0,3)),buckle)) if buckle is not None else None) if buckle is None else form(pal,mid=mid,power=1.4,dec=lambda k,a:a.__setitem__((slice(0,2),slice(3,5),slice(0,3)),buckle) if k=='F' else None))
def dots(col,step=2,rows=(1,),o=0):
    def d(k,a):
        if k in'TD':return
        for y in rows:
            y=y if y>=0 else a.shape[0]+y
            if 0<=y<a.shape[0]:
                for x in range(o,a.shape[1],step):
                    if a[y,x,3]>0:a[y,x,:3]=col
    return d
def fade(pal,n=4):
    """scorched: the cloth burns to black toward its torn hem"""
    T=[0,2,1,0,3,1,2,0,1]
    def d(k,a):
        if k in'TD':return
        h,w=a.shape[:2]
        for x in range(w):
            m=n+T[(x+'FRBL'.index(k)*3)%9]-1
            for j in range(min(m,h)):
                if a[h-1-j,x,3]>0:a[h-1-j,x,:3]=pal[[0,1,1,2,3,4][min(j,5)] if m-j>1 else 5]
    return d
def leather():
    """Forager. Wet woods. Bark-brown hide over moss wool, under a mushroom cap."""
    f=G(5);body(f,shirt=MOS[1:6],pants=LEA[1:6]);f.as_('H')
    cap(f,LEA,['34444443','34455443','2......2','2......2','23....32','.34..43.','..3443..','...22...'],side=form(LEA,tw=8,th=8,mid=3.4,power=1.4,cut=[0,1,0,1,0,0,1,0]),x=4.8,y1=32.6,z=4.8)
    spots=lambda k,a:[a.__setitem__((y%a.shape[0],x%a.shape[1],slice(0,3)),MUSH[6]) for y,x in((1,2),(4,8),(8,4),(9,9),(5,1))] if k=='T' else None
    f.box('head',-6,30.8,-6,6,32.8,6,lambda k,w,h,rng:solid(BONE[4])(k,w,h,rng) if k=='D' else form(MUSH,mid=3.6,power=2.4,dec=spots)(k,w,h,rng))
    f.box('head',-4.4,32.8,-4.4,4.4,34.6,4.4,form(MUSH,mid=4.2,power=2.2,dec=spots))
    f.as_('C');coat(f,MOS)
    f.box('body',-4.3,13,-2.9,4.3,22.8,3.2,form(LEA,mid=3.7,power=2,cut=[1,0,0,2,0,0,1,0],dec=lambda k,a:([a.__setitem__((y,4,slice(0,3)),LEA[1]) for y in range(0,a.shape[0])],[a.__setitem__((y,x,slice(0,3)),OAT[5]) for y in(2,4,6) for x in(3,5)]) if k=='F' else None))
    pads(f,form(LEA,seams=(.5,),mid=3.8,power=1.8,cut=[1,0,1,0,0,1]),lo=19.4)
    cuffs(f,form(LEA,mid=3.2,power=1.4,dec=dots(OAT[5],2,(1,))))
    f.as_('L');legs(f,cloth4(LEA,mid=3.4),2);skirt(f,cloth4(MOS,mid=3.6,cut=[2,0,1,3,0,1,2,0]),5,4,.6);belt(f,LEA,OAT[5])
    f.box('body',2.4,7.8,2.6,5,11.6,4,form(LEA,mid=4,power=1.6))
    f.as_('B');shoes(f,form(LEA,seams=(.5,),mid=3,power=1.6),3.6)
    return f
def sturdy():
    """Courier. Post roads. A wrapped mustard riding coat with saddle leather buckled over it like horse tack."""
    f=G(6);body(f,shirt=MUST[1:6],pants=SAD[0:5]);f.as_('H')
    cap(f,SAD,['34444443','34455443','2......2','2......2','3......3','34....43','.34..43.','........'],side=form(SAD,tw=8,th=8,mid=3.4,power=1.6,cut=[0,0,1,2,2,1,0,0]),x=4.8,y1=32.4,z=4.8)
    f.box('head',-5.7,29.8,-5.7,5.7,32.4,5.7,fur(FUR,mid=4.4,cut=(0,)));f.box('head',-4.7,32.4,-4.7,4.7,33.6,4.7,form(SAD,mid=4,power=2))
    for s_ in(1,-1):f.box('head',*((4.8,24.6,-2.6,5.8,30,2.4) if s_>0 else(-5.8,24.6,-2.6,-4.8,30,2.4)),fur(FUR,mid=4,cut=(1,0,0,1)))
    f.as_('C')
    def lap(k,a):
        if k=='F':
            for y in range(a.shape[0]):
                x=int(7.6-y*.62)
                if 0<=x<9:a[y,x,:3]=SAD[2];a[y,max(0,x-1),:3]=SAD[4]
    coat(f,MUST,dec=lap)
    f.box('body',-4.7,23,-2.85,4.7,24.9,3,fur(FUR,mid=4.2,cut=(0,)))
    tack=lambda k,a:(a.__setitem__((slice(None),2,slice(0,3)),SAD[1]),a.__setitem__((slice(None),6,slice(0,3)),SAD[1]),[a.__setitem__((3,x,slice(0,3)),IRON[6]) for x in(2,6)]) if k in'FB' and a.shape[1]>6 else None
    f.box('body',-4.3,13.4,-2.95,4.3,19.8,3.2,form(SAD,seams=(.5,),mid=3.6,power=2.4,dec=tack))
    f.box('body',-4.4,12.4,-2.8,-2.9,24.6,2.9,form(SAD,mid=2.8,power=1.2,rim=False),r=[('z',26)],piv=(-1,18.5,0))
    pads(f,form(SAD,seams=(.4,.7),mid=3.6,power=2.6),only='larm',lo=18.6)
    cuffs(f,form(SAD,seams=(.5,),mid=3.4,power=2))
    f.as_('L');legs(f,cloth4(SAD,mid=2.6),2);skirt(f,cloth4(MUST,mid=3.6,cut=[0,1,0,0,2,0,1,0],dec=dots(SAD[3],1,(-3,))),4,4,.6)
    mir(f,'leg',1.6,5.4,-2.8,5.3,11.6,2.9,form(SAD,mid=3.5,power=2.2,cut=[1,0,0,0,1]),r=[('z',4)],piv=(4,12,0));belt(f,SAD,IRON[6],2.6)
    f.as_('B');shoes(f,form(SAD,seams=(.35,),mid=3,power=2),4)
    return f
def mailp(pal=IRON,cut=None,mid=3.4):
    def p(k,w,h,rng):
        L=np.array([[mid+(1.0 if (x+y)%2 else -.5)+(.7 if y%3==0 else 0)-1.5*max(0,(y+.5)/h-.6) for x in range(w)] for y in range(h)]);return q(pal,L,cut if k in'FBRL' else None)
    return p
def briar(k,a):
    """one bramble climbing across the mail"""
    if k in'TD':return
    h,w=a.shape[:2]
    for y in range(h):
        x=int(round((w-1)*(.5+.45*np.sin(y*.75+'FRBL'.index(k)))));a[y,x]=[*LEA[4],255]
        if y%3==1:a[y,min(w-1,x+1)]=[*MOS[5],255]
        if y%3==2 and x>0:a[y,x-1]=[*LEA[6],255]
def chain():
    """Hermit. Overgrown ruins. Old mail grown through with brambles, over a moss-green habit."""
    f=G(7);body(f,shirt=MOS[1:6],pants=MOS[0:5]);f.as_('H')
    side=lambda k,w,h,rng:mailp(cut=[0,1,0,0,1,0,1,0])(k,8,8,rng)
    cap(f,IRON,['35353535','53535353','4......4','5......5','4......4','53....35','35353535','.3.35.5.'],side=side)
    def th(k,w,h,rng):
        a=form(LEA,mid=3.8,power=1.4,rim=False)(k,w,h,rng)
        if k in'FBRL':
            for x in range(a.shape[1]):
                if x%3:a[0,x,3]=0
                else:a[0,x,:3]=LEA[6]
                if x%4==1:a[1,x,:3]=MOS[5]
        elif k=='T':a[1:-1,1:-1,3]=0
        return a
    f.box('head',-5.5,30.4,-5.5,5.5,33.4,5.5,th)
    f.as_('C');coat(f,MOS,mid=3.3,lo=13,cut=(1,0,2,0,1))
    f.box('body',-4.75,11.6,-2.85,4.75,24.2,2.9,lambda k,w,h,rng:(lambda a:(briar(k,a),a)[1])(mailp(cut=[0,2,0,1,3,0,1,0,2])(k,w,h,rng)))
    mir(f,'arm',3.7,18,-2.8,8.8,24.7,2.8,lambda k,w,h,rng:(lambda a:(briar(k,a) if f.n%2 else None,a)[1])(mailp(cut=[1,0,2,0,1])(k,w,h,rng)))
    f.box('body',-4.9,22.8,-2.9,4.9,25,3.1,cloth4(MOS,mid=3.9))
    f.as_('L');legs(f,cloth4(MOS,mid=2.4),2);skirt(f,cloth4(MOS,mid=3.3,cut=[3,0,1,4,0,2,1,0]),2,3,.65)
    skirt(f,mailp(cut=[2,0,3,1,0,2,1,3]),8,3,.95);f.box('body',-4.95,11,-3,4.95,13,3.15,rope)
    f.as_('B');shoes(f,form(LEA,seams=(.33,.66),mid=3.2,power=1.4),3.8)
    return f
def iron():
    """Caravan guard. Trade routes. An ox's brow plate and a heavy studded yoke over ochre robes and a wound turban."""
    f=G(8);body(f,shirt=OCH[1:6],pants=OCH[0:5]);f.as_('H')
    wind=cloth4(OCH,mid=3.8,folds=(.3,-.2,.4,-.3,.2,-.4,.3,0))
    def tur(k,w,h,rng):
        a=wind(k,8,8,rng)
        if k in'FBRL':
            for x in range(8):
                for y in range(8):
                    if (x+2*y)%5==0:a[y,x,:3]=OCH[2]
                    if (x+2*y)%5==1:a[y,x,:3]=OCH[5]
        return a
    cap(f,OCH,['34543454','54345434','45434543','3......3','2......2','45443544','34555443','.234432.'],side=tur)
    f.box('head',-5.4,30,-5.4,5.4,33.8,5.2,tur)
    f.box('head',-2.8,29.4,5.1,2.8,33.2,5.7,form(IRON,mid=3.6,power=4,hi=(.45,.35),cut=[1,0,0,0,0,1]))
    horn=['55...','6665.','.5665','...66','....7']
    for s_ in(1,-1):f.box('head',*((2.2,28.2,5.25,6.2,32.8,5.65) if s_>0 else(-6.2,28.2,5.25,-2.2,32.8,5.65)),lambda k,w,h,rng,s_=s_:hand([r if (k=='F')==(s_>0) else r[::-1] for r in horn],BONE,None)('F',w,h,rng),faces='FB')
    f.as_('C');coat(f,OCH,mid=3.5,lo=13.4,cut=(1,0,0,2,0))
    stud=lambda k,a:[a.__setitem__((y,x,slice(0,3)),IRON[7]) for y in(1,a.shape[0]-2) for x in(1,a.shape[1]-2)] if k in'FB' and a.shape[0]>4 else None
    f.box('body',-4.4,15.4,-2.95,4.4,22.8,3.4,form(IRON,seams=(.5,),mid=3.2,power=3.6,hi=(.45,.35),dec=stud))
    f.box('body',-4.9,22.4,-2.9,4.9,25,3.2,cloth4(OCH,mid=4))
    pads(f,form(IRON,seams=(.5,),mid=3.2,power=3.8,hi=(.45,.35)),x=9.6,t=9,lo=18.6);cuffs(f,form(LEA,mid=3.2,power=1.6,dec=dots(IRON[6],2,(1,))))
    f.as_('L');legs(f,cloth4(OCH,mid=2.6),2);skirt(f,cloth4(OCH,mid=3.5,cut=[1,0,2,0,0,1,0,3]),2.6,3.5,.6)
    mir(f,'leg',.3,6.6,-2.85,5.5,11.8,3.3,form(IRON,seams=(.5,),mid=3.2,power=3.6),r=[('z',4)],piv=(2,12,0));belt(f,LEA,IRON[6],2.6)
    f.as_('B');shoes(f,form(LEA,mid=3,power=1.8),3);mir(f,'leg',.1,0,1.2,4.7,2,3.4,form(IRON,mid=3.4))
    return f
def gold():
    """Burned heir. A fallen kingdom. A broken crown and half a cuirass, over court clothes scorched black at the hems."""
    f=G(9);body(f,shirt=SOOT[1:6],pants=SOOT[0:5]);f.as_('H')
    sc=cloth4(SOOT,mid=3.6,cut=[0,1,0,2,0,1,0,0]);cap(f,SOOT,['34454343','34554432','3......3','3......3','4......3','34....43','.34..43.','..3443..'],side=lambda k,w,h,rng:sc(k,8,8,rng),x=4.8,y1=32.7,z=4.8)
    C={'F':['.6......6..','.65..6..56.','.56.565.65.','55666765555','34455544433'],'R':['.6.........','.65....6...','.56...565..','56555.55565','34443.34443'],'B':['...6....6..','..565..565.','..55....55.','5565.555655','3444..34443'],'L':['..6.....6..','.565...565.','.55.....55.','55655655655','34443444443']}
    f.box('head',-5.4,29.8,-5.4,5.4,35,5.4,lambda k,w,h,rng:hand(C[k],GLD,None)('F',w,h,rng) if k in C else base(1,1))
    f.as_('C');coat(f,BONE,mid=4.3,sdec=fade(SOOT,3),cut=(1,0,2,0,1))
    f.box('body',-4.4,13.6,-2.95,4.4,22.9,3.4,lambda k,w,h,rng:hand(['556776554','567677655','456766543','345654433','4567654..','345654...','34454....','1343.....','.11......'] if k=='F' else ['445665544','456776554','345665443','334554332','.34554332','..3444321','...333211','....2211.','.....11..'],GLD,None)('F',w,h,rng) if k in'FB' else form(GLD,mid=3.2,cut=[4,3,1,2,4,5] if k=='R' else [1,0,0,1,0,1])(k,w,h,rng))
    f.box('body',-4.8,23,-2.85,4.8,24.9,3,cloth4(SOOT,mid=3.4));pads(f,form(GLD,seams=(.36,.68),power=4,hi=(.45,.38),cut=[0,1,0,2,0,1],dec=lambda k,a:a.__setitem__((-1,slice(None),slice(0,3)),SOOT[2]) if k in'FBRL' else None),only='rarm',lo=18.4)
    f.as_('L');legs(f,cloth4(SOOT,mid=3),2);skirt(f,cloth4(BONE,mid=4.2,cut=[3,0,1,4,0,2,1,0],dec=fade(SOOT,5)),2.4,3.5,.65);belt(f,GLD,None,3)
    f.box('rleg',-5.4,6.4,-2.85,-.3,11.8,3.3,form(GLD,seams=(.5,),power=3.8,cut=[2,0,0,1,0]),r=[('z',-4)],piv=(-2,12,0))
    f.as_('B');shoes(f,form(SOOT,mid=3.2,power=2),3);mir(f,'leg',.1,0,1.2,4.7,2,3.4,form(GLD,mid=3.2))
    return f
def diamond():
    """Climber. High passes. Cut blue plates lashed over slate wool and white fur, with a mountain goat's curled horns."""
    f=G(10);body(f,shirt=SLA[1:6],pants=SLA[0:5]);f.as_('H')
    w_=cloth4(SLA,mid=3.6);cap(f,SLA,['34454343','45565443','4......3','3......3','3......3','3......3','34....43','.344443.'],side=lambda k,w,h,rng:w_(k,8,8,rng),x=4.7,y1=32.8,z=4.6)
    FR=lambda k,w,h,rng:hand(['4565465645','6........5','5........6','4........4','6........5','5........4','4........6','5........5','64......46','.55646564.'],SNOW,None)('F',w,h,rng) if k in'FB' else fur(SNOW,mid=4.2,cut=(0,))(k,w,h,rng)
    f.box('head',-5.3,23.6,3.2,5.3,33.6,5.3,FR)
    f.box('head',-2.6,30.2,5.2,2.6,33,5.7,hand(['36763','56775','.565.'],DIA,form(DIA)))
    horn=['.65656.','6.....5','5.565.6','6.6.5.5','5.5...6','6.6565.','5......']
    for s_ in(1,-1):f.box('head',*((4.9,26.4,-3.9,6.1,33.4,3.1) if s_>0 else(-6.1,26.4,-3.9,-4.9,33.4,3.1)),lambda k,w,h,rng:hand([r[::-1] for r in horn] if k=='L' else horn,BONE,None)('F',w,h,rng) if k in'RL' else base(1,1),faces='RL')
    f.as_('C');coat(f,SLA,mid=3.6,lo=14)
    f.box('body',-4.8,22.6,-2.9,4.8,25,3.3,fur(SNOW,mid=4.4,cut=(0,1,0,0,1)))
    f.box('body',-3.9,14.4,2.2,3.9,22.8,3.4,hand(['35677642','24677653','14566543','35542467','24431356','13320245','.123334.','..1232..'],DIA,form(DIA)),faces='FRLT')
    f.box('body',-3.9,14.4,-3,3.9,22.6,-2.2,lambda k,w,h,rng:hand(['25566542','14677631','13566521','24355312','13244201','.122211.','..1111..'],DIA,None)('F',w,h,rng) if k=='B' else form(DIA)(k,w,h,rng),faces='BRLT');f.box('body',-4.6,16,-2.8,4.6,17.4,2.8,form(LEA,mid=3,power=1.2));pads(f,form(DIA,seams=(.5,),power=4.4,hi=(.4,.3),cut=[1,0,0,1,0,2]),lo=19.4)
    cuffs(f,fur(SNOW,mid=4.2,cut=(0,1,0,0)),13,15.4)
    f.as_('L');legs(f,cloth4(SLA,mid=2.8),2);skirt(f,cloth4(SLA,mid=3.6),6,4,.6);mir(f,'leg',-.3,5.4,-2.9,5.2,7.2,2.95,fur(SNOW,mid=4.2,cut=(1,0,0,1,0)))
    mir(f,'leg',.3,8.2,-2.8,5.5,11.8,3.3,form(DIA,power=4.4,hi=(.4,.3),cut=[2,1,0,0,1,2]),r=[('z',4)],piv=(2,12,0))
    mir(f,'leg',.0,2.8,-2.85,4.7,5.4,3.3,form(DIA,power=4.4,cut=[1,0,0,1]));belt(f,LEA,DIA[5],2.8)
    f.as_('B');shoes(f,form(LEA,mid=3,power=1.8),3);mir(f,'leg',-.15,2.4,-2.8,4.8,4,3.1,fur(SNOW,mid=4.3,cut=(0,1,0)))
    return f
def electrum():
    """Pilgrim. Desert shrines. Pale punched tin in the shape of a moth, over night-blue robes."""
    f=G(11);body(f,shirt=NIT[1:6],pants=NIT[0:5]);f.as_('H')
    cl=cloth4(NIT,mid=3.8);cap(f,NIT,['34454343','45565443','4......3','3......3','5......5','45555554','34455443','.234432.'],side=lambda k,w,h,rng:cl(k,8,8,rng),x=4.8,y1=32.8,z=4.7)
    f.box('head',-5.1,29.6,-5,5.1,31.6,5.1,form(ELE,mid=3.8,power=2,dec=dots(ELE[0],2,(1,),1)))
    AN=['6........6','56......65','.5.6..6.5.','.655665556','..5676655.','...5665...'];AN=['6.6....6.6','.66....66.','66......66','.56....65.','..567765..']
    f.box('head',-4.8,30.4,5,4.8,35,5.5,lambda k,w,h,rng:hand(AN,ELE,None)('F',w,h,rng),faces='FB')
    f.as_('C');star=lambda k,a:[a.__setitem__((y%a.shape[0],x%a.shape[1],slice(0,3)),NIT[6]) for y,x in((2,1),(5,3),(8,0),(9,4))] if k in'FBRL' else None
    coat(f,NIT,mid=3.6,lo=14);mir(f,'arm',3.6,11.8,-2.9,9.2,17,3.3,cloth4(NIT,mid=3.6,cut=[0,1,2,0,1,0],dec=both(star,dots(ELE[4],1,(0,)))))
    W=['76......67','6765115676','5676116765','4567116754','3456116543','.34511543.','.56611665.','.5k6116k5.','..55..55..']
    f.box('body',-4.8,14.2,2.4,4.8,23.4,3.4,hand(W,ELE,form(ELE,mid=3.4),{'k':NIT[2]}),faces='FT');f.box('body',-4.8,14.2,-2.95,4.8,23.4,-2.5,lambda k,w,h,rng:hand(W,ELE,None,{'k':NIT[2]})('F',w,h,rng) if k=='B' else base(1,1),faces='B')
    pads(f,form(ELE,seams=(.5,),power=3.4,cut=[2,1,0,0,1,2],dec=dots(ELE[0],2,(1,4),1)),lo=18.8)
    f.as_('L');legs(f,cloth4(NIT,mid=2.6),2);skirt(f,cloth4(NIT,mid=3.6,cut=[1,0,2,0,3,0,1,0],dec=both(star,dots(ELE[4],2,(-4,)))),1.8,3,.65)
    f.box('body',-4.9,11,-2.95,4.9,13.2,3.1,form(ELE,mid=3.4,power=2,dec=dots(ELE[0],2,(1,),1)))
    f.box('body',-1.6,4,3.0,1.6,11.4,3.5,cloth4(NIT,mid=4.4,cut=[0,1,0],dec=dots(ELE[5],1,(-3,))),faces='FB')
    f.as_('B');shoes(f,form(LEA,mid=3,power=1.8),2.4);mir(f,'leg',.0,1.4,-2.9,4.7,4,3.1,form(ELE,mid=3.4));f.as_('L');mir(f,'leg',.3,7,-2.8,5.5,11.8,3.3,form(ELE,seams=(.5,),power=3.2,cut=[2,1,0,0,1,2],dec=dots(ELE[0],2,(1,),1)),r=[('z',4)],piv=(2,12,0))
    return f
def adamant():
    """Old-world knight. The ring. Black ribbed plate with pointed arches, over wine cloth gone to rags."""
    f=G(12);body(f,shirt=WINE[1:6],pants=WINE[0:5]);f.as_('H')
    def rib(k,a):
        if k in'FBRL':
            for x in range(1,a.shape[1],2):a[1:,x,:3]=a[1:,x,:3]*.55
    side=form(ADA,mid=4,power=3,tw=8,th=8,dec=rib,cut=[0,0,1,0,0,1,0,0])
    cap(f,ADA,['24577542','35677653','56k77k65','5kk67kk5','5kk56kk5','45k55k54','345kk543','.34kk43.'],{'k':BLK},side=side)
    f.box('head',-.8,24,4.9,.8,34.4,5.6,form(ADA,mid=5,power=2.4));f.box('head',-.8,32.8,-5,.8,34.4,5,form(ADA,mid=4.6,power=2))
    f.as_('C');coat(f,WINE,mid=3.4)
    RB=['5677.7765','1121.1211','567757765','1121.1211','.56757765','.1121121.','..567765.','..11211..','...565...'];RB=['567767765','111151111','567767765','111151111','456767654','.1115111.','.4567654.','..11511..','...565...']
    f.box('body',-4.4,13.4,-2.95,4.4,22.9,3.4,lambda k,w,h,rng:hand(RB,ADA,None)('F',w,h,rng) if k in'FB' else form(ADA,seams=(.22,.44,.66),mid=3.8)(k,w,h,rng))
    f.box('body',-4.9,22.6,-2.9,4.9,25,3.1,form(ADA,mid=3.8,power=2.4))
    pads(f,form(ADA,seams=(.3,.6),mid=3.8,power=3.6,hi=(.45,.38),cut=[2,1,0,0,1,2]),x=9.7,t=9,lo=17.6);cuffs(f,form(ADA,seams=(.5,),mid=3.8,power=3.4))
    f.as_('L');legs(f,form(ADA,mid=3,power=1.6),2);skirt(f,cloth4(WINE,mid=3.6,cut=[4,0,2,5,0,3,1,2]),2,3,.6)
    mir(f,'leg',.3,5.6,-2.85,5.5,11.8,3.3,form(ADA,seams=(.5,),mid=3.8,power=3.6,cut=[2,1,0,1,2]),r=[('z',4)],piv=(2,12,0));belt(f,ADA,WINE[5],3.4)
    f.as_('B');shoes(f,form(ADA,seams=(.5,),mid=3.6,power=3.4),4)
    return f
NEW=[('Leather',leather),('Sturdy Leather',sturdy),('Chainmail',chain),('Iron',iron),('Gold',gold),('Diamond',diamond),('Electrum',electrum),('Adamant',adamant)]
ALL=dict(v8.SETS+NEW);SETS=[(n,ALL[n]) for n in('Leather','Sturdy Leather','Chainmail','Copper','Iron','Gold','Diamond','Steel','Hepatizon','Shakudo','Electrum','Adamant')]
if __name__=='__main__':
    im=Image.new('RGB',(6*340,4*430),(203,205,196))
    for i,(n,fn) in enumerate(SETS):
        for j,y in enumerate((-32,150)):r=fn().render(yaw=y,sc=11.5,W=340,H=430,cy=18.3);im.paste(r,(i%6*340,(i//6*2+j)*430),r)
    im.save('h.png')
