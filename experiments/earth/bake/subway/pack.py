"""Last step: pack.py OUT.gz x0,z0,x1,z1=LINES.json ...   one city each: the square its subways are taken from, and bake.py's lines."""
import gzip,json,sys
out=[]; n=0
for a in sys.argv[2:]:
    box,f=a.split('='); out.append('city '+box.replace(',',' '))
    for r in json.load(open(f)):
        mv=' '.join(m[0]+','.join(str(int(v)) for v in m[1:]) for m in r['moves'] if m[0]!='S' or m[1])
        st=' '.join(','.join(str(int(v)) for v in s) for s in r['stations'])
        x,z,h,y=r['start']; out.append(f'{n} {x} {z} {h} {y};{mv};{st}'); n+=1
with gzip.GzipFile(sys.argv[1],'wb',9,mtime=0) as g: g.write(('\n'.join(out)+'\n').encode())
print(n,'lines')
