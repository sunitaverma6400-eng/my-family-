import numpy as np, re, sys
from glblib import *
js,b=load('/mnt/user-data/uploads/cyber_girl.glb'); N=js['nodes']
sk=js['skins'][1]; J=sk['joints']
def base(n): return re.sub(r'_\d+$','',n.replace('prefix_',''))
byBase={}
for j in J: byBase.setdefault(base(N[j]['name']),[]).append(j)
a=js['animations'][0]
tg={}
for c in a['channels']:
    n=N[c['target']['node']]['name']; tg.setdefault(base(n),[]).append(c['target']['path'])
miss=[k for k in tg if k not in byBase or len(byBase[k])!=1]
print('anim bases',len(tg),'missing/ambiguous',miss[:10])
print('paths per base sample',list(tg.items())[:4])
# parent map and world of skin1 at rest
par={}
for i,n in enumerate(N):
    for c in n.get('children',[]): par[c]=i
def local(i,rot=None):
    n=N[i];T=np.eye(4)
    if 'matrix' in n: return np.array(n['matrix']).reshape(4,4).T
    R=q2m(rot if rot is not None else n.get('rotation',[0,0,0,1]))
    T[:3,:3]=R*np.array(n.get('scale',[1,1,1]));T[:3,3]=n.get('translation',[0,0,0]);return T
def world(i,ov={}):
    m=local(i,ov.get(i));p=par.get(i)
    return world(p,ov)@m if p is not None else m
ibm=acc(js,b,sk['inverseBindMatrices']).reshape(-1,4,4).transpose(0,2,1)
def skinned(mesh_node,ov={}):
    n=N[mesh_node];m=js['meshes'][n['mesh']];p=m['primitives'][0]
    P=acc(js,b,p['attributes']['POSITION']);Jx=acc(js,b,p['attributes']['JOINTS_0']);Wt=acc(js,b,p['attributes']['WEIGHTS_0']).astype(float)
    if Wt.max()>1.5: Wt/=Wt.sum(1,keepdims=True)
    M=np.stack([world(j,ov)@ibm[k] for k,j in enumerate(J)])
    Ph=np.c_[P,np.ones(len(P))];out=np.zeros((len(P),3))
    for k in range(4): out+=Wt[:,k:k+1]*np.einsum('nij,nj->ni',M[Jx[:,k]],Ph)[:,:3]
    # mesh node world is applied by the engine too (skinned meshes ignore mesh node transform per glTF spec) -> use ancestors of skeleton root
    return out
if __name__=='__main__':
    for mn in (125,126,224,226,228,230):
        s=skinned(mn);print(mn,'skinned bounds',s.min(0).round(1),s.max(0).round(1))
    hd=[j for j in J if N[j]['name']=='head_0126'][0]
    print('head world pos',world(hd)[:3,3].round(1),'axes',world(hd)[:3,:3].round(2).tolist())
