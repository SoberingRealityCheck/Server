import os, struct, zlib, numpy as np
from functools import lru_cache
B=2048
TOWNS=os.environ.get('TOWNS','/tmp/towns')
def table(b,o,x0,z0):
    r,n=struct.unpack_from('<II',b,o); o+=8
    c=np.frombuffer(b,'<u2',r,o).astype(int); o+=2*r
    fx=np.frombuffer(b,'<i4',r,o)+2*x0; o+=4*r
    fz=np.frombuffer(b,'<i4',r,o)+2*z0; o+=4*r
    return r,n,c,fx,fz,o
def pts(b,o,n,c,fx,fz):
    a=np.frombuffer(b,'u1',4*n,o).reshape(4,n).astype(int)
    dx=((a[0]|a[2]<<8)+32768)%65536-32768; dz=((a[1]|a[3]<<8)+32768)%65536-32768
    out=[];s=0
    for k,m in enumerate(c):
        out.append(np.c_[(fx[k]+np.cumsum(dx[s:s+m])),(fz[k]+np.cumsum(dz[s:s+m]))]/2); s+=m
    return out,o+4*n
@lru_cache(None)
def cell(cx,cz):
    try: return open(f'{TOWNS}/towns/v1/{cx}_{cz}.etn','rb').read()
    except FileNotFoundError: return None
def block(bx,bz):
    f=cell(bx//16,bz//16)
    if f is None: return None
    n=1+(bz%16)*16+bx%16; o,l=struct.unpack_from('<II',f,12+8*n)
    if not l: return None
    b=zlib.decompress(f[o:o+l]); x0,z0=bx*B,bz*B
    r,n,c,fx,fz,o=table(b,0,x0,z0); h=np.frombuffer(b,'<u2',r,o); kind=np.frombuffer(b,'u1',r,o+2*r); part=np.frombuffer(b,'u1',r,o+5*r); hp,o=pts(b,o+2*r+4*r+4*r,n,c,fx,fz)
    r,n,c,fx,fz,o=table(b,o,x0,z0); cl=np.frombuffer(b,'u1',r,o); fl=np.frombuffer(b,'u1',r,o+r); wp,o=pts(b,o+2*r,n,c,fx,fz)
    o+=50*int((fl==1).sum())
    m,=struct.unpack_from('<I',b,o); o+=4; w=np.frombuffer(b,'u1',m,o); mx=np.frombuffer(b,'<i4',m,o+m)+2*x0; mz=np.frombuffer(b,'<i4',m,o+5*m)+2*z0
    return dict(h=h,kind=kind,part=part,houses=hp,cls=cl,flag=fl,ways=wp,marks=[(a/2,c/2) for a,c,k in zip(mx,mz,w) if k==0])
