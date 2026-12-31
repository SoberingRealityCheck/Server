"""Which cells of the map frame hold subway tracks, from Overture's newest release: find.py > cells"""
import sys,os,collections; sys.path.insert(0,os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../../../minecraft/elysium-towns/bake'))
import gather as G, numpy as np, pyarrow.fs as pfs, pyarrow.parquet as pq, pyarrow.compute as pc
from concurrent.futures import ThreadPoolExecutor
fs=G.s3(); rel=sorted(os.path.basename(f.path) for f in fs.get_file_info(pfs.FileSelector(G.BUCKET)))[-1]
files=[f for f in fs.get_file_info(pfs.FileSelector(f"{G.BUCKET}/{rel}/theme=transportation/type=segment")) if f.size>1000]
def one(f):
    out=[]
    with fs.open_input_file(f.path) as h:
        p=pq.ParquetFile(h); m=p.metadata; at={m.schema.column(i).path:i for i in range(m.num_columns)}
        for g in range(m.num_row_groups):
            r=m.row_group(g); s=lambda k:r.column(at['bbox.'+k]).statistics
            if not(s('xmin').min<-50 and s('xmax').max>-180 and s('ymax').max>6 and s('ymin').min<73): continue
            c=r.column(at['class']).statistics
            if c and c.has_min_max and not (c.min<='subway'<=c.max): continue
            c=p.read_row_group(g,columns=['class']).column('class').combine_chunks(); k=np.flatnonzero(pc.fill_null(pc.equal(c,'subway'),False).to_numpy(zero_copy_only=False))
            if len(k):
                b=p.read_row_group(g,columns=['bbox.xmin','bbox.ymin']).column('bbox').combine_chunks(); out+=[(float(x),float(y)) for x,y in zip(np.array(b.field('xmin'))[k],np.array(b.field('ymin'))[k])]
    return out
with ThreadPoolExecutor(16) as ex: rows=[r for o in ex.map(one,files) for r in o]
a=np.array(rows);
xy=G.project(a); n=collections.Counter(map(tuple,np.floor(xy/32768).astype(int))); 
for c in sorted(n): print(f'{c[0]},{c[1]}')
