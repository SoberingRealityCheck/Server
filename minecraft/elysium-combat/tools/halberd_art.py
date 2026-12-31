"""The halberds' pictures, in the colours, handles and rims of elysium-armor's weapons (its tools/weapons.py, PR 262): shakudo a glaive with
a hanging cloth, hepatizon a slim bronze point with swept-back wings and a woven cuff, electrum an upright moon with a veil. draw(metal, 16) is the icon,
draw(metal, 32) the picture in the hand, point at the top left. d runs up the shaft, q across it, q<0 the side that faces the foe."""
import math
from PIL import Image
R=lambda s:[tuple(bytes.fromhex(c)) for c in s.split()]
SHK=R('09080d 121019 1c1826 292337 3e3551 62567a 9c91b0 e9e4f0');SAGE=R('232d25 31402f 45583f 5e7353 7a8f6a 9bae87 bfcdaa e2e9cd')
BRZ=R('23130e 432411 673a19 8c5626 b0783a cf9c58 e6c088 f8e3bb');LEA=R('2c1e16 3a291d 503b2c 624632 7f5c46 a0754f c69d6e e4c79a')
COT=R('6a5a44 8a775c ab9777 c8b594 dfd0b3 eee3cb f7f0de fffaf0');BRICK=R('3a1416 561d1b 752a22 96392b b34e38 ca694c de8c6c f2b797');TRQ=R('12383c 1c5557 2a7a78 3f9e97 5fc0b4 8edccd bdf0e2 e8fff8')
ELE=R('5b412e 7a6146 907a56 baa16a dbcc83 ebe3a1 fff8c3 fcfcfc');NIT=R('151523 1d1e34 272948 343865 474f84 6a75a7 9aa4c8 d0d5e7')
class Pic:
    def __init__(p,n):p.n=n;p.im=Image.new('RGBA',(n,n))
    def part(p,inside,colour,rim):
        on={(x,y) for y in range(p.n) for x in range(p.n) if inside(x-y,x+y-p.n+1)}
        for x,y in on:
            out=lambda a,b:(a,b) not in on
            c=rim[1] if out(x+1,y) or out(x,y+1) else rim[0] if out(x-1,y) or out(x,y-1) else colour(x-y,x+y-p.n+1)
            p.im.putpixel((x,y),tuple(c)+(255,))
    def dots(p,x0,y0,rows,ink):
        for j,l in enumerate(rows):
            for i,c in enumerate(l):
                x,y=x0+i,y0+j
                if c!='.' and 0<=x<p.n and 0<=y<p.n:p.im.putpixel((x,y),tuple(ink[c])+(255,))
def shaft(p,grip,top):
    lo=1-p.n
    for y in range(p.n):
        for x in range(p.n):
            d,q=x-y,x+y-p.n+1
            if abs(q)<=1 and d<top:
                k=min(d-lo,len(grip)-1);ramp,mid=grip[k];p.im.putpixel((x,y),ramp[mid if q==0 else 2 if q<0 else 1]+(255,))
def pole(k,n):
    W=lambda ramp,m,wd=0:[(ramp,(4 if (i//2)%3 else 3)+wd) for i in range(m)]
    C=lambda ramp,m:[(ramp,5 if (i//2)%2 else 4) for i in range(m)]
    X=[((SAGE,6) if (i//2)%2 else (SHK,2)) for i in range(12)];e=n==32
    if k=='shakudo':return [(SHK,5)]*2+X+(W(SHK,8)+X if e else [])+W(SHK,9)
    if k=='hepatizon':
        c=C(COT,4)+[(BRICK,4)]*2+C(COT,4);return [(BRZ,6)]*2+c+(W(LEA,10)+c if e else [])+W(LEA,9)
    return [(ELE,6)]*2+C(NIT,6)+[(ELE,6)]*2+(C(NIT,12)+[(ELE,6)]*2 if e else [])+C(NIT,9)
def shakudo(n):
    """A glaive: one long curved edge, pale towards the foe."""
    p=Pic(n);T=n-1;L=17 if n==16 else 23;b=T-L;k=1 if n==16 else 1.25
    t=lambda d:(d-b)/L
    mid=lambda d:k*(-3.1*math.sin(math.pi*min(1,t(d)*1.02))+1.2*t(d)**2+.2)
    half=lambda d:k*(2.3 if t(d)<.72 else 2.3*(1-((t(d)-.72)/.3)**2))
    shaft(p,pole('shakudo',n),b+2)
    p.part(lambda d,q:b<=d<=T and abs(q-mid(d))<=half(d),lambda d,q:SHK[6 if q-mid(d)<-.6*k else 4 if q-mid(d)<.7*k else 3],(SHK[7],SHK[0]))
    p.part(lambda d,q:abs(q)<=4 and b-1<=d<=b+1,lambda d,q:SHK[5 if q<0 else 4],(SHK[3],SHK[0]))
    p.part(lambda d,q:abs(q)<=2 and b-4<=d<=b-1,lambda d,q:SAGE[5 if q<1 else 4],(SAGE[2],SAGE[1]))
    return p
def hepatizon(n):
    """A swift: a long narrow point and two thin wings curving back from it, the longer one towards the foe."""
    p=Pic(n);T=n-1;big=n==32;L=26 if big else 15;b=T-L
    shaft(p,pole('hepatizon',n),b+2)
    def wing(pts,r0,r1):                                    # a curve through three points that thins from r0 to r1
        path=[(*(sum(w*q[a] for w,q in zip(((1-t)**2,2*t*(1-t),t*t),pts)) for a in(0,1)),r0+(r1-r0)*t) for t in [i/40 for i in range(41)]]
        def inside(d,q):
            x,y=(d+q+n-1)/2,(q+n-1-d)/2;return any(math.hypot(x-a,y-c)<=r for a,c,r in path)
        return inside
    lit=lambda d,q:BRZ[7 if q<-5 else 6 if q<0 else 4]
    p.part(wing([(24,7),(14,7),(6,17)],2.5,.8) if big else wing([(11,4),(6,3),(2,8)],1.5,.8),lit,(BRZ[3],BRZ[1]))
    p.part(wing([(24,7),(24,13),(18,20)],2.2,.8) if big else wing([(11,4),(12,6),(10,9)],1.1,.6),lit,(BRZ[2],BRZ[1]))
    p.part(lambda d,q:b<=d<=T and abs(q)<=(2 if d<T-(4 if n==16 else 7) else 1) and d+abs(q)<=T,lambda d,q:BRZ[7 if q<0 else 5 if q==0 else 4],(BRZ[2],BRZ[1]))
    return p
def electrum(n):
    """An upright crescent moon with a point rising out of it."""
    p=Pic(n);T=n-1;r=8.2 if n==16 else 10.5;c=T-(12 if n==16 else 15);s=r*(.44 if n==16 else .42)
    shaft(p,pole('electrum',n),c-r*.5)
    moon=lambda d,q:math.hypot(d-c,q)<=r and math.hypot(d-c-s,q)>r*.83 and d<=c+r*.7
    p.part(lambda d,q:abs(q)<=(2 if d<T-3 else 1) and c-r*.6<=d and d+abs(q)<=T,lambda d,q:ELE[6 if q<0 else 5 if q==0 else 4],(ELE[3],ELE[1]))
    p.part(moon,lambda d,q:ELE[7 if q<-1 else 6 if q<3 else 5],(ELE[3],ELE[1]))
    return p,c,r
def hang(p,tops,drop,colour,rim):
    """Cloth: from each (x, y) of tops it falls drop[i] pixels straight down."""
    on={(x,y+j):(i,j) for i,(x,y) in enumerate(tops) for j in range(drop[i])}
    for (x,y),(i,j) in on.items():
        if 0<=x<p.n and 0<=y<p.n:
            c=rim if any(a not in on for a in((x+1,y),)+((x-1,y),(x,y+1))*(p.n==32)) else colour(i,j)
            p.im.putpixel((x,y),tuple(c)+(255,))
def draw(k,n):
    big=n==32
    if k=='shakudo':                                        # a cloth tied along the shaft, with a lilac hem
        p=shakudo(n)
        xs=range(13,21) if big else range(5,9)
        hang(p,[(x,n-x+1) for x in xs],[6,8,8,9,9,9,7,7] if big else [3,4,3,3],lambda i,j:SHK[6] if big and j>=(6,8,8,9,9,9,7,7)[i]-3 else SAGE[6 if i%4==1 else 5 if i%4<3 else 4],SAGE[1])
    elif k=='hepatizon':                                    # a woven cuff with a fringe
        p=hepatizon(n);top,band=(6,'ccrrttrrcc') if big else (-3,'crttrc')
        ink={'c':COT,'r':BRICK,'t':TRQ}
        p.part(lambda d,q:0<=top-d<len(band) and abs(q)<=2,lambda d,q:ink[band[top-d]][6 if q<0 else 5 if q==0 else 4],(LEA[1],LEA[0]))
    else:                                                   # a night-blue veil hung from the moon's lower horn, with a pale hem
        p,c,r=electrum(n);q=p.im.load();xs=range(20,26) if big else range(8,12);drop=[9,9,8,7,6,4] if big else [5,4,3,2]
        low=[(x,1+max(y for y in range(n) if q[x,y][3])) for x in xs]
        hang(p,low,drop,lambda i,j:ELE[6] if j>=drop[i]-(2 if big else 1) else NIT[6 if i%3==1 else 5 if i%3==2 else 4],NIT[1])
    px=p.im.load();on=lambda x,y:0<=x<n and 0<=y<n and px[x,y][3]>0
    for x,y in [(x,y) for x in range(n) for y in range(n) if on(x,y) and not(on(x-1,y) or on(x+1,y) or on(x,y-1) or on(x,y+1))]:
        px[x,y]=(0,0,0,0)                                   # rim corners that hang on by nothing
    return p.im if n==16 else p.im.transpose(Image.FLIP_LEFT_RIGHT)
