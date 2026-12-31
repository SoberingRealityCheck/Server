"""python3 weapons.py <assets/elysium_armor> [sheet.png]: swords, tools and spears in the metal and cloth of each armor set.
Rules: every kind of tool has one outline, the game's own, so it is known at a glance; a metal shows in its colours, grip and binding.
A blade runs light to dark across its width with no dots; each part has its own dark rim, darkest at the lower right; the handle
(GRIP) and the one ornament on it (ORN) are the set's alone. Digits are the set's metal, 0 dark to 7 light, the ramp its armor uses. Written to items/worn/, which replaces an
icon by the name of its item model. Spears keep the game's hand model: point at the top left, full length."""
import sys,os,json
from PIL import Image
R=lambda s:[tuple(bytes.fromhex(c)) for c in s.split()]
STEEL=R('2f2b30 3f3b3f 4a464b 5b565b 7c7b7c a4a2a4 cccacc f7f3f9')
BRZ=R('23130e 432411 673a19 8c5626 b0783a cf9c58 e6c088 f8e3bb')
SHK=R('09080d 121019 1c1826 292337 3e3551 62567a 9c91b0 e9e4f0')
LEA=R('2c1e16 3a291d 503b2c 624632 7f5c46 a0754f c69d6e e4c79a')
IND=R('171a2b 20253b 2b3250 3a4469 4e5b86 6a79a4 8f9dc2 bcc7de')
COT=R('6a5a44 8a775c ab9777 c8b594 dfd0b3 eee3cb f7f0de fffaf0')
BRICK=R('3a1416 561d1b 752a22 96392b b34e38 ca694c de8c6c f2b797')
SAGE=R('232d25 31402f 45583f 5e7353 7a8f6a 9bae87 bfcdaa e2e9cd')
TRQ=R('12383c 1c5557 2a7a78 3f9e97 5fc0b4 8edccd bdf0e2 e8fff8')
AEG=R('1e2d3b 284053 34566f 416d8b 5385a4 71a0ba 9dc0d0 d1e1e6')
VER=R('1f4a41 2a6153 387a66 4a9680 62b196 86cbae b4e6cb dcf7e4')
COP=R('612815 823b24 9c4e31 b75635 cc6542 e77c56 ffb17c ffd9ae')
IRON=R('1f1f20 2e2d2d 403e3c 54514d 6c6863 8c8780 b4afa6 dfdad0')
OCH=R('492d18 674021 88582d a7723e c18e54 d5aa75 e5c89d f3e2c9')
BONE=R('5b4f40 7a6b56 9b8a70 b9a78a d3c3a6 e6dac1 f4ecd9 fffaf0')
GLD=R('5e300a 9a550a b26411 d07b18 e9b115 fad64a fdf55f fffbd6')
SOOT=R('0f0d0d 1c1918 2b2624 3c3531 51483f 6e6255 958775 c4b8a4')
DIA=R('0d4e60 11627a 1c7e9a 1a97aa 20bcc5 4ae9ed a1fbf5 ffffff')
SLA=R('1c2129 2a323d 3b4653 4f5d6c 687889 8a9aaa b4c0cb dde4ea')
SNOW=R('5c6673 7f8b98 a3aeb9 c3ccd4 dce3e8 edf1f4 f8fafb ffffff')
ROPE=R('4a3513 6a4e1f 8a6a2c ab873c c8a552 e0c274 f2dd9c fff3cb')
ELE=R('5b412e 7a6146 907a56 baa16a dbcc83 ebe3a1 fff8c3 fcfcfc')
NIT=R('151523 1d1e34 272948 343865 474f84 6a75a7 9aa4c8 d0d5e7')
ADA=R('140e12 21181b 2e2629 3d3639 4d494d 6d686c 9a9398 d4ccd0')
WINE=R('17090d 260e15 3a151f 51202c 6c2e3c 8c4453 b36d78 dcadb2')
MOSS=R('1d2416 2b3620 3f4c2b 566637 70824a 8f9f66 b3be8c d9deb8')
WOD=R('33210f 47300f 5f431a 785826 957135 b18c4a cda968 e9cf97')
# metal, cloth of the grip, wood, band at the end of the grip, binding under a spear's head
SETS={
 'copper':dict(ns='minecraft',metal=COP,cloth=AEG,wood=LEA,band=(COT,5),tie=AEG),
 'iron':dict(ns='minecraft',metal=IRON,cloth=OCH,wood=LEA,wd=-1,tie=OCH),
 'golden':dict(ns='minecraft',metal=GLD,cloth=BONE,wood=SOOT,rim=(3,1),tie=BONE),
 'diamond':dict(ns='minecraft',metal=DIA,cloth=ROPE,wood=LEA,tie=SNOW),
 'steel':dict(ns='matcha',metal=STEEL,cloth=IND,wood=LEA,tie=IND),
 'hepatizon':dict(ns='matcha',metal=BRZ,rim=(2,1),cloth=COT,wood=LEA,band=(BRICK,4),tie=BRICK),
 'shakudo':dict(ns='matcha',metal=SHK,cloth=SAGE,wood=SHK,rim=(3,0),tie=SAGE,tone=(5,4,3)),
 'electrum':dict(ns='matcha',metal=ELE,cloth=NIT,wood=NIT,wd=-1,rim=(3,1),tie=NIT,tone=(6,5,4)),
 'netherite':dict(ns='minecraft',metal=ADA,cloth=WINE,wood=ADA,tie=WINE,tone=(6,5,4)),
 'wooden':dict(ns='minecraft',metal=WOD,cloth=LEA,wood=LEA,wd=-1,tie=MOSS,tone=(6,5,4)),   # the forager's: hide and moss
}
BLK=(20,17,20)
class Pic:
    """Parts are sets of pixels in (d, s): d runs up the diagonal, s across it, s<0 the lit side."""
    def __init__(p,n=16,axis=None):p.n=n;p.ax=n-1 if axis is None else axis;p.im=Image.new('RGBA',(n,n))
    def part(p,inside,colour,rim,cells=None):
        on={(x,y) for y in range(p.n) for x in range(p.n) if inside(x-y,x+y-p.ax)}
        for x,y in on:
            out=lambda a,b:(a,b) not in on
            c=rim[1] if out(x+1,y) or out(x,y+1) else rim[0] if out(x-1,y) or out(x,y-1) else colour(x-y,x+y-p.ax)
            p.im.putpixel((x,y),tuple(c)+(255,))
def rims(s):
    a,b=s.get('rim',(1,0));m=s['metal'];return m[a],m[b]
def metal(s,lit=0,cut=None):
    """Across a blade: lit, middle, shaded."""
    m=s['metal'];t=s.get('tone',(7,5,4))
    return lambda d,q:m[t[0]] if q<lit else m[t[1]] if q==lit else m[t[2]]
# How each set's handle is made, from the butt; letters are explained at shaft().
GRIP={'copper': 'mmccccccccbbwwwwwwwwwwww',
 'iron': 'bbbwwccwwccwwccwwwwwwwww',
 'golden': 'mmmkkmkkmkkmkkkkkkkkkkkk',
 'diamond': 'mmrrrrrrwwwwwwwwwwwwwwww',
 'steel': 'mmmccccccccccmmwwwwwwwww',
 'hepatizon': 'mmccccrrccccwwwwwwwwwwww',
 'shakudo': 'mmxxxxxxxxxxxxwwwwwwwwww',
 'electrum': 'mmmccccccmmcccccccccccccc',
 'netherite': 'mmmcccccwwwwwwwwwwwwwwww',
 'wooden': 'wwccccccwwwwwwwwwwwwwwww'}
# Ornaments, in a tool's own pixels: row: (first column, pixels). Digits are the tie's cloth, letters the set's ink. Every kind of tool and
# weapon has its own in every set and none is used twice (Clay, 2026-12-31); most swords have their guard instead. 'm' holds rows repeated across the handle.
def ring(a,b,c):return {'m':{9:(7,a+a+c),10:(7,b+b+c),11:(7,c+c)}}
INK={
'copper':dict(v=VER[5],V=VER[3],o=VER[1],p=COT[6],q=COT[3]),
'iron':dict(p=BONE[7],P=BONE[5],q=BONE[3],o=LEA[0],d=OCH[5],a=IRON[7],b=IRON[3]),
'golden':dict(r=GLD[1],L=GLD[7],g=GLD[5],h=GLD[4],k=GLD[2]),
'diamond':dict(w=SNOW[6],g=SNOW[4],s=SNOW[1],x=SLA[1],d=DIA[7],D=DIA[5],E=DIA[1],r=ROPE[5],R=ROPE[2],a=SLA[5],b=SLA[3],o=SLA[0]),
'steel':dict(p=STEEL[7],P=STEEL[5],q=STEEL[4],o=STEEL[0]),
'hepatizon':dict(t=TRQ[5],T=TRQ[3],u=TRQ[1],p=COT[6],q=COT[3],x=LEA[0],b=BRZ[5],B=BRZ[1]),
'shakudo':dict(m=SHK[6],M=SHK[4],n=SHK[2],o=SHK[0]),
'electrum':dict(E=ELE[7],e=ELE[5],f=ELE[4],r=ELE[1],n=NIT[1]),
'netherite':dict(m=ADA[7],M=ADA[5],n=ADA[3],o=ADA[0]),
'wooden':dict(r=ROPE[6],R=ROPE[3],o=LEA[0],c=BRICK[5],C=BRICK[3],p=COT[6],q=COT[3],n=WOD[6],N=WOD[3]),
}
ORN={
'copper':{'axe':{7:(6,'oo'),8:(6,'ovVo'),9:(6,'ovvVo'),10:(7,'oVVo'),11:(8,'oo'),12:(9,'52'),13:(9,'552'),14:(9,'52'),15:(8,'p2')},   # collar and sash
 'mattock':{10:(8,'51'),11:(8,'551'),12:(8,'5451'),13:(8,'51.51'),14:(8,'p..pq')},           # a forked ribbon with cream tips
 'dolabra':{10:(8,'v'),11:(8,'o'),12:(8,'vo'),13:(8,'vVo'),14:(8,'Voo')},                    # a green copper drop
 'pickaxe':{12:(5,'51'),13:(5,'5541'),14:(6,'5541'),15:(8,'pq')},                       # a sash end at the butt
 'shovel':{'m':{10:(8,'551'),11:(8,'5.51'),12:(9,'441')},9:(7,'p')},                    # a bow
 'hoe':{'m':{8:(8,'vV'),10:(6,'vV')}},                                                       # two green copper bands
 'spear':{10:(8,'5541'),11:(8,'55554'),12:(8,'41.554'),13:(12,'pq')}},                   # a streamer

'iron':{'axe':{9:(9,'do'),10:(8,'dPPo'),11:(8,'oppPo'),12:(9,'oppo'),13:(10,'pPo'),14:(9,'opqo'),15:(9,'oo')},                       # a tusk
 'mattock':{10:(8,'440'),11:(8,'4.40'),12:(7,'4.4.4'),13:(7,'p.4.4'),14:(9,'p.4'),15:(11,'p')}, # strips tipped with bone
 'dolabra':{10:(8,'ab'),11:(8,'aab'),12:(8,'aaab'),13:(9,'aab'),14:(9,'aab'),15:(10,'oo')},  # a grey wolf's tail
 'pickaxe':{10:(8,'650'),11:(7,'66540'),12:(7,'640650'),13:(7,'540.640'),14:(7,'00..00')},# ochre cloth ends
 'shovel':{'m':{9:(7,'pq'),11:(5,'pq')}},                                               # two bone bands
 'spear':{10:(8,'dddd'),11:(8,'po.po'),12:(8,'po.po'),13:(8,'oqooqo'),14:(9,'o..o')},   # two claws on a cord
 'hoe':{10:(8,'d'),11:(8,'od'),12:(8,'oppo'),13:(9,'pPo'),14:(9,'oPo'),15:(10,'o')}},   # one fang
'golden':{'axe':{9:(9,'k'),10:(8,'k.k'),11:(8,'k.k'),12:(7,'Lgr.k'),13:(7,'rhr.k'),14:(10,'Lgr'),15:(10,'rhr')},                          # gold drops on two cords
 'spear':{6:(4,'r'),7:(5,'hrrr'),8:(5,'rLgr'),9:(5,'rLkhr'),10:(5,'rghhr'),11:(6,'rrrh'),12:(10,'r')},                           # a sun
 'pickaxe':{'m':{7:(9,'gr'),8:(8,'Lgr'),9:(7,'ghr'),10:(6,'hr'),11:(5,'gr')}},               # a flared gold socket
 'shovel':{10:(8,'552'),11:(8,'5542'),12:(8,'5542'),13:(8,'gghr'),14:(8,'r.r')},        # white linen with a gold hem
 'hoe':{11:(7,'rr'),12:(6,'rggr'),13:(5,'rg..hr'),14:(6,'rhhr'),15:(7,'rr')}},          # a gold hoop
'diamond':{'axe':{10:(8,'664'),11:(8,'6641'),12:(9,'664'),13:(9,'6641'),14:(10,'641'),15:(10,'xx')},                                     # an ermine tail
 'mattock':{10:(8,'r'),11:(8,'dDE'),12:(9,'r'),13:(8,'dDE'),14:(9,'r'),15:(9,'dE')},             # crystal beads on a cord
 'dolabra':{10:(8,'rR'),11:(8,'rrR'),12:(8,'R.rR'),13:(8,'r..R'),14:(8,'R')},                # a knotted rope
 'pickaxe':{10:(5,'rrR'),11:(4,'rrR'),12:(3,'dDE'),13:(2,'dDDE'),14:(1,'dDDE'),15:(1,'DEE')},         # a rough crystal for a pommel
 'shovel':{10:(8,'ab'),11:(8,'aab'),12:(8,'aaab'),13:(8,'wwgws'),14:(8,'g.gs')},          # slate cloth with a fur hem
 'spear':{9:(9,'wgs'),10:(8,'wwwgs'),11:(7,'wwgwgs'),12:(7,'wgs.gs'),13:(7,'gs'),14:(7,'s')},         # a shaggy ruff
 'hoe':{11:(7,'r'),12:(7,'Rr'),13:(8,'dE'),14:(8,'DE'),15:(8,'E')}},                    # a shard on a cord
'steel':{'axe':{10:(8,'5551'),11:(7,'55p51'),12:(7,'5ppP1'),13:(7,'55P51'),14:(7,'51.51'),15:(7,'1...1')},                              # a banner
 'mattock':{10:(8,'551'),11:(9,'pP1'),12:(10,'551'),13:(11,'pP1'),14:(12,'51')},             # a striped ribbon
 'dolabra':{10:(8,'51'),11:(7,'oppo'),12:(6,'op.opo'),13:(6,'oP.oPo'),14:(7,'oPPo'),15:(8,'oo')},            # a steel ring
 'pickaxe':{10:(8,'51'),11:(7,'5551'),12:(7,'5pp41'),13:(7,'5541'),14:(7,'51')},        # a pennant
 'shovel':{12:(5,'5'),13:(5,'551'),14:(4,'5415541'),15:(5,'41.141')},                   # ribbon ends at the butt
 'hoe':{7:(8,'pPo'),8:(7,'pPo'),9:(6,'pPo'),10:(5,'Pqo')},                                   # a steel sleeve
 'spear':{'m':{9:(9,'PPo'),10:(9,'opo'),11:(10,'o')}}},                                       # the lugs of a boar spear

'hepatizon':{'axe':{9:(9,'u'),10:(8,'tu'),11:(8,'5p2'),12:(8,'55p2'),13:(9,'55p2'),14:(10,'ppxq'),15:(12,'x')},                         # a feather
 'mattock':{10:(8,'5'),11:(8,'BBB'),12:(7,'BbtbB'),13:(7,'BbTbB'),14:(8,'BBB')},             # turquoise set in bronze
 'dolabra':{10:(8,'pq'),11:(8,'ppq'),12:(8,'5p5'),13:(8,'ppq'),14:(8,'p.q')},                # a cream strip with a red band
 'pickaxe':{8:(7,'tTu'),9:(6,'tTu'),10:(5,'tTu'),11:(8,'5'),12:(8,'pq'),13:(8,'52')},        # a turquoise sleeve
 'spear':{10:(8,'552q'),11:(8,'52pq'),12:(8,'52.pq'),13:(8,'2..pq'),14:(12,'q')},           # two strips of cloth
 'shovel':{10:(8,'tu'),11:(9,'pq'),12:(9,'52'),13:(9,'tu'),14:(9,'pq'),15:(9,'x')},     # a string of beads
 'hoe':{10:(8,'pq'),11:(8,'552'),12:(8,'5452'),13:(8,'5452'),14:(8,'4.42')}},           # a red tassel
'shakudo':{'axe':{9:(9,'2'),10:(8,'541'),11:(8,'25541'),12:(9,'125554'),13:(11,'11245'),14:(14,'41')},                                  # a scarf
 'mattock':{10:(8,'5'),11:(8,'mMo'),12:(7,'mMMno'),13:(7,'MMnno'),14:(8,'oMo')},             # a round bell
 'dolabra':{10:(8,'51'),11:(8,'oMo'),12:(8,'mMo'),13:(8,'mMo'),14:(9,'mo'),15:(9,'o')},   # a small throwing knife
 'pickaxe':{10:(8,'551'),11:(7,'54151'),12:(7,'41.541'),13:(7,'1..41')},                # a knot
 'shovel':{10:(8,'m'),11:(8,'m1'),12:(8,'1551'),13:(8,'5mm1'),14:(8,'5541'),15:(8,'111')},   # a charm in a cloth pouch
 'spear':{10:(8,'MM'),11:(8,'MmMn'),12:(8,'MnMMn'),13:(8,'n.Mn'),14:(8,'o..n')},          # dark horsehair
 'sword':{14:(3,'54'),15:(4,'554')},                                                        # a sword knot
 'hoe':{11:(6,'541'),12:(6,'5.41'),13:(6,'5.41'),14:(7,'541'),15:(7,'5.4')}},                            # a loop of cord
'electrum':{'axe':{9:(9,'eE'),10:(8,'e..e'),11:(8,'f..e'),12:(9,'f.f'),13:(10,'E'),14:(9,'552'),15:(9,'4.2')},                             # prayer beads
 'mattock':{10:(8,'5551'),11:(8,'5E51'),12:(8,'5eE1'),13:(8,'5551'),14:(9,'541'),15:(10,'1')}, # a pointed banner with a moon
 'dolabra':{10:(8,'4'),11:(9,'Er'),12:(8,'EEer'),13:(9,'er')},                               # a star
 'spear':{9:(9,'rrr'),10:(8,'rEer'),11:(8,'Eer'),12:(8,'Eer'),13:(8,'rEeerr'),14:(9,'reeer'),15:(10,'rrr')},                    # a crescent moon
 'pickaxe':{10:(8,'552'),11:(8,'5542'),12:(9,'542'),13:(9,'Eef'),14:(9,'r.r')},         # a sash with a pale hem
 'shovel':{'m':{9:(7,'nnr'),10:(7,'Eer'),11:(7,'rr')}},                                 # a ring with a dark eye
 'hoe':{12:(5,'er'),13:(5,'Eef'),14:(5,'5452'),15:(5,'4.42')}},                         # a tassel at the butt
'netherite':{'axe':{10:(8,'551'),11:(7,'55541'),12:(7,'545541'),13:(7,'4.5441'),14:(7,'1.41'),15:(9,'1')},                              # a torn cloak
 'mattock':{10:(8,'m'),11:(9,'o'),12:(9,'m'),13:(8,'omMo'),14:(8,'oMno'),15:(9,'oo')},       # an iron weight
 'dolabra':{10:(8,'51'),11:(8,'541'),12:(9,'541'),13:(9,'541'),14:(8,'541')},                # a long rag
 'pickaxe':{8:(7,'Mmn'),9:(6,'MMn'),10:(5,'Mmn'),11:(7,'52'),12:(7,'541'),13:(8,'51')},      # riveted iron straps, a scrap of cloth
 'spear':{10:(8,'551'),11:(8,'54.5'),12:(8,'41.54'),13:(8,'5..41'),14:(8,'1..5')},           # two tatters
 'shovel':{10:(8,'mo'),11:(9,'mo'),12:(8,'mo'),13:(9,'mo'),14:(8,'mMo'),15:(8,'ooo')},  # a chain
 'hoe':{12:(6,'o'),13:(5,'mMo'),14:(6,'mMo'),15:(6,'omo')}},                            # a claw at the butt
'wooden':{'axe':{10:(8,'51'),11:(8,'652'),12:(8,'5652'),13:(9,'542'),14:(10,'2')},          # a leaf
 'pickaxe':{'m':{7:(8,'rR'),8:(7,'rR')},10:(8,'r'),11:(8,'rR'),12:(9,'R')},                   # rope lashing with a loose end
 'shovel':{'m':{8:(8,'52'),9:(7,'52')},10:(8,'541'),11:(8,'41')},                             # a collar of moss
 'hoe':{10:(8,'o'),11:(7,'cCCo'),12:(6,'cpCCCo'),13:(7,'qpqo'),14:(8,'pq'),15:(8,'qo')},       # a mushroom
 'spear':{10:(8,'52'),11:(8,'4.52'),12:(9,'52'),13:(8,'52'),14:(9,'4')}},                     # a trailing vine
}
def wear(p,s,k,t='axe',dx=0,dy=0):
    O=ORN[k][t];a=s['tie']
    def put(x,y,c):
        x+=dx;y+=dy
        if c!='.' and 0<=x<p.n and 0<=y<p.n:p.im.putpixel((x,y),tuple(a[int(c)] if c.isdigit() else INK[k][c])+(255,))
    for y,(x,l) in O.get('m',{}).items():
        for i,c in enumerate(l):put(x+i,y,c);put(16-y,16-x-i,c)
    for y,v in O.items():
        if y!='m':
            for i,c in enumerate(v[1]):put(v[0]+i,y,c)
WRAP={('copper','hoe'):'mmcccccc'+'w'*16,('copper','mattock'):'mmwwwwcccccccc'+'w'*10,('iron','dolabra'):'bbwwwwwwcccc'+'w'*12,
 ('steel','hoe'):'mmcccccccc'+'w'*16,('steel','spear'):'mmcccccccc'+'w'*16,('golden','spear'):'mmmkkkkkkkkmm'+'k'*16}    # one plain wrap instead (Clay, 2026-12-31)
def grip(k,t):
    """An axe has the set's full wrap, a pickaxe one in the middle, a shovel a short one at the end, a hoe two short ones."""
    if (k,t) in WRAP:return WRAP[k,t]
    g=GRIP[k];w=g[-1] if k!='electrum' else 'w';c=g[2:]
    return {'axe':g,'pickaxe':g[:2]+w*3+c[1:9]+w*12,'shovel':g[:2]+c[:5]+w*18,'hoe':g[:2]+c[:3]+w*4+c[2:6]+w*12,'dolabra':g[:2]+w*2+c[:4]+w*16,'mattock':g[:2]+c[:2]+w*2+c[:2]+w*2+c[:2]+w*14}[t]
def shaft(p,s,lo,grip,top=99):
    """The handle from the butt. m metal, c cloth, b its band, w wood, k black, r rope (on hepatizon the red band), x a crossed wrap."""
    M=s['metal'];C=s['cloth'];wd=s.get('wd',0)
    for y in range(p.n):
        for x in range(p.n):
            d,q=x-y,x+y-p.ax
            if abs(q)<=1 and lo<=d<min(lo+len(grip),top):
                k=grip[d-lo];z=(d-lo)//2
                m,mid={'m':(M,5 if M is SHK else 6),'c':(C,5 if z%2 else 4),'b':(BONE if M is IRON else COT,6),'w':(s['wood'],(4 if z%3 else 3)+wd),'k':(SOOT,3),
                 'r':(BRICK,4) if M is BRZ else (C,6 if z%2 else 3),'x':(C,6) if z%2 else (SHK,2)}[k]
                p.im.putpixel((x,y),m[mid if q==0 else 2 if q<0 else 1]+(255,))
def tip(top,wide):return lambda d,q:abs(q)<=wide and d+abs(q)<=top
def sword(k):
    s=SETS[k];p=Pic();m=s['metal'];r=rims(s);c=s['cloth'];t=s.get('tone',(7,5,4))
    blade,col=tip(15,2),metal(s)
    guard,gc=(lambda d,q:abs(q)<=6 and -4<=d<=-2),lambda d,q:m[t[1]]
    g=lambda f,co=None:(f,co or (lambda d,q:m[t[0]-1 if q<0 else t[1]]))
    if k=='steel':                                          # long and straight, plain straight arms
        guard,gc=g(lambda d,q:abs(q)<=6 and -4<=d<=-2)
    elif k=='copper':                                       # Greek: waisted, widest near the point
        blade=lambda d,q:abs(q)<=(3 if 1<=d<=10 else 2) and d+abs(q)<=14
        guard,gc=g(lambda d,q:abs(q)<=4 and -4<=d<=-2,lambda d,q:VER[5 if q<0 else 4])
    elif k=='iron':                                         # a curved caravan blade between two horn tips
        bend=lambda d:0 if d<0 else 1 if d<9 else 0
        blade=lambda d,q:-2<=q-bend(d)<=2 and d+abs(q)<=14
        col=lambda d,q:metal(s)(d,q-bend(d-2))
        guard,gc=g(lambda d,q:abs(q)<=6 and -4<=d<=-2,lambda d,q:BONE[6 if abs(q)>2 else 4])
    elif k=='golden':                                       # broad and bright, its point snapped off
        blade=lambda d,q:abs(q)<=3 and d+(q if q>0 else 0)<=(11 if q<1 else 12)
        col=lambda d,q:m[7 if q<-1 else 6 if q<0 else 5 if q==0 else 4]
        guard,gc=g(lambda d,q:abs(q)<=5 and -4<=d<=-2)
    elif k=='diamond':                                      # one crystal: a lit face and a shaded one
        blade=lambda d,q:abs(q)<=3 and d+abs(q)<=15
        col=lambda d,q:m[7 if q<-1 else 6 if q<0 else 5 if q==0 else 4]
        guard,gc=g(lambda d,q:abs(q)<=4 and -5<=d<=-2,lambda d,q:SNOW[5 if q<1 else 3])
    elif k=='hepatizon':                                    # a bronze leaf with a rib
        blade=lambda d,q:abs(q)<=(3 if -3<d<=8 else 2) and d+abs(q)<=14
        col=lambda d,q:m[6 if q<0 else 7 if q==0 else 4]
        guard,gc=g(lambda d,q:abs(q)<=5 and -4<=d<=-2,lambda d,q:TRQ[5] if abs(q)<=1 else m[5])
    elif k=='shakudo':                                      # a long single edge, the pale side towards the foe
        bend=lambda d:-1 if -2<=d<10 else 0
        blade=lambda d,q:-2<=q-bend(d)<=1 and d+abs(q)<=15
        col=lambda d,q:m[6 if q-bend(d-2)<=-1 else 3]
        guard,gc=g(lambda d,q:abs(q)<=3 and -4<=d<=-2,lambda d,q:m[5])
    elif k=='electrum':                                     # moth wings for a guard
        guard,gc=g(lambda d,q:abs(q)<=6 and -5+(abs(q)>5)<=d<=(-2 if abs(q)<3 else 0) ,lambda d,q:NIT[3] if abs(q)==4 and d in(-3,-2) else m[6 if q<0 else 5])
    elif k=='wooden':                                       # a practice sword, its guard bound with rope
        blade=lambda d,q:abs(q)<=2 and d+abs(q)<=13
        guard,gc=g(lambda d,q:abs(q)<=4 and -4<=d<=-2,lambda d,q:ROPE[5 if q%2 else 3])
    elif k=='netherite':                                    # broad and black, a dark channel, hooks for a guard
        blade=lambda d,q:abs(q)<=3 and d+abs(q)<=15
        col=lambda d,q:m[7 if q==-2 else 5 if q==-1 else 2 if q==0 else 4]
        guard,gc=g(lambda d,q:abs(q)<=6 and -4<=d<=-2+(abs(q)>4)*2,lambda d,q:m[6 if q<0 else 5])
    up=lambda f:lambda d,q:f(d+2,q)                          # the guard sits two steps below the middle
    p.part(lambda d,q:d>=-5 and blade(d,q),up(col),r)
    if k=='shakudo':
        for y in range(16):
            for x in range(16):
                d,q=x-y,x+y-15
                if d>=-3 and blade(d,q) and not blade(d-1,q-1):p.im.putpixel((x,y),m[7]+(255,))
    shaft(p,s,-15,GRIP[k][:3]+GRIP[k][3:].replace('w','c'),-5)
    p.part(up(guard),up(gc),(BONE[1],BONE[0]) if k=='iron' else (SNOW[1],SNOW[0]) if k=='diamond' else (VER[1],VER[0]) if k=='copper' else (ROPE[1],ROPE[0]) if k=='wooden' else r)
    if k=='shakudo':wear(p,s,k,'sword')
    return p.im
def spear(k,n=16):
    s=SETS[k];p=Pic(n);m=s['metal'];T=n-1;t=s.get('tone',(7,5,4));L=10 if n==16 else 14
    G=grip(k,'spear') if (k,'spear') in WRAP else GRIP[k];g=G+G[-1]*40
    if n==32:g=g[:14]+g[-1]*10+G[3:15].replace('w','c' if k not in('golden','shakudo') else 'w')+g[-1]*40
    shaft(p,s,-T,g,T-L+1)
    b=T-L;W=lambda d:2
    if k in('copper','hepatizon','diamond'):W=lambda d:3 if b+2<=d<=T-4 else 2
    col=metal(s)
    if k=='diamond':col=lambda d,q:m[7 if q<0 else 5 if q==0 else 4]
    if k=='netherite':col=lambda d,q:m[7 if q<0 else 3 if q==0 else 4]
    if k=='shakudo':col=lambda d,q:m[7 if q<0 else 3]
    p.part(lambda d,q:d>=b and abs(q)<=W(d) and d+abs(q)<=T,col,rims(s))
    if k in('shakudo','electrum'):                          # a crossbar
        p.part(lambda d,q:abs(q)<=4 and b<=d<=b+2,lambda d,q:m[t[0] if q<0 else t[1]],rims(s))
    a=s['tie'];p.part(lambda d,q:abs(q)<=2 and b-3<=d<=b,lambda d,q:a[5 if q<1 else 4],(a[2],a[1]))
    wear(p,s,k,'spear',*((2,-3) if n==16 else (15,0)))
    return p.im if n==16 else p.im.transpose(Image.FLIP_LEFT_RIGHT)
# heads: 'y' 'z' 'x' the wood's dark, light, darkest
HEAD={'dolabra':"""
........21......
.......2761.....
......27651.....
.....2765541x...
....27655541z...
....275411441...
....211.yz1241..
........zx.141..
...........151..
...........161..
...........171..
............1...""",
'mattock':"""
................
.....2222.......
....2776541.....
.....11655541x..
.......1465541..
.........125541.
.........yz1551.
.........zx.141.
............11..""",
'axe':"""
........21......
.......2761.....
......27651.....
.....2765541....
....27655441yx..
....27541145zx..
....211.yz1541..
........zx1441..
...........11...""",
'pickaxe':"""
................
................
......2222......
.....27665421x..
......1111454z..
..........1241..
.........yz1241.
.........zx.141.
............151.
............161.
............171.
.............1..""",
'hoe':"""
................
................
.......2222.....
......2766541x..
.......111454z..
..........1241..
.........yz141..
.........zx.1..."""}
def tool(k,t):
    s=SETS[k];p=Pic(16,16);m=s['metal'];w=s['wood'];wd=s.get('wd',0);T=s.get('tone',(7,5,4))
    shaft(p,s,-14,grip(k,t),4 if t=='shovel' else 9 if t not in('axe','dolabra') else 5)
    if min(ORN[k][t],key=lambda y:99 if y=='m' else y) in(9,10):
        a=s['tie'];p.part(lambda d,q:abs(q)<=1 and -3<=d<=0,lambda d,q:a[5 if (d//2)%2 else 4],(a[2],a[1]))
    wear(p,s,k,t)
    if t=='shovel':
        col=metal(s)
        p.part(lambda d,q:3<=d<=11 and abs(q)<=3 and d+abs(q)<=13,col,rims(s));return p.im
    ink={'y':w[1+max(wd,0)],'z':w[4+wd],'x':w[0]}
    dim={'7':T[0],'6':max(T[0]-1,T[1]),'5':T[1],'4':T[2],'2':s.get('rim',(1,0))[0],'1':s.get('rim',(1,0))[1]}
    for y,l in enumerate(HEAD[t].split('\n')[1:]):
        for x,c in enumerate(l):
            if c!='.':p.im.putpixel((x,y),tuple(ink[c] if c in ink else m[dim[c]])+(255,))
    if k=='shakudo' and t=='axe':
        for x,y in((7,1),(6,2),(5,3),(4,4),(4,5)):p.im.putpixel((x,y),m[7]+(255,))
    return p.im
def draw(k,t):return sword(k) if t=='sword' else spear(k,32) if t=='spear_in_hand' else spear(k) if t=='spear' else tool(k,t)
RUST={'':0,'_exposed':.3,'_weathered':.65,'_oxidized':.95}
def rust(im,t):
    """Copper turns green as it wears, a pixel at a time and more of it each stage, as the armor's edges have."""
    if t:
        to=dict(zip(SETS['copper']['metal'],VER));im=im.copy()
        for y in range(16):
            for x in range(16):
                q=im.getpixel((x,y))
                if q[3] and q[:3] in to and (x*7+y*11+(x//2)*(y//2)*5)%20<t*20:im.putpixel((x,y),to[q[:3]]+(255,))
    return im
TOOLS=('sword','axe','pickaxe','shovel','hoe','spear')
BOTH=('dolabra','mattock')                                 # Matcha's two-in-one tools; there is no gold one
def dump(p,o):
    os.makedirs(os.path.dirname(p),exist_ok=True);open(p,'w').write(json.dumps(o)+'\n')
def main(D,out=None):
    from PIL import ImageDraw
    sheet=Image.new('RGB',(9*110+10,len(SETS)*110+10),(120,120,125))
    for r,(k,s) in enumerate(SETS.items()):
        for c,t in enumerate(TOOLS+('spear_in_hand',)+(() if k in('golden','wooden') else BOTH)):
            ns='matcha' if t in BOTH else s['ns'];im=draw(k,t);n=('adamant' if t in BOTH and k=='netherite' else k)+'_'+t;p=f'worn/{ns}/{n}'
            f=f'{D}/textures/item/{p}.png';os.makedirs(os.path.dirname(f),exist_ok=True);im.save(f)
            if k=='copper' and 'spear' not in t:           # the wear at which it turns is Matcha's
                for r_,q in list(RUST.items())[1:]:
                    rust(im,q).save(f[:-4]+r_+'.png');dump(f'{D}/models/item/{p}{r_}.json',{'parent':'minecraft:item/handheld','textures':{'layer0':f'elysium_armor:item/{p}{r_}'}})
            dump(f'{D}/models/item/{p}.json',{'parent':'minecraft:item/'+('generated' if t=='spear' else 'spear_in_hand' if t=='spear_in_hand' else 'handheld'),'textures':{'layer0':f'elysium_armor:item/{p}'}})
            m=lambda q:{'type':'minecraft:model','model':f'elysium_armor:item/worn/{ns}/{q}'}
            if t=='spear':dump(f'{D}/items/{p}.json',{'model':{'type':'minecraft:select','property':'minecraft:display_context','cases':[{'when':['gui','ground','fixed','on_shelf'],'model':m(n)}],'fallback':m(n+'_in_hand')},'swap_animation_scale':1.95})
            elif k=='copper' and t!='spear_in_hand':
                b=m(n)
                for lo,hi,r_ in((263,999,'_oxidized'),(177,262,'_weathered'),(88,176,'_exposed')):
                    b={'type':'minecraft:condition','property':'minecraft:component','predicate':'minecraft:damage','value':{'damage':{'min':lo,'max':hi}},'on_true':m(n+r_),'on_false':b}
                dump(f'{D}/items/{p}.json',{'model':b})
            elif t!='spear_in_hand':dump(f'{D}/items/{p}.json',{'model':m(n)})
            z=96//im.width;b=im.resize((96,96),0);sheet.paste(b,(c*110+10,r*110+10),b)
    if out:sheet.save(out)
if __name__=='__main__':main(*sys.argv[1:])
