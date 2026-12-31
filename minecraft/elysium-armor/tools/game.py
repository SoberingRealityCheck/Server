import sys
from export import export
from v11 import *
D=sys.argv[1]
export('steel',steel,dict(H=[IND],C=[IND],L=[IND],B=[IND]),D)
export('hepatizon',hepatizon,dict(H=[COT],C=[COT],L=[SAND],B=[OAT]),D)
export('shakudo',shakudo,dict(H=[SAGE],C=[OAT,BONE],L=[SAGE],B=[OAT]),D)
