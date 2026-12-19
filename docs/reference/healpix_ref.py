# Reference mirror of the Kotlin HEALPix code (NESTED scheme), used to validate the algorithm.
import math, random
JRLL=[2,2,2,2,3,3,3,3,4,4,4,4]
JPLL=[1,3,5,7,0,2,4,6,1,3,5,7]

def spread(v):
    r=0
    for i in range(32):
        r |= ((v>>i)&1) << (2*i)
    return r
def compress(v):
    r=0
    for i in range(32):
        r |= ((v>>(2*i))&1) << i
    return r

def nested_to_xyf(order, ipix):
    n2 = 1 << (2*order)
    face = ipix // n2
    s = ipix % n2
    return face, compress(s), compress(s>>1)

def xyf_to_zphi(face, x, y):          # x,y in [0,1] face fractions
    jr = JRLL[face]-x-y
    if jr<1:
        nr=jr; z=1-nr*nr/3.0
    elif jr>3:
        nr=4-jr; z=nr*nr/3.0-1
    else:
        nr=1.0; z=(2-jr)*2.0/3.0
    tmp=JPLL[face]*nr+x-y
    if tmp<0: tmp+=8
    if tmp>=8: tmp-=8
    phi = 0.0 if nr<1e-15 else (0.25*math.pi*tmp)/nr
    return z,phi

def pix_point(order, ipix, u, v):
    nside=1<<order
    face,ix,iy=nested_to_xyf(order,ipix)
    return xyf_to_zphi(face,(ix+u)/nside,(iy+v)/nside)

def ang_to_nested(order, z, phi):
    nside=1<<order
    za=abs(z)
    tt=(phi % (2*math.pi))/(0.5*math.pi)
    if za<=2.0/3.0:
        t1=nside*(0.5+tt); t2=nside*z*0.75
        jp=int(t1-t2); jm=int(t1+t2)
        ifp=jp//nside; ifm=jm//nside
        if ifp==ifm: face=ifp|4
        elif ifp<ifm: face=ifp
        else: face=ifm+8
        ix=jm&(nside-1); iy=nside-(jp&(nside-1))-1
    else:
        ntt=min(int(tt),3)
        tp=tt-ntt
        tmp=nside*math.sqrt(3*(1-za))
        jp=min(int(tp*tmp),nside-1); jm=min(int((1-tp)*tmp),nside-1)
        if z>=0:
            face=ntt; ix=nside-jm-1; iy=nside-jp-1
        else:
            face=ntt+8; ix=jp; iy=jm
    return face*nside*nside + spread(ix) | (spread(iy)<<1)

def vec(z,phi):
    s=math.sqrt(max(0,1-z*z)); return (s*math.cos(phi), s*math.sin(phi), z)
def ang(a,b):
    d=sum(i*j for i,j in zip(a,b)); return math.acos(max(-1,min(1,d)))

# ---- tests ----
def close(a,b,e=1e-9): return abs(a-b)<e
z,p=pix_point(0,0,.5,.5); assert close(z,2/3) and close(p,math.pi/4), (z,p)
z,p=pix_point(0,1,.5,.5); assert close(z,2/3) and close(p,3*math.pi/4)
z,p=pix_point(0,4,.5,.5); assert close(z,0) and close(p,0)
z,p=pix_point(0,8,.5,.5); assert close(z,-2/3) and close(p,math.pi/4)
z,p=pix_point(0,11,.5,.5); assert close(z,-2/3) and close(p,7*math.pi/4)
# corners of base pixel 0: north vertex at pole, south vertex at z=0 phi=45deg
z,_=pix_point(0,0,1,1); assert close(z,1)
z,p=pix_point(0,0,0,0); assert close(z,0) and close(p,math.pi/4)
print("known values ok")

for order in (0,1,2,3,4,5):
    n=12*4**order
    for ip in range(n):
        z,p=pix_point(order,ip,.5,.5)
        assert ang_to_nested(order,z,p)==ip,(order,ip)
        if order>0:
            assert ang_to_nested(order-1,z,p)==ip>>2
print("center round-trip + parent/child nesting ok (orders 0-5)")

random.seed(1)
bad=0
for _ in range(20000):
    z=random.uniform(-1,1); phi=random.uniform(0,2*math.pi)
    for order in (3,6):
        ip=ang_to_nested(order,z,phi)
        pv=vec(z,phi)
        cz,cp=pix_point(order,ip,.5,.5)
        d=ang(pv,vec(cz,cp))
        rmax=max(ang(vec(cz,cp),vec(*pix_point(order,ip,u,v))) for u in (0,1) for v in (0,1))
        if d>rmax*1.0001: bad+=1
print("points farther from own pixel centre than its corners:",bad)
assert bad==0
# equal-area sanity: mean pixel size vs spec table (order 3 => ~7.329 deg)
o=3; n=12*4**o
print("avg pixel size deg order3:", math.degrees(math.sqrt(4*math.pi/n)))
