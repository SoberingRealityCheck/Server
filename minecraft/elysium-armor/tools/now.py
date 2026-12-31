"""The armors as they look today: Matcha's textures on the game's own armor boxes."""
from fig import *
import os
A=os.environ.get('MATCHA_RP','/root/w/rp')+'/assets/'  # Matcha's resource pack, unpacked
def tex(p,tint=None):
    a=np.array(Image.open(A+p).convert('RGBA')).astype(float)
    if tint is not None:a[...,:3]*=np.array(tint)/255
    return a
def boxuv(t,u,v,w,h,d,mirror=False):
    def f(k,tw,th,rng):
        # texture layout: right side, front, left side, back; top and bottom above
        r={'L':(u,v+d,d,h),'F':(u+d,v+d,w,h),'R':(u+d+w,v+d,d,h),'B':(u+2*d+w,v+d,w,h),'T':(u+d,v,w,d),'D':(u+d+w,v,w,d)}
        if mirror and k in'LR':k={'L':'R','R':'L'}[k]
        x,y,ww,hh=r[k];a=t[y:y+hh,x:x+ww].copy()
        if mirror:a=a[:,::-1]
        return a
    return f
class F2(Fig):
    def g(s,part,x0,y0,z0,x1,y1,z1,e,paint):
        # inflate geometry but keep texels: ceil handled by overriding paint size
        s.box(part,x0-e,y0-e,z0-e,x1+e,y1+e,z1+e,paint)
def now(name,ns='minecraft',tint=None,overlay=None):
    f=F2(1);body(f)
    L=[(name,tint)]+([(overlay,None)] if overlay else [])
    for i,(n,t) in enumerate(L):
        o=tex(f'{ns}/textures/entity/equipment/humanoid/{n}.png',t);l=tex(f'{"matcha" if n=="netherite" else ns}/textures/entity/equipment/humanoid_leggings/{n}.png',t);e=i*.02
        f.g('body',-4,12,-2,4,24,2,.5+e,boxuv(l,16,16,8,12,4));f.g('rleg',-4,0,-2,0,12,2,.5+e,boxuv(l,0,16,4,12,4));f.g('lleg',0,0,-2,4,12,2,.5+e,boxuv(l,0,16,4,12,4,True))
        f.g('head',-4,24,-4,4,32,4,1+e,boxuv(o,0,0,8,8,8));f.g('body',-4,12,-2,4,24,2,1+e,boxuv(o,16,16,8,12,4))
        f.g('rarm',-8,12,-2,-4,24,2,1+e,boxuv(o,40,16,4,12,4));f.g('larm',4,12,-2,8,24,2,1+e,boxuv(o,40,16,4,12,4,True))
        f.g('rleg',-4,0,-2,0,12,2,1+e,boxuv(o,0,16,4,12,4));f.g('lleg',0,0,-2,4,12,2,1+e,boxuv(o,0,16,4,12,4,True))
    return f
ORDER=[('Leather','leather','minecraft',(160,101,64),'leather_overlay'),('Sturdy Leather','sturdy_leather','matcha',(160,101,64),'sturdy_leather_overlay'),('Chainmail','chainmail','minecraft',None,None),('Copper','copper','minecraft',None,None),('Iron','iron','minecraft',None,None),('Gold','gold','minecraft',None,None),('Diamond','diamond','minecraft',None,None),('Steel','steel','matcha',None,None),('Hepatizon','hepatizon','matcha',None,None),('Shakudo','shakudo','matcha',None,None),('Electrum','electrum','matcha',None,None),('Adamant','netherite','minecraft',None,None)]
if __name__=='__main__':
    im=Image.new('RGB',(6*250,2*350),(118,128,132))
    for i,(n,t,ns,c,o) in enumerate(ORDER):
        r=now(t,ns,c,o).render(sc=8,W=250,H=350);im.paste(r,(i%6*250,i//6*350),r)
    im.save('now.png')
