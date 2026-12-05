import math,json,struct,os,sys,io,contextlib
with contextlib.redirect_stdout(io.StringIO()):
    import gen
from gen import *
P=math.pi
def ell(rx,ry,rz,tr=(0,0,0),n=12,flat=False,rz_=0,rx_=0):
    v,t,_=sphere(1,n); return xf((v,t,not flat),s=(rx,ry,rz),rz=rz_,rx=rx_,tr=tr)
def ring(rx,rz,y,x=0,r=.012):
    return xf(torus(1,r,36,5),s=(rx,1,rz),tr=(x,y,0))
def body(sc=(1,1,1),shoulder=1.0,head=1.0,flat=False):
    n=6 if flat else 12
    G=[];L=[]   # glass parts, line parts
    G.append(ell(.17*head,.22*head,.19*head,(0,1.02,0),n,flat))                 # head
    G.append(xf(cyl(.07,.08,.16,14),tr=(0,.78,0)))                              # neck
    G.append(ell(.34*shoulder,.36,.2,(0,.52,0),n,flat))                         # chest
    G.append(ell(.25,.2,.16,(0,.18,0),n,flat))                                  # abdomen
    G.append(ell(.28,.15,.18,(0,-.05,0),n,flat))                                # pelvis
    for s in(-1,1):
        x=s*.47*shoulder
        G.append(ell(.085,.26,.085,(x,.36,0),n,flat,rz_=s*.12))                 # upper arm
        G.append(ell(.07,.25,.07,(x+s*.07,.02,0),n,flat,rz_=s*.08))             # forearm
        G.append(ell(.06,.09,.04,(x+s*.1,-.22,0),n,flat))                       # hand
        G.append(ell(.14,.4,.14,(s*.15,-.55,0),n,flat))                         # thigh
        G.append(ell(.1,.4,.1,(s*.15,-1.0,0),n,flat))                           # shin
        G.append(ell(.09,.05,.17,(s*.15,-1.4,.07),n,flat))                      # foot
        for y in(.4,.28):L.append(ring(.085,.085,y,x+s*.03-s*0.0))
        L.append(ring(.1,.1,-.4,s*.15)); L.append(ring(.12,.12,-.7,s*.15)); L.append(ring(.09,.09,-1.1,s*.15))
    for y,rx,rz in((.7,.3,.18),(.55,.34,.2),(.4,.31,.18),(.25,.25,.16),(.1,.25,.16),(-.05,.27,.17)):
        L.append(ring(rx*shoulder if y>.3 else rx,rz,y))
    L.append(xf(torus(1,.012,36,5),s=(.17*head,1,.19*head),tr=(0,1.0,0)))
    # centre spine line
    L.append(xf(cyl(.008,.008,1.0,6),tr=(0,.45,.19)))
    return G,L
def build(cid,acc):
    G,L=[],[]; extra=[]
    flat=cid=="vision"
    sc=1
    if cid=="ultron": G,L=body(shoulder=1.25,flat=False); extra+=[(xf(bipyr(3,.05,.28),rz=0,ry=a,tr=(.18*math.cos(a),1.3,.18*math.sin(a))),1) for a in [2*P*i/7 for i in range(7)]]
    elif cid=="vision": G,L=body(flat=True)
    elif cid in("u","dume"): G,L=body(head=1.7)
    else: G,L=body(shoulder=1.0 if cid!="karen" else .9)
    parts=[(m,0) for m in G]+[(m,1) for m in L]
    eyes=[(ell(.03,.018,.02,(s*.07,1.04,.17),8),2) for s in(-1,1)]+[(ell(.07,.07,.05,(0,.55,.19),12),2)]
    plat=[(xf(torus(r,.015,48,5),tr=(0,-1.47,0)),1) for r in(.55,.8,1.05)]+[(xf(cyl(.5,.5,.02,40),tr=(0,-1.47,0)),0)]
    if cid=="jarvis" or cid=="friday": extra+=[(xf(torus(.65,.02,48,6),rx=P/2.2,tr=(0,.55,-.28)),1)]
    if cid=="karen":
        for s in(-1,1):
            for i in range(5):
                extra.append((xf(bipyr(4,.1,.55-i*.06),s=(1,1,.25),rz=s*(1.25+i*.14),tr=(s*(.35+i*.12),.55-i*.12+.1,-.15)),0))
    if cid=="edith": extra+=[(xf(prism([(-.14,.12),(.14,.12),(.15,-.02),(0,-.17),(-.15,-.02)],.05),tr=(0,.55,.21)),2)]
    return parts+eyes+plat+extra
def glbA(path,parts,accent):
    a=hexc(accent)
    mats=[{"name":"holo","pbrMetallicRoughness":{"baseColorFactor":[a[0]*.5,a[1]*.5,a[2]*.5,.34],"metallicFactor":0,"roughnessFactor":.1},"emissiveFactor":[x*.38 for x in a],"alphaMode":"BLEND","doubleSided":True},
          {"name":"lines","pbrMetallicRoughness":{"baseColorFactor":a+[1],"metallicFactor":0,"roughnessFactor":.4},"emissiveFactor":[min(1,x*1.1) for x in a]},
          {"name":"core","pbrMetallicRoughness":{"baseColorFactor":[1,1,1,1],"metallicFactor":0,"roughnessFactor":.3},"emissiveFactor":[min(1,x*.6+.5) for x in a]}]
    bin=b"";bv=[];ac=[];prims=[]
    def add(data,fmt,target):
        nonlocal bin
        while len(bin)%4: bin+=b"\0"
        off=len(bin);raw=b"".join(struct.pack(fmt,*d) if isinstance(d,(list,tuple)) else struct.pack(fmt,d) for d in data);bin+=raw
        bv.append({"buffer":0,"byteOffset":off,"byteLength":len(raw),"target":target});return len(bv)-1
    # one primitive per material (merged) keeps the file small
    for mi in(0,1,2):
        ms=[m for m,k in parts if k==mi]
        if not ms: continue
        v,n,t=finish(merge([(a_,b_,c_) for a_,b_,c_ in ms]))
        pv=add(v,"<3f",34962);nv=add(n,"<3f",34962);iv=add([i for tr in t for i in tr],"<I",34963)
        mn=[min(p[i] for p in v) for i in range(3)];mx=[max(p[i] for p in v) for i in range(3)]
        ac+=[{"bufferView":pv,"componentType":5126,"count":len(v),"type":"VEC3","min":mn,"max":mx},{"bufferView":nv,"componentType":5126,"count":len(n),"type":"VEC3"},{"bufferView":iv,"componentType":5125,"count":len(t)*3,"type":"SCALAR"}]
        k=len(ac)-3;prims.append({"attributes":{"POSITION":k,"NORMAL":k+1},"indices":k+2,"material":mi})
    while len(bin)%4: bin+=b"\0"
    js={"asset":{"version":"2.0","generator":"stark-m22e-holo"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":prims}],"materials":mats,"accessors":ac,"bufferViews":bv,"buffers":[{"byteLength":len(bin)}]}
    j=json.dumps(js,separators=(",",":")).encode()
    while len(j)%4: j+=b" "
    open(path,"wb").write(struct.pack("<III",0x46546C67,2,12+8+len(j)+8+len(bin))+struct.pack("<II",len(j),0x4E4F534A)+j+struct.pack("<II",len(bin),0x004E4942)+bin)
cols={"jarvis":"#2D9CFF","friday":"#1DE9D6","ultron":"#FF2A2A","vision":"#8E5BFF","karen":"#FF3D9A","dume":"#FFB300","u":"#3DDC4F","edith":"#C8D0DA"}
os.makedirs("hum",exist_ok=True)
for k,c in cols.items():
    glbA(f"hum/{k}.glb",build(k,c),c);print(k,os.path.getsize(f"hum/{k}.glb")//1024,"KB")
