# original icon: a grass block as a ballot box, with a ticked paper going in
from PIL import Image
import numpy as np, random
random.seed(5); N=12; S=2048
G=[(131,207,80),(116,192,67),(100,173,56)]; D=[(138,94,60),(122,82,51),(154,108,71)]
top=[[random.choice([G[0],G[0],G[1],G[2]]) for _ in range(N)] for _ in range(N)]
def side(check):
    drip=[2,3,2,2,3,4,3,2,3,2,2,3]
    f=[[ (random.choice([G[1],G[1],G[2]]) if y<drip[x] else random.choice([D[0],D[0],D[1],D[2]])) for x in range(N)] for y in range(N)]
    if check:
        art=["............","............","............","..........##",".........###","#.......###.","##.....###..","###...###...",".###.###....","..#####.....","...###......","....#......."]
        art=[r for r in art]
        pts={(x,y) for y,r in enumerate(art) for x,c in enumerate(r) if c=='#'}
        for x,y in pts:
            for dx,dy in((0,1),(1,0),(-1,0),(0,-1),(1,1)):
                q=(x+dx,y+dy)
                if q not in pts and 0<=q[0]<N and 0<=q[1]<N: f[q[1]][q[0]]=(58,37,24)
        for x,y in pts: f[y][x]=(255,250,235)
    return f
L,R=side(False),side(False)
img=np.zeros((S,S,4),np.uint8); yy,xx=np.mgrid[0:S,0:S]
hw=S*.44; cx=S/2; rise=S*.30; topy=S*.985-rise-hw
def paint(tex,o,u,v,k):
    dx=xx-o[0]; dy=yy-o[1]; det=u[0]*v[1]-v[0]*u[1]
    a=(dx*v[1]-dy*v[0])/det; b=(u[0]*dy-u[1]*dx)/det
    m=(a>=0)&(a<=1)&(b>=0)&(b<=1)
    t=np.array(tex,float); c=t[np.clip((b[m]*N).astype(int),0,N-1),np.clip((a[m]*N).astype(int),0,N-1)]
    white=(c.sum(1)>700)[:,None]; c=np.where(white,c*max(k,.97),c*k)
    img[m]=np.concatenate([np.minimum(c,255),np.full((m.sum(),1),255)],1)
paint(L,(cx-hw,topy+hw/2),(hw,hw/2),(0,rise),.9)
paint(R,(cx,topy+hw),(hw,-hw/2),(0,rise),.62)
paint(top,(cx,topy),(hw,hw/2),(-hw,hw/2),1.06)
# slot
def P(a,b): return (cx+a*hw-b*hw, topy+(a+b)*hw/2)
def quad(tex,o,u,v,k,nx,ny):
    dx=xx-o[0]; dy=yy-o[1]; det=u[0]*v[1]-v[0]*u[1]
    a=(dx*v[1]-dy*v[0])/det; b=(u[0]*dy-u[1]*dx)/det
    m=(a>=0)&(a<=1)&(b>=0)&(b<=1); t=np.array(tex,float)
    c=t[np.clip((b[m]*ny).astype(int),0,ny-1),np.clip((a[m]*nx).astype(int),0,nx-1)]*k
    img[m]=np.concatenate([np.minimum(c,255),np.full((m.sum(),1),255)],1)
o=P(.08,.42); quad([[(38,27,20)]],o,(.84*hw,.42*hw),(-.18*hw,.09*hw),1,1,1)
art=["..........","........##",".......###","......###.","##...###..","###.###...",".#####....","..###.....","...#......",".........."]
W_,I=(255,250,235),(224,74,52)
paper=[[I if c=='#' else W_ for c in r] for r in art]
h=.80*hw; o=P(.16,.5); u=(.68*hw,.34*hw)
t=.05*hw # thickness of the paper, to the right
quad([[(196,184,150)]],(o[0]+u[0],o[1]+u[1]-h),(t,-t/2),(0,h),1,1,1)
quad([[(255,255,250)]],(o[0],o[1]-h),u,(t,-t/2),1,1,1)
quad(paper,(o[0],o[1]-h),u,(0,h),1,10,10)
im=Image.fromarray(img).resize((512,512),Image.LANCZOS)
import sys
for p in sys.argv[1:]: im.save(p,optimize=True)
sh=Image.new('RGBA',(700,300),(40,44,60,255))
x=10
for s in (256,128,64,48,32,16):
    i=im.resize((s,s),Image.LANCZOS); sh.paste(i,(x,20),i); x+=s+14
