"""Fetches town files from the tile store into $TOWNS: fetch_towns.py cx,cz ..."""
import os, sys, struct, pathlib
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[4]/'cloudflare/earth'))
import earth
TOWNS=os.environ.get('TOWNS','/tmp/towns'); raw=pathlib.Path(TOWNS)/'raw'; raw.mkdir(parents=True,exist_ok=True); (pathlib.Path(TOWNS)/'towns/v1').mkdir(parents=True,exist_ok=True)
def get(k):
    f=raw/k.replace('/','_')
    if not f.exists(): f.write_bytes(earth.send(earth.object_url(k), earth.TOKEN))
    return f.read_bytes()
idx=get('data/towns/v1/bundles.bin')
rows=[struct.unpack_from('<iiii',idx,i) for i in range(0,len(idx),16)]
by={}
for r in rows: by.setdefault(r[2],[]).append(r)
want=[tuple(map(int,a.split(','))) for a in sys.argv[1:]]
for cx,cz,n,off in rows:
    if (cx,cz) in want:
        b=get(f'data/towns/v1/{n}.bin'); ends=sorted(r[3] for r in by[n])+[len(b)]
        e=ends[ends.index(off)+1]; pathlib.Path(f'{TOWNS}/towns/v1/{cx}_{cz}.etn').write_bytes(b[off:e]); print(cx,cz,e-off)
print(len(rows), max(by))
