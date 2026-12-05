import numpy as np, re, io, json
from glblib import *
from cyber_probe import js,b,N,J,base,byBase,par,world,skinned,ibm,local
src_anim=js['animations'][0]
KEEP_MESH_NODES=[125,126,224,226,228,230]
# ---- which nodes survive: every node that is NOT in the prefix_ skeleton subtree or a set-1 mesh node
skel0=js['skins'][0]['skeleton']; drop=set([8,9,106,108,110,112])
def sub(i):
    out=[i]
    for c in N[i].get('children',[]): out+=sub(c)
    return out
drop|=set(sub(skel0))
keep=[i for i in range(len(N)) if i not in drop]
remap={o:k for k,o in enumerate(keep)}
# ---- materials used by kept meshes (6..11) and textures they use
mats=[6,7,8,9,10,11]
mmap={m:k for k,m in enumerate(mats)}
tex_used=[]
def T(i):
    if i not in tex_used: tex_used.append(i)
    return tex_used.index(i)
W_=W()
newmats=[]
for m in mats:
    o=js['materials'][m];pb=o['pbrMetallicRoughness'];nm={'name':o.get('name'),'pbrMetallicRoughness':{'metallicFactor':pb.get('metallicFactor',0.0),'roughnessFactor':pb.get('roughnessFactor',1.0)}}
    if 'baseColorTexture' in pb: nm['pbrMetallicRoughness']['baseColorTexture']={'index':T(pb['baseColorTexture']['index']),'texCoord':pb['baseColorTexture'].get('texCoord',0)}
    if 'metallicRoughnessTexture' in pb: nm['pbrMetallicRoughness']['metallicRoughnessTexture']={'index':T(pb['metallicRoughnessTexture']['index']),'texCoord':0}
    if 'baseColorFactor' in pb: nm['pbrMetallicRoughness']['baseColorFactor']=pb['baseColorFactor']
    if 'normalTexture' in o: nm['normalTexture']={'index':T(o['normalTexture']['index']),'scale':o['normalTexture'].get('scale',1.0)}
    for k in('alphaMode','doubleSided','emissiveFactor'):
        if k in o: nm[k]=o[k]
    newmats.append(nm)
# which textures are which kind -> size
kind={}
for m in newmats:
    pb=m['pbrMetallicRoughness']
    if 'baseColorTexture' in pb: kind[pb['baseColorTexture']['index']]='b'
    if 'metallicRoughnessTexture' in pb: kind[pb['metallicRoughnessTexture']['index']]='m'
    if 'normalTexture' in m: kind[m['normalTexture']['index']]='n'
images=[];textures=[]
for k,old in enumerate(tex_used):
    srcimg=js['textures'][old]['source'];img=Image.open(io.BytesIO(image_bytes(js,b,srcimg)))
    size={'b':1024,'n':1024,'m':512}[kind[k]]
    raw=jpeg(img,size,88 if kind[k]!='m' else 82)
    images.append({'bufferView':W_.blob(raw),'mimeType':'image/jpeg'});textures.append({'source':k,'sampler':0})
# ---- meshes
meshes=[];mesh_remap={}
for k,mn in enumerate(KEEP_MESH_NODES):
    mi=N[mn]['mesh'];p=js['meshes'][mi]['primitives'][0];at=p['attributes']
    A={'POSITION':W_.arr(acc(js,b,at['POSITION']),'VEC3',5126,34962,True),'NORMAL':W_.arr(acc(js,b,at['NORMAL']),'VEC3',5126,34962),
       'TEXCOORD_0':W_.arr(acc(js,b,at['TEXCOORD_0']),'VEC2',5126,34962),'JOINTS_0':W_.arr(acc(js,b,at['JOINTS_0']).astype(np.uint16),'VEC4',5123,34962),
       'WEIGHTS_0':W_.arr(acc(js,b,at['WEIGHTS_0']).astype(np.float32),'VEC4',5126,34962)}
    if 'TANGENT' in at: A['TANGENT']=W_.arr(acc(js,b,at['TANGENT']),'VEC4',5126,34962)
    idx=W_.arr(acc(js,b,p['indices']).astype(np.uint32).reshape(-1,1),'SCALAR',5125,34963)
    meshes.append({'primitives':[{'attributes':A,'indices':idx,'material':mmap[p['material']]}]});mesh_remap[mi]=k
# ---- skin (only skin 1)
J1=js['skins'][1]['joints']
skin={'joints':[remap[j] for j in J1],'inverseBindMatrices':W_.arr(acc(js,b,js['skins'][1]['inverseBindMatrices']),'MAT4',5126),'skeleton':remap[js['skins'][1]['skeleton']]}
# ---- nodes
nodes=[]
for o in keep:
    n=dict(N[o]);
    if 'children' in n:
        n['children']=[remap[c] for c in n['children'] if c in remap]
        if not n['children']: n.pop('children')
    if 'mesh' in n: n['mesh']=mesh_remap[n['mesh']]; n['skin']=0
    nodes.append(n)
# ---- animations: retarget Idle2 rotations onto skin-1 joints (rotation only: bone lengths stay as rest)
by1={base(N[j]['name']):j for j in J1 if len(byBase[base(N[j]['name'])])==1}
samp=src_anim['samplers'];idle={}
for c in src_anim['channels']:
    if c['target']['path']!='rotation': continue
    bn=base(N[c['target']['node']]['name']);
    if bn not in by1: continue
    s=samp[c['sampler']];idle[by1[bn]]=(acc(js,b,s['input'])[:,0],acc(js,b,s['output']))
dur_idle=max(t[-1] for t,_ in idle.values())
print('idle channels',len(idle),'duration',dur_idle)
def rest(j): return np.array(N[j].get('rotation',[0,0,0,1]),float)
def nm(name):
    for j in J1:
        if N[j]['name']==name: return j
def mk_anim(name,tracks,dur):
    ch=[];sm=[]
    for j,(t,q) in tracks.items():
        i=W_.arr(np.asarray(t,np.float32).reshape(-1,1),'SCALAR',5126,None,True);o=W_.arr(np.asarray(q,np.float32),'VEC4',5126)
        sm.append({'input':i,'output':o,'interpolation':'LINEAR'});ch.append({'sampler':len(sm)-1,'target':{'node':remap[j],'path':'rotation'}})
    return {'name':name,'samplers':sm,'channels':ch}
anims=[mk_anim('Idle',idle,dur_idle)]
import pickle;pickle.dump(dict(J1=J1,keep=keep,remap=remap),open('cyber_state.pkl','wb'))
EXTRA=dict(W=W_,js=js,images=images,textures=textures,materials=newmats,meshes=meshes,skin=skin,nodes=nodes,anims=anims,remap=remap)
