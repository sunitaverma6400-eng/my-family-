import numpy as np, io, os
from glblib import *
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
js,b=load('/mnt/user-data/uploads/robot_girl_with_hair_wires.glb');N=js['nodes']
def wm(i):
    n=N[i];return np.array(n['matrix']).reshape(4,4).T if 'matrix' in n else np.eye(4)
par={c:i for i,n in enumerate(N) for c in n.get('children',[])}
def world(i): return (world(par[i])@wm(i)) if i in par else wm(i)
mesh_node={n['mesh']:i for i,n in enumerate(N) if 'mesh' in n}
def get(mi):
    p=js['meshes'][mi]['primitives'][0];at=p['attributes'];M=world(mesh_node[mi])
    P=acc(js,b,at['POSITION']).astype(np.float64);Pw=(np.c_[P,np.ones(len(P))]@M.T)[:,:3]
    Nr=acc(js,b,at['NORMAL']).astype(np.float64);Nw=Nr@np.linalg.inv(M[:3,:3])  # normal matrix (inverse-transpose applied on row vectors)
    Nw/=np.linalg.norm(Nw,axis=1,keepdims=True)+1e-12
    UV=acc(js,b,at['TEXCOORD_0']).astype(np.float32) if 'TEXCOORD_0' in at else None
    I=acc(js,b,p['indices']).reshape(-1,3).astype(np.int64)
    return Pw,Nw,UV,I,p.get('material')
def compact(P,Nm,UV,I):
    u,inv=np.unique(I.ravel(),return_inverse=True)
    return P[u],Nm[u],(UV[u] if UV is not None else None),inv.reshape(-1,3)
def cluster_decimate(P,Nm,UV,I,target):
    lo,hi=P.min(0),P.max(0);ext=(hi-lo).max()
    def run(cell):
        k=np.floor((P-lo)/cell).astype(np.int64);key=k[:,0]*4000003+k[:,1]*2003+k[:,2]
        _,cid=np.unique(key,return_inverse=True);cen=np.zeros((cid.max()+1,3));cnt=np.bincount(cid)
        for a in range(3): cen[:,a]=np.bincount(cid,P[:,a])/cnt
        d=((P-cen[cid])**2).sum(1);o=np.lexsort((d,cid));first=np.r_[True,cid[o][1:]!=cid[o][:-1]];rep=np.empty(cid.max()+1,np.int64);rep[cid[o][first]]=o[first]
        R=rep[cid][I];ok=(R[:,0]!=R[:,1])&(R[:,1]!=R[:,2])&(R[:,0]!=R[:,2]);return R[ok]
    a,c=ext/4000,ext/6
    for _ in range(18):
        m=(a*c)**.5;T=run(m)
        if len(T)>target: a=m
        else: c=m
    T=run(c);return compact(P,Nm,UV,T)
def strand_subset(P,Nm,UV,I,budget,seed=1):
    n=len(P);e=np.r_[I[:,[0,1]],I[:,[1,2]]];g=coo_matrix((np.ones(len(e)),(e[:,0],e[:,1])),shape=(n,n))
    k,lab=connected_components(g,directed=False);tl=lab[I[:,0]];cnt=np.bincount(tl,minlength=k)
    rng=np.random.default_rng(seed);order=rng.permutation(k);order=order[cnt[order]>0];keep=np.zeros(k,bool);tot=0
    for c in order:
        if tot+cnt[c]>budget: continue
        keep[c]=True;tot+=cnt[c]
    return compact(P,Nm,UV,I[keep[tl]]),k
# ---- gather parts (world-baked)
wires=[get(i) for i in range(8)];face=[get(8),get(9)];lines=get(10);metall=get(11);eyeO=get(12);eyeI=get(13)
def cat(parts):
    P=[];Nm=[];I=[];off=0;UV=[]
    for p in parts:
        P.append(p[0]);Nm.append(p[1]);I.append(p[3]+off);off+=len(p[0]);UV.append(p[2])
    return np.vstack(P),np.vstack(Nm),(np.vstack(UV) if all(u is not None for u in UV) else None),np.vstack(I)
fP,fN,fU,fI=cat(face);print('face tris before',len(fI))
face_d=cluster_decimate(fP,fN,None,fI,60000);print('face after',len(face_d[3]))
wsel=[];ncomp=0
for k,w in enumerate(wires):
    (sel,kc)=strand_subset(w[0],w[1],None,w[3],3300,seed=k+3);wsel.append(sel+(None,));ncomp+=kc
wP,wN,_,wI=cat([(s[0],s[1],None,s[3]) for s in wsel]);print('wires strands total',ncomp,'tris',len(wI))
(ln,_k)=strand_subset(lines[0],lines[1],None,lines[3],15000,seed=9);print('lines tris',len(ln[3]))
# ---- pivot = neck: centre-x, bottom of face, mid z
pivot=np.array([0.0,fP[:,1].min()+0.35,np.median(fP[:,2])]);print('pivot',pivot.round(2))
# which way is the face looking? eyes sit in front of the head centre
eyeC=eyeI[0].mean(0);headC=np.median(fP,axis=0);print('eye',eyeC.round(2),'head centre',headC.round(2));FRONT=1.0 if eyeC[2]>headC[2] else -1.0
# ---- textures for eyes (inner)
def tex_of(mi,key):
    m=js['materials'][mi];t=m['pbrMetallicRoughness'].get(key) if key!='normal' else m.get('normalTexture');return js['textures'][t['index']]['source'] if t else None
W_=W();images=[];textures=[]
def addtex(src,size):
    raw=jpeg(Image.open(io.BytesIO(image_bytes(js,b,src))),size,85);images.append({'bufferView':W_.blob(raw),'mimeType':'image/jpeg'});textures.append({'source':len(images)-1,'sampler':0});return len(textures)-1
def mat(mi,tx=None):
    o=js['materials'][mi];pb=o['pbrMetallicRoughness'];m={'name':o.get('name'),'pbrMetallicRoughness':{'baseColorFactor':pb.get('baseColorFactor',[1,1,1,1]),'metallicFactor':pb.get('metallicFactor',0.0),'roughnessFactor':pb.get('roughnessFactor',.6)}}
    for k in('alphaMode','doubleSided'):
        if k in o: m[k]=o[k]
    ef=o.get('emissiveFactor');st=o.get('extensions',{}).get('KHR_materials_emissive_strength',{}).get('emissiveStrength',1.0)
    if ef: m['emissiveFactor']=[x*st for x in ef]   # strength baked in (>1 allowed by the engine) so the red face-lines glow like the original
    if tx:
        m['pbrMetallicRoughness']['baseColorTexture']={'index':tx[0]}
        if len(tx)>1: m['normalTexture']={'index':tx[1]}
    return m
eye_tx=(addtex(tex_of(5,'baseColorTexture'),512),addtex(tex_of(5,'normal'),512))
mats=[mat(0),mat(1),mat(2),mat(3),mat(4),mat(5,eye_tx)]
print('materials alpha',[m.get('alphaMode') for m in mats],'factors',[m['pbrMetallicRoughness']['baseColorFactor'] for m in mats[:5]])
def prim(P,Nm,UV,I,mi):
    P=(P-pivot).astype(np.float32);A={'POSITION':W_.arr(P,'VEC3',5126,34962,True),'NORMAL':W_.arr(Nm.astype(np.float32),'VEC3',5126,34962)}
    if UV is not None: A['TEXCOORD_0']=W_.arr(UV,'VEC2',5126,34962)
    return {'attributes':A,'indices':W_.arr(I.astype(np.uint32).reshape(-1,1),'SCALAR',5125,34963),'material':mi}
meshes=[{'primitives':[prim(wP,wN,None,wI,0)]},{'primitives':[prim(*face_d[:2],None,face_d[3],1),prim(ln[0],ln[1],None,ln[3],2),prim(metall[0],metall[1],None,metall[3],3),prim(eyeO[0],eyeO[1],eyeO[2],eyeO[3],4),prim(eyeI[0],eyeI[1],eyeI[2],eyeI[3],5)]}]
nodes=[{'name':'root','children':[1,2]},{'name':'neck_wires','translation':[float(x) for x in pivot],'mesh':0},{'name':'neck_head','translation':[float(x) for x in pivot],'mesh':1}]
# ---- animations (rotations about the neck): axes X nod, Y turn, Z tilt
def Q(ax,a): return qaxis(ax,a)
def comp(*qs):
    r=np.array([0,0,0,1.0])
    for q in qs: r=qmul(r,q)
    return r
S=np.sin;P2=2*np.pi
def track(fn,dur,fps=15):
    ts=np.arange(0,dur+1e-6,1/fps);hq=[];wq=[]
    for t in ts:
        h,w=fn(t);hq.append(h);wq.append(w)
    return ts,np.array(hq),np.array(wq)
def IDLE(t):
    p=P2*t/8;return comp(Q((0,1,0),.05*S(p)),Q((1,0,0),.012*S(p*2))),comp(Q((0,1,0),.05*S(p-.6)),Q((1,0,0),.025*S(p*2-.8)),Q((0,0,1),.03*S(p-.4)))
def TALK(t):
    p=P2*t/2.4;n=FRONT*(.055*S(p*3+.4)+.03*S(p*5));return comp(Q((1,0,0),n),Q((0,1,0),.09*S(p)),Q((0,0,1),.03*S(p*2))),comp(Q((1,0,0),n*1.4),Q((0,1,0),.09*S(p-.9)),Q((0,0,1),.07*S(p*3-1.2)))
def WORK(t):
    p=P2*t/1.6;d=FRONT*(.16+.02*S(p));return comp(Q((1,0,0),d),Q((0,1,0),.14*S(p))),comp(Q((1,0,0),d*1.2),Q((0,1,0),.14*S(p-1.0)),Q((0,0,1),.05*S(p*2)))
anims=[]
for name,fn,dur in(('Idle',IDLE,8.0),('Talk',TALK,2.4),('Work',WORK,1.6)):
    ts,hq,wq=track(fn,dur);i=W_.arr(ts.astype(np.float32).reshape(-1,1),'SCALAR',5126,None,True)
    anims.append({'name':name,'samplers':[{'input':i,'output':W_.arr(hq.astype(np.float32),'VEC4',5126),'interpolation':'LINEAR'},{'input':i,'output':W_.arr(wq.astype(np.float32),'VEC4',5126),'interpolation':'LINEAR'}],
                  'channels':[{'sampler':0,'target':{'node':2,'path':'rotation'}},{'sampler':1,'target':{'node':1,'path':'rotation'}}]})
out={'asset':{'version':'2.0','generator':'stark-m22f'},'scene':0,'scenes':[{'nodes':[0]}],'nodes':nodes,'meshes':meshes,'materials':mats,'textures':textures,'images':images,
     'samplers':[{'magFilter':9729,'minFilter':9987,'wrapS':10497,'wrapT':10497}],'animations':anims}
os.makedirs('out',exist_ok=True);W_.save(out,'out/friday.glb');print('friday.glb',os.path.getsize('out/friday.glb')//1024,'KB')
