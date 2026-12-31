"""python3 more.py <assets/elysium_armor> <assets folder of Matcha's resource pack, unpacked> <Minecraft client jar>: the weapons and tools that belong to no
full set. Claymores, shears and the two holy swords are drawn like weapons.py's; bows, the mace and the odd tools keep Matcha's own shape,
recoloured in the armor's ramps with cloth of their own. Not here: tridents and shields, which the game shows as solid models."""
import sys,os,re,json
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from weapons import *
SIL=R('2b2d45 454868 666a8e 8c93b0 b0bacb cfdbe4 e8f1f5 ffffff')
WRD=R('151419 232127 34333a 48484f 5f6067 7c7e85 a3a6ab d0d3d5')
BLUE=R('08123a 0f2160 17348c 1f4fc4 3f78e6 7ba6f5 b5cffb e4eeff')
RED=R('220404 430a0c 6b1512 8f2119 b03a26 cc5c3c e08a63 f3bf9c')
RST=R('1f1512 33201b 4a2e26 634035 7f5644 9a6f55 b48e72 d0b59b')
def rows(im,rs,ink,dx=0,dy=0):
    for y,(x,l) in rs.items():
        for i,c in enumerate(l):
            if c!='.' and 0<=x+i+dx<im.width and 0<=y+dy<im.height:im.putpixel((x+i+dx,y+dy),ink[c]+(255,))
    return im
def cl(ramp,**o):return {**{str(i):c for i,c in enumerate(ramp)},**o}
def two(p,s,lo,bands):
    """A grip: (ramp, tone) for each step up the diagonal."""
    for y in range(p.n):
        for x in range(p.n):
            d,q=x-y,x+y-p.ax
            if abs(q)<=1 and 0<=d-lo<len(bands):
                r,t=bands[d-lo];p.im.putpixel((x,y),r[t if q==0 else 2 if q<0 else 1]+(255,))
def claymore(k,n=16):
    """A slim blade, a wide thin guard and a grip for two hands. In the hand it is drawn on 24 pixels, half as long again as a sword."""
    s=SETS[k];m=s['metal'];c=s['cloth'];p=Pic(n);r=rims(s);T=n-1;lo,hi=(-2,1) if n==16 else (-2,2) if k=='steel' else (-3,2);g=-T+(9 if n==16 else 14)      # g: the guard
    ric=g+(2 if n==16 else 7)                                # cloth over the foot of the blade
    band=[(m,6)]*2+[(c,5),(c,5),(c,4),(c,4)]*4
    if k=='steel':
        p.part(lambda d,q:d>=g and lo<=q<=hi and d+abs(q)<=T,lambda d,q:c[5 if q<0 else 4 if q==0 else 3] if d<=ric else m[7 if q<0 else (5 if n>16 else 6) if q==0 else 4],r)
        two(p,s,-T,band[:g+T])
        a=5 if n==16 else 8                                  # arms that slope towards the point
        p.part(lambda d,q:abs(q)<=a and g-1+abs(q)//3<=d<=g+1+abs(q)//3,lambda d,q:m[6 if q<0 else 5],r);return p.im
    chip=lambda d,q:n>16 and (d,q) in((T-9,3),(T-10,3),(T-8,3),(2,-3),(3,-3),(4,-3))
    p.part(lambda d,q:d>=g and lo<=q<=hi and d+(q if q>0 else 0)*2<=T-2 and not chip(d,q),lambda d,q:c[5 if q<0 else 4 if q==0 else 3] if d<=ric else m[7 if q<0 else 2 if q==0 and d<T-8 else 4],r)
    two(p,s,-T,band[:g+T])
    a=5 if n==16 else 7
    p.part(lambda d,q:abs(q)<=a and g-1<=d<=g+1+(abs(q)>a-2)*(1 if n==16 else 3),lambda d,q:m[6 if q<0 else 5],r);return p.im
def shears(k):
    """Spring shears, closed: two blades side by side on one bent strap. The strap's wrap and what is tied to it are the set's."""
    s=SETS[k];m=s['metal'];p=Pic();a,b=rims(s);c=s['cloth']
    out=lambda d:5 if -10<=d<=-4 else 4 if -12<=d<=-2 else 3
    strap=lambda d,q:-14<=d<=1 and abs(q)<=out(d) and not(abs(q)<=1 and -10<=d<=-4)
    p.part(strap,lambda d,q:c[5 if q<0 else 4] if -9<=d<=-5 else m[6 if q<0 else 4],(a,b))
    p.part(lambda d,q:0<=d and abs(q)<=4 and d+abs(q)<=14,lambda d,q:m[1] if q==0 else m[7 if q<-1 else 6 if q<0 else 4],(a,b))
    o={'copper':({12:(9,'vV'),13:(9,'oV'),14:(10,'o')},cl(AEG,v=VER[5],V=VER[3],o=VER[1])),
     'iron':({12:(9,'po'),13:(9,'pPo'),14:(10,'o')},cl(OCH,p=BONE[7],P=BONE[5],o=LEA[0])),
     'steel':({12:(9,'541'),13:(10,'541'),14:(11,'41')},cl(IND)),
     'hepatizon':({12:(9,'52'),13:(9,'tu'),14:(9,'52')},cl(BRICK,t=TRQ[5],u=TRQ[2]))}[k]
    return rows(p.im,*o)
def silver():
    """A slim blade, a crescent for a guard, white linen."""
    m=SIL;p=Pic();p.part(lambda d,q:-5<=d and abs(q)<=2 and d+abs(q)<=15,lambda d,q:m[7 if q<0 else 6 if q==0 else 4],(m[2],m[1]))
    two(p,None,-15,[(m,6)]*3+[(SNOW,5),(SNOW,5),(SNOW,3),(SNOW,3)]*2)
    p.part(lambda d,q:abs(q)<=5 and -6+(abs(q)>3)<=d<=-4+(abs(q)>2)+(abs(q)>4),lambda d,q:BLUE[4] if abs(q)<=1 else m[6 if q<0 else 5],(m[2],m[1]))
    return p.im
def warding():
    """Dull iron with a line of blue script, blue cord and a paper charm."""
    m=WRD;p=Pic();p.part(lambda d,q:-5<=d and abs(q)<=3 and d+abs(q)<=15,lambda d,q:(BLUE[5] if d%4<2 else BLUE[2]) if q in(0,1) and 0<=d<=10 else m[6 if q<0 else 4],(m[1],m[0]))
    two(p,None,-15,[(m,6)]*3+[(BLUE,3),(BLUE,3),(BLUE,2),(BLUE,2)]*2)
    p.part(lambda d,q:abs(q)<=5 and -6<=d<=-4,lambda d,q:m[6 if q<0 else 5],(m[1],m[0]))
    return rows(p.im,{11:(8,'pq'),12:(8,'pbq'),13:(9,'pq')},cl(BLUE,p=COT[6],q=COT[3],b=BLUE[3]))
def lum(c):return c[0]*.3+c[1]*.59+c[2]*.11
def recolour(im,classes):
    """classes: (test on x, y, colour) -> ramp, low, high. The first that fits takes the pixel; tones keep their order."""
    im=im.convert('RGBA');px={(x,y):im.getpixel((x,y)) for y in range(im.height) for x in range(im.width) if im.getpixel((x,y))[3]}
    left=dict(px)
    for f,ramp,lo,hi in classes:
        mine={k:v for k,v in left.items() if f(*k,v)}
        if not mine:continue
        a,b=min(map(lum,mine.values())),max(map(lum,mine.values()))
        for k,v in mine.items():im.putpixel(k,ramp[lo+round((lum(v)-a)/max(b-a,1)*(hi-lo))]+(v[3],));del left[k]
    return im
warm=lambda c:c[0]-c[2]>24
any_=lambda x,y,c:True
def bow(im):
    string=lambda x,y,c:c[:3] in STR
    limb=lambda x,y,c:warm(c)
    return recolour(im,[(string,COT,3,6),(lambda x,y,c:warm(c) and 1<=abs(x-y)<=3 and x+y<13,OCH,1,5),
        (lambda x,y,c:warm(c) and abs(x-y) in(7,8) and min(x,y)<5,MOSS,1,6),(lambda x,y,c:warm(c) and max(x,y)>=14 and min(x,y)<5,BONE,1,6),(limb,LEA,0,6),(any_,STEEL,1,6)])
STR=[tuple(bytes.fromhex(h)) for h in('665a43','928160','b6a990')]
def compound(im):
    return recolour(im,[(lambda x,y,c:c[:3] in STR,COT,3,6),(lambda x,y,c:warm(c) and x+y<14 and 2<=abs(x-y)<=3,MOSS,1,6),(lambda x,y,c:warm(c),SOOT,0,6),(any_,WRD,0,5)])
def crossbow(im):
    """Steel limbs on a walnut stock with a navy wrap; bolt, rocket and string stay."""
    im=im.convert('RGBA');wood=lambda c:c[3] and warm(c) and not(c[0]>150 and c[1]<90)
    for y in range(16):
        for x in range(16):
            c=im.getpixel((x,y))
            if not wood(c):continue
            e,d=x-y,x+y
            if abs(e)<=3 and d>=11 and not(e>1 and y<5):
                w=IND if 20<=d<=24 and abs(e)<=3 else LEA
                n=w[0 if lum(c)<34 else 5 if e<0 else 4 if e==0 else 3]
            else:n=STEEL[1 if lum(c)<34 else 3 if lum(c)<55 else 5 if lum(c)<100 else 6]
            im.putpixel((x,y),n+(255,))
    return im
def mace(im):
    im=recolour(im,[(lambda x,y,c:warm(c) and 8<=x-y+15<=10,SNOW,0,5),(lambda x,y,c:warm(c),LEA,0,5),(any_,SLA,0,7)])
    return rows(im,{11:(8,'41'),12:(8,'541'),13:(9,'541'),14:(10,'54'),15:(12,'4')},cl(AEG))        # a streamer for the wind
def rod(im):
    return recolour(im,[(lambda x,y,c:warm(c) and x-y<-7,AEG,1,6),(lambda x,y,c:warm(c),LEA,0,5),(lambda x,y,c:x<9 and y>10,COP,1,6),(lambda x,y,c:lum(c)>200,BRICK,5,5),(any_,COT,2,5)])
def hatchet():
    """Small and dark with a red edge, bone rings on the handle, a red rag."""
    p=Pic();two(p,None,-12,[(LEA,4)]*3+[(BONE,5)]*2+[(LEA,4)]*3+[(BONE,5)]*2+[(LEA,4)]*10)
    for y,l in {2:(7,'22'),3:(6,'2r51'),4:(5,'2rR541'),5:(4,'2rR5441'),6:(4,'2rR541'),7:(4,'2oR11'),8:(5,'oo')}.items():
        for i,c in enumerate(l[1]):p.im.putpixel((l[0]+i,y),({'r':RED[6],'R':RED[4],'o':RED[1]}[c] if c in 'rRo' else WRD[int(c)])+(255,))
    return rows(p.im,{10:(8,'541'),11:(8,'5541'),12:(9,'541'),13:(10,'4')},cl(RED))
def knife():
    """A square cleaver, bone rings on an ochre grip."""
    m=STEEL;p=Pic();two(p,None,-12,[(BONE,5)]*2+[(OCH,4)]*3+[(BONE,5)]*2+[(OCH,4)]*4)
    p.part(lambda d,q:-3<=d<=9 and -6<=q<=3 and not(d<-1 and q<-3),lambda d,q:m[2] if d in(6,7) and q in(-1,0) else m[7 if q<-3 else 6 if q<0 else 5],(m[2],m[0]))
    return p.im
def crook(im):
    n=im.width
    if n>16:return recolour(im,[(lambda x,y,c:x in(11,12,13),COT,1,6),(any_,LEA,0,6)])
    im=recolour(im,[(lambda x,y,c:y in(8,9,10) and x>5,COT,1,6),(any_,LEA,0,6)])
    return rows(im,{11:(9,'5'),12:(8,'ggr'),13:(8,'ghr'),14:(9,'r')},cl(BRICK,g=GLD[5],h=GLD[4],r=GLD[1]))   # a sheep's bell
def snow():
    """A broad square scoop, a fur cuff, a loop to hold."""
    m=SLA;p=Pic();two(p,None,-10,[(LEA,4)]*12)
    p.part(lambda d,q:1<=d<=11 and abs(q)<=5 and d+abs(q)<=13,lambda d,q:m[7 if q<-2 else 6 if q<0 else 3 if q==0 else 5],(m[2],m[0]))
    p.part(lambda d,q:-14<=d<=-9 and abs(q)<=3 and not(abs(q)<=1 and -12<=d<=-11),lambda d,q:m[5],(m[2],m[0]))
    p.part(lambda d,q:-3<=d<=1 and abs(q)<=3,lambda d,q:SNOW[6 if q<0 else 5],(SNOW[2],SNOW[1]))
    return p.im
def rusty(im):
    return recolour(im,[(lambda x,y,c:x<8 and y>7,LEA,0,4),(lambda x,y,c:warm(c) and y>6 and x<10,LEA,0,4),(any_,RST,0,6)])
def pieces(P):
    """name in items/worn -> picture"""
    src=lambda ns,n:Image.open(f'{P}/{ns}/textures/item/{n}.png').convert('RGBA').crop((0,0,32 if 'in_hand' in n else 16,32 if 'in_hand' in n else 16))
    o={'matcha/steel_claymore':claymore('steel'),'matcha/adamant_claymore':claymore('netherite'),'matcha/steel_claymore_in_hand':claymore('steel',24),'matcha/adamant_claymore_in_hand':claymore('netherite',24),'matcha/silver_sword':silver(),'matcha/warding_sword':warding(),
     'matcha/bloodrage_hatchet':hatchet(),'matcha/butcher_knife':knife(),'matcha/snow_shovel':snow(),'minecraft/shears':shears('iron'),'matcha/steel_shears':shears('steel'),'matcha/hepatizon_shears':shears('hepatizon')}
    for q,f in RUST.items():o['matcha/copper_shears'+q]=rust(shears('copper'),f)
    for ns,n,f in(('minecraft','mace',mace),('matcha','crook',crook),('matcha','crook_in_hand',crook),('matcha','rusty_axe',rusty),('minecraft','fishing_rod',rod),('minecraft','fishing_rod_cast',rod)):o[f'{ns}/{n}']=f(src(ns,n))
    for q in('','_pulling_0','_pulling_1','_pulling_2'):o['minecraft/bow'+q]=bow(src('minecraft','bow'+q));o['matcha/compound_bow'+q]=compound(src('matcha','compound_bow'+q))
    for q in('standby','pulling_0','pulling_1','pulling_2','arrow','firework'):o['minecraft/crossbow_'+q]=crossbow(src('minecraft','crossbow_'+q))
    return o

# The game's handheld pose, half as large again so its pixels match a sword's, and moved so the lower grip lies in the fist
LONG={'parent':'minecraft:item/handheld','display':{
 **{f'thirdperson_{h}hand':{'rotation':[0,a*-90,a*55],'translation':[0,6.96,-.02],'scale':[1.275]*3} for h,a in(('right',1),('left',-1))},
 **{f'firstperson_{h}hand':{'rotation':[0,a*-90,a*25],'translation':[1.13,5.46,1.95],'scale':[1.02]*3} for h,a in(('right',1),('left',-1))}}}
MODEL={'crossbow_standby':'crossbow'}                       # where a model's name isn't its picture's
def main(D,P,JAR):
    """The game's own item files and models, pointed at our pictures."""
    import zipfile;z=zipfile.ZipFile(JAR)
    def read(ns,p):
        f=f'{P}/{ns}/{p}.json';return json.load(open(f)) if os.path.exists(f) else json.loads(z.read(f'assets/{ns}/{p}.json'))
    o=pieces(P);items=set()
    for n,im in o.items():
        ns,b=n.split('/');q=MODEL.get(b,b);f=f'{D}/textures/item/worn/{n}.png';os.makedirs(os.path.dirname(f),exist_ok=True);im.save(f)
        m=LONG if b.endswith('claymore_in_hand') else read(ns,'models/item/'+q)
        if b=='shears':m['parent']='minecraft:item/handheld'      # held as Matcha holds the other three
        m={**m};m['textures']={**m.get('textures',{}),'layer0':f'elysium_armor:item/worn/{n}'};dump(f'{D}/models/item/worn/{ns}/{q}.json',m)
        i=re.sub(r'_(pulling_\d|standby|arrow|firework|cast|in_hand|exposed|weathered|oxidized)$','',b);items.add((ns,i))
    for ns,i in sorted(items):
        t=read(ns,'items/'+i)
        if i.endswith('claymore'):t={'model':{'type':'minecraft:select','property':'minecraft:display_context','cases':[{'when':['gui','ground','fixed','on_shelf'],'model':t['model']}],'fallback':{'type':'minecraft:model','model':f'{ns}:item/{i}_in_hand'}}}
        t=json.dumps(t);t=re.sub(r'"(minecraft|matcha):item/([a-z_0-9]+)"',r'"elysium_armor:item/worn/\1/\2"',t);dump(f'{D}/items/worn/{ns}/{i}.json',json.loads(t))
        for a,b in re.findall(r'elysium_armor:item/worn/(\w+)/(\w+)',t):assert os.path.exists(f'{D}/models/item/worn/{a}/{b}.json'),(a,b)
    print(len(o),'pictures',len(items),'items')
if __name__=='__main__':main(*sys.argv[1:])
