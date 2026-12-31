"""python3 game.py <assets/elysium_armor>: write every set as a game model, and say where one leaves the room agreed with elysium-cloaks."""
import sys,numpy as np
from export import export,quads
from v12 import SETS,DYE
D=sys.argv[1]
for n,fn in SETS.items():
    export(n.lower().replace(' ','_'),fn,DYE[n],D,{'H':33.2} if n=='Sturdy Leather' else {})
    P={k:np.concatenate([[O+u*(x+a)+v*(y+b)] for o,p,O,u,v,_,t in quads(fn) if o==k for y,x in zip(*np.nonzero(t[...,3]>0)) for a in(0,1) for b in(0,1)]) for k in'HCL'}
    h,c,l=P['H'],P['C'],P['L'];arm=c[abs(c[:,0])>6];mid=c[abs(c[:,0])<4.5];top=h[abs(h[:,0])>5]
    for what,v,lim in(('helmet side',abs(h[:,0]).max()-4,2.2),('helmet back',-4-h[:,2].min(),2.2),('helmet top',h[:,1].max()-32,3.2),('helmet top at the side',top[:,1].max()-32 if len(top) else 0,2.2),('chest back',-2-mid[:,2].min(),1.2),('chest front',mid[:,2].max()-2,2.5),
        ('shoulder up',arm[:,1].max()-24,1.4),('arm out',abs(arm[:,0]).max()-8,2.1),('arm front',arm[:,2].max()-2,1.6),('upper leg back',-2-l[l[:,1]>9.5][:,2].min(),1.4)):
        if v>lim+.05:print(f'   {what} {v:.2f}, room is {lim}')
