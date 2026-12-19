"""Python mirror of FlyTo.kt used to sanity-check the math (the assistant cannot compile Kotlin)."""
import math
D=math.pi/180
def uv(ra,dec): return [math.cos(dec*D)*math.cos(ra*D), math.cos(dec*D)*math.sin(ra*D), math.sin(dec*D)]
def smoother(t): return t*t*t*(t*(t*6-15)+10)
def fly(ra0,dec0,f0,ra1,dec1,f1,t):
    v0,v1=uv(ra0,dec0),uv(ra1,dec1)
    d=math.acos(max(-1,min(1,sum(a*b for a,b in zip(v0,v1)))))
    peak=max(max(f0,f1),min(math.degrees(d)*1.5,160))
    extra=math.log(peak)-(math.log(f0)+math.log(f1))/2
    e=smoother(t)
    fov=math.exp((1-e)*math.log(f0)+e*math.log(f1)+math.sin(math.pi*e)*extra)
    if d<1e-9: v=v1
    else:
        s=math.sin(d); wa=math.sin((1-e)*d)/s; wb=math.sin(e*d)/s
        v=[wa*a+wb*b for a,b in zip(v0,v1)]
    return (math.degrees(math.atan2(v[1],v[0]))%360, math.degrees(math.asin(v[2])), fov)
if __name__=="__main__":
    a=fly(83.82,-5.39,40,10.68,41.27,3,0); b=fly(83.82,-5.39,40,10.68,41.27,3,1-1e-12)
    print("start",a); print("end",b); print("mid",fly(83.82,-5.39,40,10.68,41.27,3,.5))
    print("equator decs",[round(fly(0,0,30,90,0,30,i/10)[1],12) for i in range(11)])
    print("wrap mid ra",fly(350,0,30,10,0,30,.5)[0])
    fovs=[fly(83.82,-5.39,40,10.68,41.27,3,i/20)[2] for i in range(21)]
    print("max fov",max(fovs))
