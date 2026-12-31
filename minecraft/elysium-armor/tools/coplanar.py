"""faces of one body part that lie in the same plane and overlap: they flicker in game"""
import numpy as np,sys
from export import quads,apart
from v12 import SETS
for n,fn in SETS.items():
    Q=apart(quads(fn));seen={}
    for i,a in enumerate(Q):
        for b in Q[i+1:]:
            if a[1]!=b[1] or abs(a[5]@b[5])<.9995 or abs((b[2]-a[2])@a[5])>.035:continue
            M=np.stack([a[3],a[4],a[5]],1);P=[]
            t=b[6];ys,xs=np.nonzero(t[...,3]);p=b[2][None]+np.outer(xs+.5,b[3])+np.outer(ys+.5,b[4])
            uv=np.linalg.solve(M,(p-a[2]).T).T;h,w=a[6].shape[:2]
            c=sum(1 for u,v,_ in uv if 0<=u<w and 0<=v<h and a[6][int(v),int(u),3]>0)
            if c>2:k=(a[1],tuple(np.round(a[5],1)+0),a[0]+b[0],round(float(a[2]@a[5]),2));seen[k]=seen.get(k,0)+c
    for k,c in seen.items():
        if k[1][1]>-.9:print(n,k,c)
