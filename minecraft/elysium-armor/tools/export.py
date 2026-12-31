"""Write the armor sketches as game models: <set>.json (quads by worn piece and body part), <set>.png (as designed),
<set>_cloth.png (blue = cloth that takes dye, red = its shade 0..7 times 32; green = plate edges and hems),
<set>_trim.png (where each pixel lies on the game's own armor, so that any trim pattern can be laid over the shape: red = u, green = v, blue = worn piece 1..4, plus 8 where a trim may go)."""
import json,sys,os,numpy as np
import fig
from tk import pose
from fig import Fig
from PIL import Image
MC={'head':(0,24,0),'body':(0,24,0),'rarm':(-5,22,0),'larm':(5,22,0),'rleg':(-1.9,12,0),'lleg':(1.9,12,0),'tailf':(0,12.5,0),'tailb':(0,12.5,0)}
NAME={'H':'head','C':'chest','L':'legs','B':'feet'}
def quads(fn):
    pose({});out=[];o=Fig.box
    def box(s,part,x0,y0,z0,x1,y1,z1,p,**k):
        a=len(s.f);o(s,part,x0,y0,z0,x1,y1,z1,p,**k)
        if s.n<=6:                                   # the plain figure: only its sleeves are clothing
            if s.n in(3,4) and not getattr(fn,'bare',False):
                c=np.array([(x0+x1)/2,(y0+y1)/2,(z0+z1)/2]);g=np.array([4.6/4,1,4.6/4])
                for O,u,v,n,t in s.f[a:]:
                    if abs(n[1])>.5:continue
                    t=t.copy();t[8:]=0;out.append(('C',part,c+(O-c)*g,u*g,v*g,n,t))
            return
        for O,u,v,n,t in s.f[a:]:out.append((s.own,part,O,u,v,n,t))
    Fig.box=box
    try:fn()
    finally:Fig.box=o
    return [q for q in out if q[6][...,3].any()]
BAND={'H':30.9,'B':3.1}
def trims(Q,band):
    """Plate edges carry an armor trim. A helmet or boot without any gets a band around it at this height."""
    out=[]
    for own in band:
        if sum(int((q[6][...,3]==254).sum()) for q in Q if q[0]==own)>=12:band={k:v for k,v in band.items() if k!=own}
    for own,part,O,u,v,n,t in Q:
        t=t.copy()
        if own in band and abs(n[1])<.5:
            for y,x in zip(*np.nonzero(t[...,3])):
                if abs((O+u*(x+.5)+v*(y+.5))[1]-band[own])<=.5:t[y,x,3]=254
        out.append((own,part,O,u,v,n,t))
    return out
def shared(a,b):
    """how many pixels of face b lie in the plane of face a and over it"""
    if a[1]!=b[1] or abs(a[5]@b[5])<.9995 or abs((b[2]-a[2])@a[5])>.035:return 0
    ys,xs=np.nonzero(b[6][...,3]);p=b[2][None]+np.outer(xs+.5,b[3])+np.outer(ys+.5,b[4]);h,w=a[6].shape[:2]
    uv=np.linalg.solve(np.stack([a[3],a[4],a[5]],1),(p-a[2]).T).T
    return sum(1 for u,v,_ in uv if 0<=u<w and 0<=v<h and a[6][int(v),int(u),3]>0)
def apart(Q):
    """faces in one plane flicker in game: the later one moves out until it lies over the others"""
    out=[]
    for q in Q:
        q=list(q)
        for _ in range(6):
            if not any(shared(a,q)>0 for a in out):break
            q[2]=q[2]+q[5]*.06
        out.append(tuple(q))
    return out
BOX={'head':(0,0,8,8,8,(0,28,0)),'body':(16,16,8,12,4,(0,18,0)),'rarm':(40,16,4,12,4,(-6,18,0)),'larm':(40,16,4,12,4,(6,18,0)),'rleg':(0,16,4,12,4,(-2,6,0)),'lleg':(0,16,4,12,4,(2,6,0))}
def onshell(own,part,O,u,v,n,shape):
    """for each pixel of a face: the pixel of the game's 64x32 armor texture that lies under or over it"""
    m=np.zeros((*shape,3),'uint8');g=.5 if own=='L' else 1
    for y in range(shape[0]):
        for x in range(shape[1]):
            p=O+u*(x+.5)+v*(y+.5);pt=part
            if part in('tailf','tailb'):pt='body' if p[1]>12 else 'lleg' if p[0]>0 else 'rleg'
            U,V,w,h,d,c=BOX[pt];a=p-np.array(c);nx=n[0]
            if pt in('larm','lleg'):a=a*np.array([-1,1,1]);nx=-nx                 # the game mirrors its left limbs
            X,Y,Z=(min(k-1,max(0,int((q+(k/2+g))/(k+2*g)*k))) for q,k in zip(a,(w,h,d)));Y=h-1-Y
            i=int(np.argmax(np.abs(n)));s=(nx,n[1],n[2])[i]>0
            if i==2:q=(U+d+X,V+d+Y) if s else(U+2*d+w+(w-1-X),V+d+Y)
            elif i==0:q=(U+d+w+(d-1-Z),V+d+Y) if s else(U+Z,V+d+Y)
            else:q=(U+d+X,V+Z) if s else(U+d+w+X,V+Z)
            m[y,x]=(*q,'HCLB'.index(own)+1)
    return m
from v11 import STEEL,BRZ,SHK
from v12 import COP,VER,GLD,DIA,ELE,ADA,IRON
from v13 import CAR
METAL={tuple(int(v) for v in c) for r in(STEEL,BRZ,SHK,COP,VER,GLD,DIA,ELE,ADA,IRON,CAR) for c in r}
def ismetal(t):return np.array([[t[y,x,3]>0 and tuple(int(v) for v in t[y,x,:3]) in METAL for x in range(t.shape[1])] for y in range(t.shape[0])])
def export(name,fn,dye,D,band={}):
    Q=apart(trims(quads(fn),{**BAND,**band}));pal={k:{tuple(int(v) for v in c):i for r in rs for i,c in enumerate(r)} for k,rs in dye.items()}
    cells={};order=[]
    # a trim goes on a piece's metal; a piece that has next to none (leather, a cloth mask) takes it all over
    share={o:np.mean([v for q in Q if q[0]==o for v in ismetal(q[6])[q[6][...,3]>0]]) for o in 'HCLB'}
    edgy={o:sum(int(((q[6][...,3]==254)&ismetal(q[6])).sum()) for q in Q if q[0]==o)<12 for o in 'HCLB'}      # no metal edge to fall back on: the cloth's hems do
    for own,part,O,u,v,n,t in Q:
        t8=t.astype('uint8').copy();t8[t8[...,3]==0]=0;lv=np.zeros(t8.shape,'uint8');lv[t8[...,3]==254]=(0,255,0,255);t8[t8[...,3]>0,3]=255
        for y,x in zip(*np.nonzero(t8[...,3])):
            i=pal.get(own,{}).get(tuple(int(c) for c in t8[y,x,:3]))
            if i is not None:lv[y,x]=(i*32,lv[y,x,1],255,255)
        mp=onshell(own,part,O,u,v,n,t8.shape[:2]);mp[t8[...,3]==0]=0;mp[...,2]+=(8*(ismetal(t) |(edgy[own]&(lv[...,1]>0)) if share[own]>.02 and name not in('leather','sturdy_leather') else t8[...,3]>0)).astype('uint8');key=(t8.shape,t8.tobytes(),lv.tobytes(),mp.tobytes())
        if key not in cells:cells[key]=(t8,lv,mp)
        order.append(key)
    W=128;x=y=h=0;at={}
    for k in sorted(cells,key=lambda k:(-k[0][0],-k[0][1])):
        th,tw=k[0][:2]
        if x+tw>W:x=0;y+=h;h=0
        at[k]=(x,y);x+=tw;h=max(h,th)
    H=16
    while H<y+h:H*=2
    im=np.zeros((H,W,4),'uint8');cl=im.copy();mm=np.zeros((H,W,3),'uint8')
    for k,(x,y) in at.items():
        t,l,m=cells[k];mm[y:y+t.shape[0],x:x+t.shape[1]]=m;im[y:y+t.shape[0],x:x+t.shape[1]]=t;cl[y:y+t.shape[0],x:x+t.shape[1]]=l
    P={}
    for (own,part,O,u,v,n,t),k in zip(Q,order):
        x,y=at[k];th,tw=t.shape[:2];pv=np.array(MC[part]);row=[]
        for a,b in((0,0),(tw,0),(tw,th),(0,th)):
            c=O+u*a+v*b-pv;row+=[c[0],-c[1],-c[2],x+a,y+b]
        row+=[n[0],-n[1],-n[2]]
        P.setdefault(NAME[own],{}).setdefault(part,[]).append([round(float(f),3)+0 for f in row])
    os.makedirs(D+'/models/armor',exist_ok=True);os.makedirs(D+'/textures/armor',exist_ok=True)
    s=',\n'.join(f' "{p}": {{\n'+',\n'.join(f'  "{q}": [\n   '+',\n   '.join(json.dumps(r,separators=(',',':')) for r in rs)+']' for q,rs in d.items())+'}' for p,d in P.items())
    open(f'{D}/models/armor/{name}.json','w').write(f'{{"size": [{W},{H}],\n"pieces": {{\n{s}}}}}\n')
    Image.fromarray(im).save(f'{D}/textures/armor/{name}.png');Image.fromarray(cl).save(f'{D}/textures/armor/{name}_cloth.png');Image.fromarray(mm).save(f'{D}/textures/armor/{name}_trim.png')
    print(name,len(Q),'quads',W,H,{NAME[s]:sum(int((l[...,2]>0).sum()) for (o,*_),k in zip(Q,order) if o==s for l in[cells[k][1]]) for s in 'HCLB'},'dyeable,',{NAME[s]:sum(int((l[...,1]>0).sum()) for (o,*_),k in zip(Q,order) if o==s for l in[cells[k][1]]) for s in 'HCLB'},'trim pixels')
