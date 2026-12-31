"""Write the armor sketches as game models: <set>.json (quads by worn piece and body part), <set>.png (as designed),
<set>_cloth.png (which pixels are cloth that takes dye, red = its shade 0..7)."""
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
            if s.n in(3,4):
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
def export(name,fn,dye,D):
    Q=quads(fn);pal={k:{tuple(int(v) for v in c):i for r in rs for i,c in enumerate(r)} for k,rs in dye.items()}
    cells={};order=[]
    for own,part,O,u,v,n,t in Q:
        t8=t.astype('uint8').copy();t8[t8[...,3]==0]=0;lv=np.zeros(t8.shape,'uint8')
        for y,x in zip(*np.nonzero(t8[...,3])):
            i=pal.get(own,{}).get(tuple(int(c) for c in t8[y,x,:3]))
            if i is not None:lv[y,x]=(i*32,0,0,255)
        key=(t8.shape,t8.tobytes(),lv.tobytes())
        if key not in cells:cells[key]=(t8,lv)
        order.append(key)
    W=128;x=y=h=0;at={}
    for k in sorted(cells,key=lambda k:(-k[0][0],-k[0][1])):
        th,tw=k[0][:2]
        if x+tw>W:x=0;y+=h;h=0
        at[k]=(x,y);x+=tw;h=max(h,th)
    H=16
    while H<y+h:H*=2
    im=np.zeros((H,W,4),'uint8');cl=im.copy()
    for k,(x,y) in at.items():
        t,l=cells[k];im[y:y+t.shape[0],x:x+t.shape[1]]=t;cl[y:y+t.shape[0],x:x+t.shape[1]]=l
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
    Image.fromarray(im).save(f'{D}/textures/armor/{name}.png');Image.fromarray(cl).save(f'{D}/textures/armor/{name}_cloth.png')
    print(name,len(Q),'quads',W,H,{NAME[s]:sum(int((l[...,3]>0).sum()) for (o,*_),k in zip(Q,order) if o==s for l in[cells[k][1]]) for s in 'HCLB'},'dyeable pixels')
