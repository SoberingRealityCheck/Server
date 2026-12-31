"""python3 weapons.py <assets/elysium_armor> [sheet.png]: swords, tools and spears in the metal and cloth of each armor set.
Rules: every kind of tool has one outline, the game's own, so it is known at a glance; a metal shows in its colours, grip and binding.
A blade runs light to dark across its width with no dots; each part has its own dark rim, darkest at the lower right; the handle and what
hangs from it (DECO) are the set's alone. Digits are the set's metal, 0 dark to 7 light, the ramp its armor uses. Written to items/worn/, which replaces an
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
# metal, cloth of the grip, wood, band at the end of the grip, binding under a spear's head
SETS={
 'copper':dict(ns='minecraft',metal=COP,cloth=AEG,wood=LEA,band=(COT,5),tie=AEG),
 'iron':dict(ns='minecraft',metal=IRON,cloth=OCH,wood=LEA,tie=OCH),
 'golden':dict(ns='minecraft',metal=GLD,cloth=BONE,wood=SOOT,rim=(3,1),tie=BONE),
 'diamond':dict(ns='minecraft',metal=DIA,cloth=ROPE,wood=LEA,tie=SNOW),
 'steel':dict(ns='matcha',metal=STEEL,cloth=IND,wood=LEA,tie=IND),
 'hepatizon':dict(ns='matcha',metal=BRZ,rim=(2,1),cloth=COT,wood=LEA,band=(BRICK,4),tie=BRICK),
 'shakudo':dict(ns='matcha',metal=SHK,cloth=SAGE,wood=SHK,rim=(3,0),tie=SAGE,tone=(5,4,3)),
 'electrum':dict(ns='matcha',metal=ELE,cloth=NIT,wood=NIT,wd=-1,rim=(3,1),tie=NIT,tone=(6,5,4)),
 'netherite':dict(ns='minecraft',metal=ADA,cloth=WINE,wood=ADA,tie=WINE,tone=(6,5,4)),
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
# What hangs from each set's pieces and how its handle is made: the part that is the set's alone (Clay, 2026-12-31).
# Digits are the tie's cloth; letters are in the set's ink. Lines: right of the binding, left of it, at a sword's pommel, line to draw out on a long spear.
G=lambda t:[l for l in t.split('\n')[1:]]
DECO={
'copper':dict(grip='mmccccccccbbwwwwwwwwwwww',ink={'p':COT[6],'q':COT[3]},right=G("""
..54..
.552..
.5542.
..552.
..pqp.
..p.q."""),left=G("""
.55.
5..2
4.52
.42."""),sword=G("""
.......
554....
.25pq.."""),long=2),                                            # a sash tied in a bow, with a cream hem
'iron':dict(grip='bbbwwccwwccwwccwwwwwwwww',ink={'p':BONE[6],'q':BONE[3],'c':OCH[1]},right=G("""
.ccc..
.c.c..
.pqc..
.pq.pq
..p.pq
.....p"""),left=[],sword=G("""
.......
cppq...
..cpq.."""),long=0),                                            # two fangs on cords, strips of hide
'golden':dict(grip='mmmkkmkkmkkmkkkkkkkkkkkk',ink={'g':GLD[6],'o':GLD[2],'h':GLD[4],'k':GLD[3]},right=G("""
..o...
..h...
.ggh..
gkkho.
gkkho.
.hoo.."""),left=[],sword=G("""
.......
.......
......."""),long=0),                                            # a sun disc on a chain, rings of gold down a black handle
'diamond':dict(grip='mmrrrrrrwwwwwwwwwwwwwwww',ink={'f':SNOW[6],'g':SNOW[4],'s':SNOW[2],'r':ROPE[4],'d':DIA[6],'D':DIA[3],'e':DIA[1]},right=G("""
..ffg.
.ffggs
.gfgs.
..r...
..dD..
..De.."""),left=G("""
.ff.
fffg
.fgg"""),sword=G("""
.fg....
ffgs...
.gs...."""),long=3),                                            # a collar of white fur, a shard on a rope, rope round the handle
'steel':dict(grip='mmmccccccccccmmwwwwwwwww',ink={'p':STEEL[7],'q':STEEL[5]},right=G("""
.55552
.55p52
.5pqp2
.55q52
.52.52
.2...2"""),left=[],sword=G("""
.......
55p52..
.5q5.2."""),long=3),                                            # a knight's pennon with a silver cross
'hepatizon':dict(grip='mmccccrrccccwwwwwwwwwwww',ink={'t':TRQ[5],'u':TRQ[3],'p':COT[6],'q':COT[3],'x':LEA[1]},right=G("""
.ttu..
.54u..
.54.54
.54.54
.pq.pq
..x.px"""),left=[],sword=G("""
.......
t554pq.
.u54pq."""),long=2),                                            # two feathers under turquoise beads
'shakudo':dict(grip='mmxxxxxxxxxxxxwwwwwwwwww',ink={},right=G("""
.5.....
.55....
.25554..5
...255554
.....224."""),left=[],sword=G("""
........
554...5.
.255554."""),long=0),                                           # a scarf blown out behind, a sword wrap all the way up
'electrum':dict(grip='mmmccccccmmcccccccccccccc',ink={'e':ELE[6],'f':ELE[4],'g':ELE[2],'n':NIT[2],'c':NIT[5]},right=G("""
..c...
e.c.e.
eenef.
fenfg.
.fnf..
.g.g.."""),left=[],sword=G("""
...e.e.
cceenf.
...f.g."""),long=0),                                            # a moth on a thread
'netherite':dict(grip='mmmcccccwwwwwwwwwwwwwwww',ink={'m':ADA[6],'n':ADA[2],'o':ADA[4]},right=G("""
..m...
..o...
..m...
.mmo..
.mon..
.onn.."""),left=G("""
..55
.552
.52.
52..
.2.."""),sword=G("""
.......
mnmn...
...mno."""),long=1),                                            # a small iron ball on a chain, a torn rag
}
def hang(p,s,k,x,y,where='right',long=0):
    """Behind whatever is already drawn, so it never breaks the outline of the head or the handle."""
    D=DECO[k];a=s['tie'];g=list(D[where])
    if long:g[D['long']:D['long']+1]=[g[D['long']]]*(1+long)
    for j,l in enumerate(g):
        for i,c in enumerate(l):
            if c!='.' and 0<=x+i<p.n and 0<=y+j<p.n and not p.im.getpixel((x+i,y+j))[3]:p.im.putpixel((x+i,y+j),tuple(a[int(c)] if c.isdigit() else D['ink'][c])+(255,))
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
    shaft(p,s,-15,DECO[k]['grip'][:3]+DECO[k]['grip'][3:].replace('w','c'),-5)
    p.part(up(guard),up(gc),(BONE[1],BONE[0]) if k=='iron' else (SNOW[1],SNOW[0]) if k=='diamond' else (VER[1],VER[0]) if k=='copper' else r)
    hang(p,s,k,3,13,'sword')
    return p.im
def spear(k,n=16):
    s=SETS[k];p=Pic(n);m=s['metal'];T=n-1;t=s.get('tone',(7,5,4));L=10 if n==16 else 14
    g=DECO[k]['grip'];g+=g[-1]*40
    if n==32:g=g[:14]+g[-1]*10+DECO[k]['grip'][3:15].replace('w','c' if k not in('golden','shakudo') else 'w')+g[-1]*40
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
    hang(p,s,k,*((9,8) if n==16 else (22,10,'right',2)))
    if n==16:hang(p,s,k,6,4,'left')
    else:hang(p,s,k,19,6,'left')
    return p.im if n==16 else p.im.transpose(Image.FLIP_LEFT_RIGHT)
# heads: 'y' 'z' 'x' the wood's dark, light, darkest
HEAD={'axe':"""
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
    shaft(p,s,-14,DECO[k]['grip'],4 if t=='shovel' else 9 if t!='axe' else 5)
    a=s['tie'];p.part(lambda d,q:abs(q)<=1 and -3<=d<=0,lambda d,q:a[5 if (d//2)%2 else 4],(a[2],a[1]));hang(p,s,k,7,9);hang(p,s,k,3,7,'left')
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
def dump(p,o):
    os.makedirs(os.path.dirname(p),exist_ok=True);open(p,'w').write(json.dumps(o)+'\n')
def main(D,out=None):
    from PIL import ImageDraw
    sheet=Image.new('RGB',(7*110+10,len(SETS)*110+10),(120,120,125))
    for r,(k,s) in enumerate(SETS.items()):
        ns=s['ns']
        for c,t in enumerate(TOOLS+('spear_in_hand',)):
            im=draw(k,t);n=f'{k}_{t}';p=f'worn/{ns}/{n}'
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
