import struct, json, io, numpy as np
from PIL import Image
CT={5120:np.int8,5121:np.uint8,5122:np.int16,5123:np.uint16,5125:np.uint32,5126:np.float32}
NC={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}
def load(path):
    d=open(path,'rb').read(); jl=struct.unpack('<I',d[12:16])[0]
    js=json.loads(d[20:20+jl]); bl=struct.unpack('<I',d[20+jl:24+jl])[0]
    return js,d[28+jl:28+jl+bl]
def acc(js,b,i):
    a=js['accessors'][i]; v=js['bufferViews'][a['bufferView']]; n=NC[a['type']]; dt=np.dtype(CT[a['componentType']])
    off=v.get('byteOffset',0)+a.get('byteOffset',0); st=v.get('byteStride',0) or n*dt.itemsize
    if st==n*dt.itemsize: out=np.frombuffer(b,dt,a['count']*n,off).reshape(a['count'],n)
    else: out=np.stack([np.frombuffer(b,dt,n,off+k*st) for k in range(a['count'])])
    return out.copy()
def image_bytes(js,b,i):
    v=js['bufferViews'][js['images'][i]['bufferView']]; o=v.get('byteOffset',0); return b[o:o+v['byteLength']]
class W:
    """Builds a fresh .glb: add arrays/blobs, get accessor/bufferView indices."""
    def __init__(s): s.bin=bytearray(); s.bv=[]; s.ac=[]
    def _pad(s):
        while len(s.bin)%4: s.bin.append(0)
    def blob(s,raw,target=None):
        s._pad(); o=len(s.bin); s.bin+=raw; d={'buffer':0,'byteOffset':o,'byteLength':len(raw)}
        if target: d['target']=target
        s.bv.append(d); return len(s.bv)-1
    def arr(s,a,typ,ctype,target=None,minmax=False):
        a=np.ascontiguousarray(a); bvi=s.blob(a.tobytes(),target)
        d={'bufferView':bvi,'componentType':ctype,'count':int(a.shape[0]),'type':typ}
        if minmax: d['min']=[float(x) for x in a.min(0)]; d['max']=[float(x) for x in a.max(0)]
        s.ac.append(d); return len(s.ac)-1
    def save(s,js,path):
        s._pad(); js=dict(js); js['accessors']=s.ac; js['bufferViews']=s.bv; js['buffers']=[{'byteLength':len(s.bin)}]
        j=json.dumps(js,separators=(',',':')).encode()
        while len(j)%4: j+=b' '
        open(path,'wb').write(struct.pack('<III',0x46546C67,2,28+len(j)+len(s.bin))+struct.pack('<II',len(j),0x4E4F534A)+j+struct.pack('<II',len(s.bin),0x004E4942)+bytes(s.bin))
def jpeg(img,size,q=86):
    im=img.convert('RGB').resize((size,size),Image.LANCZOS); o=io.BytesIO(); im.save(o,'JPEG',quality=q,optimize=True); return o.getvalue()
def qmul(a,b):
    x1,y1,z1,w1=a;x2,y2,z2,w2=b
    return np.array([w1*x2+x1*w2+y1*z2-z1*y2,w1*y2-x1*z2+y1*w2+z1*x2,w1*z2+x1*y2-y1*x2+z1*w2,w1*w2-x1*x2-y1*y2-z1*z2])
def qaxis(ax,ang):
    ax=np.array(ax,float);ax/=np.linalg.norm(ax);s=np.sin(ang/2);return np.array([*(ax*s),np.cos(ang/2)])
def q2m(q):
    x,y,z,w=q;return np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])
def slerp(a,b,t):
    d=np.dot(a,b)
    if d<0: b=-b;d=-d
    if d>.9995: r=a+(b-a)*t; return r/np.linalg.norm(r)
    th=np.arccos(d); return (np.sin((1-t)*th)*a+np.sin(t*th)*b)/np.sin(th)
