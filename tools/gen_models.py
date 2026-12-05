import math, json, struct, os
M=math
def sphere(r=1,n=24,top=M.pi):
    v=[];t=[]
    for i in range(n+1):
        a=top*i/n
        for j in range(n*2+1):
            b=2*M.pi*j/(n*2); v.append((r*M.sin(a)*M.cos(b),r*M.cos(a),r*M.sin(a)*M.sin(b)))
    w=n*2+1
    for i in range(n):
        for j in range(n*2):
            p=i*w+j; t+= [(p,p+w,p+1),(p+1,p+w,p+w+1)]
    return v,t,True
def torus(R=1,r=.08,n=48,m=12,arc=2*M.pi,a0=0):
    v=[];t=[]
    for i in range(n+1):
        a=a0+arc*i/n
        for j in range(m):
            b=2*M.pi*j/m; q=R+r*M.cos(b); v.append((q*M.cos(a),r*M.sin(b),q*M.sin(a)))
    for i in range(n):
        for j in range(m):
            p=i*m+j; q=i*m+(j+1)%m; t+=[(p,p+m,q),(q,p+m,q+m)]
    return v,t,True
def cyl(r0=.1,r1=.1,h=1,n=20):
    v=[];t=[]
    for i in range(n):
        b=2*M.pi*i/n; c,s=M.cos(b),M.sin(b); v+=[(r0*c,-h/2,r0*s),(r1*c,h/2,r1*s)]
    for i in range(n):
        a=2*i;b=(2*i+2)%(2*n); t+=[(a,b,a+1),(a+1,b,b+1)]
    return v,t,True
def box(x,y,z):
    x/=2;y/=2;z/=2
    P=[(-x,-y,-z),(x,-y,-z),(x,y,-z),(-x,y,-z),(-x,-y,z),(x,-y,z),(x,y,z),(-x,y,z)]
    F=[(0,2,1),(0,3,2),(4,5,6),(4,6,7),(0,1,5),(0,5,4),(2,3,7),(2,7,6),(1,2,6),(1,6,5),(0,4,7),(0,7,3)]
    return P,F,False
def bipyr(n=6,r=.5,h=1,belt=.0):
    v=[(0,h,0),(0,-h*(1-belt),0)];t=[]
    for i in range(n):
        b=2*M.pi*i/n; v.append((r*M.cos(b),belt*h*0,r*M.sin(b)))
    for i in range(n):
        a=2+i;b=2+(i+1)%n; t+=[(0,b,a),(1,a,b)]
    return v,t,False
def prism(poly,d=.3):
    n=len(poly);cx=sum(p[0] for p in poly)/n;cy=sum(p[1] for p in poly)/n
    v=[(cx,cy,d/2),(cx,cy,-d/2)]+[(x,y,d/2) for x,y in poly]+[(x,y,-d/2) for x,y in poly];t=[]
    for i in range(n):
        j=(i+1)%n; t+=[(0,2+i,2+j),(1,2+n+j,2+n+i),(2+i,2+n+i,2+n+j),(2+i,2+n+j,2+j)]
    return v,t,False
def xf(m,s=(1,1,1),rx=0,ry=0,rz=0,tr=(0,0,0)):
    v,t,sm=m;o=[]
    for x,y,z in v:
        x,y,z=x*s[0],y*s[1],z*s[2]
        y,z=y*M.cos(rx)-z*M.sin(rx),y*M.sin(rx)+z*M.cos(rx)
        x,z=x*M.cos(ry)+z*M.sin(ry),-x*M.sin(ry)+z*M.cos(ry)
        x,y=x*M.cos(rz)-y*M.sin(rz),x*M.sin(rz)+y*M.cos(rz)
        o.append((x+tr[0],y+tr[1],z+tr[2]))
    return o,t,sm
def merge(ms):
    V=[];T=[];sm=ms[0][2]
    for v,t,_ in ms:
        k=len(V);V+=v;T+=[(a+k,b+k,c+k) for a,b,c in t]
    return V,T,sm
def finish(m):
    v,t,sm=m
    if not sm:  # flat shading: unshare vertices
        V=[];T=[]
        for a,b,c in t: k=len(V);V+=[v[a],v[b],v[c]];T.append((k,k+1,k+2))
        v,t=V,T
    N=[[0,0,0] for _ in v]
    key={}
    for a,b,c in t:
        A,B,C=v[a],v[b],v[c];u=[B[i]-A[i] for i in range(3)];w=[C[i]-A[i] for i in range(3)]
        n=[u[1]*w[2]-u[2]*w[1],u[2]*w[0]-u[0]*w[2],u[0]*w[1]-u[1]*w[0]]
        for i in (a,b,c):
            k=tuple(round(x,4) for x in v[i]) if sm else i
            key.setdefault(k,[0,0,0]);
            for q in range(3): key[k][q]+=n[q]
    out=[]
    for i,p in enumerate(v):
        k=tuple(round(x,4) for x in p) if sm else i;n=key[k];l=M.sqrt(sum(x*x for x in n)) or 1;out.append([x/l for x in n])
    return v,out,t
def hexc(h): return [int(h[i:i+2],16)/255 for i in (1,3,5)]
def glb(path,parts,accent):
    a=hexc(accent)
    mats=[{"name":"metal","pbrMetallicRoughness":{"baseColorFactor":[.07,.08,.1,1],"metallicFactor":.9,"roughnessFactor":.28}},
          {"name":"glow","pbrMetallicRoughness":{"baseColorFactor":a+[1],"metallicFactor":.25,"roughnessFactor":.35},"emissiveFactor":[x*.9 for x in a]},
          {"name":"glass","pbrMetallicRoughness":{"baseColorFactor":[a[0]*.6+.3,a[1]*.6+.3,a[2]*.6+.3,1],"metallicFactor":.1,"roughnessFactor":.08},"emissiveFactor":[x*.25 for x in a]}]
    bin=b"";bv=[];ac=[];prims=[]
    for mesh,mi in parts:
        v,n,t=finish(mesh)
        def add(data,fmt,target):
            nonlocal bin
            while len(bin)%4: bin+=b"\0"
            off=len(bin);raw=b"".join(struct.pack(fmt,*d) if isinstance(d,(list,tuple)) else struct.pack(fmt,d) for d in data);bin+=raw
            bv.append({"buffer":0,"byteOffset":off,"byteLength":len(raw),"target":target});return len(bv)-1
        pv=add(v,"<3f",34962);nv=add(n,"<3f",34962);iv=add([i for tr in t for i in tr],"<I",34963)
        mn=[min(p[i] for p in v) for i in range(3)];mx=[max(p[i] for p in v) for i in range(3)]
        ac+=[{"bufferView":pv,"componentType":5126,"count":len(v),"type":"VEC3","min":mn,"max":mx},
             {"bufferView":nv,"componentType":5126,"count":len(n),"type":"VEC3"},
             {"bufferView":iv,"componentType":5125,"count":len(t)*3,"type":"SCALAR"}]
        k=len(ac)-3;prims.append({"attributes":{"POSITION":k,"NORMAL":k+1},"indices":k+2,"material":mi})
    while len(bin)%4: bin+=b"\0"
    js={"asset":{"version":"2.0","generator":"stark-m22c"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
        "meshes":[{"primitives":prims}],"materials":mats,"accessors":ac,"bufferViews":bv,"buffers":[{"byteLength":len(bin)}]}
    j=json.dumps(js,separators=(",",":")).encode()
    while len(j)%4: j+=b" "
    d=struct.pack("<III",0x46546C67,2,12+8+len(j)+8+len(bin))+struct.pack("<II",len(j),0x4E4F534A)+j+struct.pack("<II",len(bin),0x004E4942)+bin
    open(path,"wb").write(d)
P=M.pi
models={}
# JARVIS: dark globe core + 3 glowing orbit rings + bright core
models["jarvis"]=("#2D9CFF",[(sphere(.8,20),0),(sphere(.35,14),1)]+[(xf(torus(1.15,.035),rx=a,rz=b),1) for a,b in((0,0),(P/3,.4),(-P/3,-.4))]+[(xf(torus(1.5,.02),rx=P/2),2)])
# FRIDAY: three rings + equaliser bars
models["friday"]=("#1DE9D6",[(torus(1.2,.06),1),(xf(torus(.9,.05),rx=P/2.6),2),(torus(.6,.04),1)]+[(xf(box(.16,h,.16),tr=(x,h/2-.3,0)),1) for x,h in((-.35,.5),(-.12,.9),(.12,.7),(.35,1.1))]+[(cyl(1.3,1.3,.06,48),0)])
# ULTRON: big red gem + thorn crown + ring
models["ultron"]=("#E53935",[(xf(bipyr(5,.8,1.2),),1),(xf(bipyr(5,.55,.8),ry=.3,tr=(0,0,0)),2)]+[(xf(bipyr(3,.08,.5),rz=P/2,ry=a,tr=(1.15*M.cos(a),0,1.15*M.sin(a))),0) for a in [2*P*i/8 for i in range(8)]]+[(xf(torus(1.15,.03),rx=0),1)])
# VISION: tall faceted crystal + floating shards
models["vision"]=("#8E5BFF",[(xf(bipyr(6,.55,1.5)),2),(xf(bipyr(6,.3,.9),ry=.5),1)]+[(xf(bipyr(4,.12,.3),rx=.5*i,tr=(.9*M.cos(i*2.1),.5*M.sin(i*1.7),.9*M.sin(i*2.1))),1) for i in range(5)]+[(xf(torus(1.0,.025),rx=P/2.4),1)])
# KAREN: lotus, 3 petal rings + glowing seed
def lotus():
    ps=[]
    for layer,(n,r,tilt,sz,mi) in enumerate([(8,.85,1.05,1,2),(6,.6,.8,.85,1),(5,.35,.5,.7,2)]):
        for i in range(n):
            a=2*P*i/n+layer*.3;ps.append((xf(bipyr(4,.22*sz,.55*sz),s=(1,1,.35),ry=-a,rz=-tilt*.0,tr=(0,0,0)),mi))
    return ps
pet=[]
for layer,(n,r,tilt,sz,mi) in enumerate([(8,.8,.9,1,2),(6,.55,.6,.85,1),(5,.3,.3,.7,2)]):
    for i in range(n):
        a=2*P*i/n+layer*.3
        m=xf(bipyr(4,.2*sz,.6*sz),s=(1,1,.35),rz=-(P/2-tilt),tr=(0,.0,0));m=xf(m,tr=(r*.6,.3*layer*.5,0));m=xf(m,ry=a);pet.append((m,mi))
models["karen"]=("#FF3D9A",pet+[(sphere(.18,10),1),(cyl(1.1,1.1,.05,40),0)])
# DUM-E: helmet dome + visor + ear caps
models["dume"]=("#FFB300",[(sphere(.9,20,P/2),0),(xf(cyl(.9,.9,.5,32),tr=(0,-.25,0)),0),(xf(box(1.3,.34,.3),tr=(0,0,.78)),1),(xf(cyl(.28,.28,.2,20),rz=P/2,tr=(.95,-.1,0)),1),(xf(cyl(.28,.28,.2,20),rz=P/2,tr=(-.95,-.1,0)),1),(xf(torus(.9,.04),tr=(0,-.5,0)),1)])
# U: U-shaped letter inside a ring
models["u"]=("#3DDC4F",[(xf(torus(.55,.14,32,12,P,P)),1),(xf(cyl(.14,.14,.9,16),tr=(-.55,.45,0)),1),(xf(cyl(.14,.14,.9,16),tr=(.55,.45,0)),1),(xf(torus(1.25,.04),rx=P/2.5),2),(xf(torus(1.0,.03),rx=-P/2.5),2)])
# EDITH: shield + padlock + ring
sh=[(-.75,.85),(.75,.85),(.78,.1),(0,-1),(-.78,.1)]
models["edith"]=("#C8D0DA",[(prism(sh,.3),0),(xf(prism([(x*.82,y*.82+.03) for x,y in sh],.1),tr=(0,0,.18)),2),(xf(box(.5,.4,.12),tr=(0,-.05,.27)),1),(xf(torus(.17,.04,20,10,P,0),rx=0,tr=(0,.15,.27)),1),(xf(torus(1.3,.03),rx=P/2.3),1)])
os.makedirs("out",exist_ok=True)
for k,(c,parts) in models.items():
    glb(f"out/{k}.glb",parts,c);print(k,os.path.getsize(f"out/{k}.glb"))
