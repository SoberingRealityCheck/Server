"""python3 icons.py <assets/elysium_armor>: item icons. Hepatizon and Shakudo are Matcha's drawings in our metal colours;
for the ten metal sets, a grey strip of cloth that is laid over the icon and tinted once the piece is dyed (leather's own icons already take dye).
Written under items/worn/ (replaces an icon) and items/dyed/ (laid over it), then by the namespace and path of the icon it belongs to."""
import sys,os,json
from PIL import Image
from v11 import BRZ,SHK
from now import *
RP=os.environ.get('MATCHA_RP','/root/w/rp')
D=sys.argv[1];MOD='elysium_armor'
SETS={'chainmail':'minecraft','copper':'minecraft','iron':'minecraft','golden':'minecraft','diamond':'minecraft','netherite':'minecraft','steel':'matcha','electrum':'matcha','hepatizon':'matcha','shakudo':'matcha'}
NEW={'hepatizon':BRZ,'shakudo':SHK}
# where cloth shows: 1 dark to 4 light, laid out on the whole 16 px icon and cut to the piece's outline
CLOTH={'helmet':(['................']*4+['2333443333443332','1222332222332221']+['................']*10,{(2,6):'2',(2,7):'3',(2,8):'2',(2,9):'1',(3,7):'2',(3,8):'1'}),
 'chestplate':(['................','................','................','...34...........','...344..........','....344.........','.....344........','......344.......','......2344......','.......2344.....','........2344....','.........2343...','..........232...','...........21...','................','................'],{}),
 'leggings':(['................']*5+['........3443....','........3443....','........2343....','........2343....','........2342....','........1232....','........1.21....','..........1.....']+['................']*3,{}),
 'boots':(['................']*4+['................','3443344334433443','1221122112211221']+['................']*9,{})}
TONE={'1':78,'2':124,'3':176,'4':222}
def put(im,kind,ns,name,tint,default=-1):
    p=f'{D}/textures/item/{kind}/{ns}/{name}.png';os.makedirs(os.path.dirname(p),exist_ok=True);im.save(p)
    m=f'{D}/models/item/{kind}/{ns}/{name}.json';os.makedirs(os.path.dirname(m),exist_ok=True)
    open(m,'w').write(json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':f'{MOD}:item/{kind}/{ns}/{name}'}})+'\n')
    i=f'{D}/items/{kind}/{ns}/{name}.json';os.makedirs(os.path.dirname(i),exist_ok=True)
    b={'type':'minecraft:model','model':f'{MOD}:item/{kind}/{ns}/{name}'}
    if tint:b['tints']=[{'type':'minecraft:dye','default':default}]
    open(i,'w').write(json.dumps({'model':b})+'\n')
# Chainmail's and Leather's helmets are only mouth masks
MASK=['................']*3+['..1..........1..','..21........12..','..1.1......1.1..','.1...343343...1.','.1.34454454431..','..2345544554321.','..1334544543311.','...23345543321..','...12334433211..','....122332211...','.....1122211....']+['................']*2
def mask(ramp,tie,hem=None):
    m=Image.new('RGBA',(16,16))
    for y in range(16):
        for x in range(16):
            t=MASK[y][x]
            if t!='.':m.putpixel((x,y),tuple(int(v) for v in ((tie[int(t)+1]) if y<8 and (x<4 or x>11) else hem[2+(x+y)%2*3] if hem is not None and y>10 else ramp[int(t)+1]))+(255,))
    return m
sheet=Image.new('RGB',(len(SETS)*140,8*140),(139,139,139))
for c,(s,ns) in enumerate(SETS.items()):
    for r,piece in enumerate(CLOTH):
        n=f'{s}_{piece}';im=Image.open(f'{RP}/assets/{ns}/textures/item/{n}.png').convert('RGBA');im=im.crop((0,0,im.width,im.width))
        if n=='chainmail_helmet':
            from v12 import MOS,IRON
            im=mask(MOS,MOS,IRON);put(im,'worn',ns,n,False)
        if s in NEW:
            top=5 if piece=='leggings' else 0
            cols=sorted({im.getpixel((x,y))[:3] for x in range(16) for y in range(top,16) if im.getpixel((x,y))[3]},key=sum);k=len(cols)
            lo=0 if s=='shakudo' else 1
            to={q:tuple(int(v) for v in NEW[s][round(lo+i*(7-lo)/(k-1))]) for i,q in enumerate(cols)}
            for y in range(top,16):
                for x in range(16):
                    q=im.getpixel((x,y))
                    if q[3]:im.putpixel((x,y),to[q[:3]]+(255,))
            put(im,'worn',ns,n,False)
        grid,extra=CLOTH[piece] if n!='chainmail_helmet' else ([''.join(c if y<11 and c!='.' and 3<x<12 or y<11 and c!='.' else '.' for x,c in enumerate(r)).replace('5','4') for y,r in enumerate(MASK)],{});o=Image.new('RGBA',(16,16))
        for y in range(16):
            for x in range(16):
                t=grid[y][x];dy=0
                if t!='.' and im.getpixel((x,y))[3]:o.putpixel((x,y),(TONE[t],)*3+(255,))
        for (x,y),t in extra.items():o.putpixel((x,y),(TONE[t],)*3+(255,))
        put(o,'dyed',ns,n,True)
        for k,a in enumerate((im,o)):
            if k:
                a=Image.new('RGBA',(16,16));a.paste(im);tint=o.copy();tint.putdata([(int(p[0]*.42),int(p[0]*.72),int(p[0]*.85),p[3]) for p in o.getdata()]);a.alpha_composite(tint)
            b=a.resize((128,128),0);sheet.paste(b,(c*140+6,(r+4*k)*140+6),b)
g=lambda i:np.array([[78,108,140,176,204,232,250,255][i]]*3)
im=mask([g(i) for i in range(8)],[g(max(0,i-1)) for i in range(8)]);put(im,'worn','minecraft','leather_helmet',True,-6265536);im.resize((128,128),0).save('lm.png')
sheet.save('ic2.png')
