import math, random
from healpix_ref import *

M64=(1<<64)-1
def spread_fast(v):
    x=v&0xFFFFFFFF
    x=(x|(x<<16))&0x0000FFFF0000FFFF
    x=(x|(x<<8))&0x00FF00FF00FF00FF
    x=(x|(x<<4))&0x0F0F0F0F0F0F0F0F
    x=(x|(x<<2))&0x3333333333333333
    x=(x|(x<<1))&0x5555555555555555
    return x
def compress_fast(v):
    x=v&0x5555555555555555
    x=(x|(x>>1))&0x3333333333333333
    x=(x|(x>>2))&0x0F0F0F0F0F0F0F0F
    x=(x|(x>>4))&0x00FF00FF00FF00FF
    x=(x|(x>>8))&0x0000FFFF0000FFFF
    x=(x|(x>>16))&0x00000000FFFFFFFF
    return x
for _ in range(20000):
    v=random.getrandbits(30)
    assert spread_fast(v)==spread(v) and compress_fast(spread_fast(v))==v
    pass
print("bit tricks ok")

D2R=math.pi/180
def project(ra0,dec0,fov,ra,dec,w,h):
    r=ra*D2R; d=dec*D2R; r0=ra0*D2R; d0=dec0*D2R; dr=r-r0
    c=math.sin(d0)*math.sin(d)+math.cos(d0)*math.cos(d)*math.cos(dr)
    if c<=1e-6: return None
    x=math.cos(d)*math.sin(dr)/c
    y=(math.cos(d0)*math.sin(d)-math.sin(d0)*math.cos(d)*math.cos(dr))/c
    s=(h/2)/math.tan(fov*D2R/2)
    return (w/2-x*s, h/2-y*s)
def unproject(ra0,dec0,fov,px,py,w,h):
    s=(h/2)/math.tan(fov*D2R/2)
    xi=(w/2-px)/s; eta=(h/2-py)/s
    rho=math.hypot(xi,eta)
    if rho<1e-12: return ra0,dec0
    c=math.atan(rho); d0=dec0*D2R
    dec=math.asin(math.cos(c)*math.sin(d0)+eta*math.sin(c)*math.cos(d0)/rho)
    ra=ra0*D2R+math.atan2(xi*math.sin(c), rho*math.cos(d0)*math.cos(c)-eta*math.sin(d0)*math.sin(c))
    return (math.degrees(ra)%360, math.degrees(dec))
random.seed(3); worst=0
for _ in range(5000):
    ra0=random.uniform(0,360); dec0=random.uniform(-85,85); fov=random.choice([0.02,1,20,100])
    px=random.uniform(0,1080); py=random.uniform(0,2400)
    ra,dec=unproject(ra0,dec0,fov,px,py,1080,2400)
    q=project(ra0,dec0,fov,ra,dec,1080,2400)
    assert q is not None
    worst=max(worst,abs(q[0]-px),abs(q[1]-py))
print("project/unproject worst pixel error: %.2e"%worst)

def target_order(fov,h,W=512,maxo=9,mino=0,ratio=1.0):
    px=2*math.tan(fov*D2R/2)/h
    k=math.ceil(math.log2(math.sqrt(math.pi/3)/(W*px*ratio)))
    lower=max(mino,min(3,maxo))
    return max(lower,min(k,maxo))
for fov in (120,40,10,2,0.5,0.05): print("fov",fov,"-> order",target_order(fov,2400))

def visible(ra0,dec0,fov,w,h,order):
    px=2*math.tan(fov*D2R/2)/h
    tile=math.sqrt(4*math.pi/(12*4**order))
    step=min(160,max(24,tile/px*0.4))
    while (w/step+3)*(h/step+3)>4000: step*=1.25
    seen={}
    y=-step
    while y<=h+step:
        x=-step
        while x<=w+step:
            ra,dec=unproject(ra0,dec0,fov,x,y,w,h)
            k=ang_to_nested(order,math.sin(dec*D2R),ra*D2R)
            d=math.hypot(x-w/2,y-h/2)
            if k not in seen or d<seen[k]: seen[k]=d
            x+=step
        y+=step
    return sorted(seen,key=seen.get)
for fov in (40,2,0.5):
    o=target_order(fov,2400)
    t=visible(83.82,-5.39,fov,1080,2400,o)
    print("fov",fov,"order",o,"tiles",len(t))
# brute force check: every pixel-grid point's tile must be in the sampled set
o=target_order(2,2400); vis=set(visible(83.82,-5.39,2,1080,2400,o)); miss=0
for _ in range(20000):
    px=random.uniform(0,1080); py=random.uniform(0,2400)
    ra,dec=unproject(83.82,-5.39,2,px,py,1080,2400)
    if ang_to_nested(o,math.sin(dec*D2R),ra*D2R) not in vis: miss+=1
print("screen points whose tile was missed by sampling:",miss)
