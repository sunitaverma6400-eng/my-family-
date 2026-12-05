import numpy as np
from cyber_build import *
from cyber_probe import world, skinned
nmj={N[j]['name']:j for j in J1}
def G(n): return nmj[n]
base0={j:idle[j][1][0].astype(float) for j in idle}           # frame-0 Idle pose = the standing base
def wpos(j,ov): return world(j,ov)[:3,3]
ov0=dict(base0)
# front direction (horizontal) from ankle->ball
fr=wpos(G('ball_l_0141'),ov0)-wpos(G('foot_l_0140'),ov0) if 'foot_l_0140' in nmj else wpos(G('ball_l_0141'),ov0)-wpos(G('calf_l_0138'),ov0)
fr=np.array([0.,0.,1.]);print('front',fr.round(2))
side=np.cross([0,1,0],fr);side/=np.linalg.norm(side)
def delta(j,ax,ang,ov): o=dict(ov);o[j]=qmul(ov.get(j,rest(j)),qaxis(ax,ang));return o
AX=[(1,0,0),(0,1,0),(0,0,1)]
def best_axis(j,ref,direction,ov,ang=.15):
    """local axis (and sign) whose rotation moves point ref along `direction`"""
    p0=wpos(ref,ov) if isinstance(ref,int) else ref; best=None
    for a in AX:
        for s in(1,-1):
            o=delta(j,a,s*ang,ov);p1=(wpos(ref,o) if isinstance(ref,int) else (world(ref_j,o)@np.append(refoff,1))[:3]) 
            d=np.dot(p1-p0,direction)
            if best is None or d>best[0]: best=(d,a,s)
    return best
# reference points: nose ~ head joint + front*0.09 expressed in head-local coords
head=G('head_0126');Hw=world(head,ov0);refoff=np.linalg.inv(Hw[:3,:3])@(fr*0.09+np.array([0,.03,0]))
def nose(ov): return (world(head,ov)@np.append(refoff,1))[:3]
def axis_for(j,pointfn,direction,ov,ang=.15):
    p0=pointfn(ov);best=None
    for a in AX:
        for s in(1,-1):
            d=np.dot(pointfn(delta(j,a,s*ang,ov))-p0,direction)
            if best is None or d>best[0]: best=(d,a,s)
    return best
hand_r=G('hand_r_0107');hand_l=G('hand_l_086')
nod=axis_for(head,nose,-np.array([0,1,0]),ov0)      # nose DOWN = nod forward
turn=axis_for(head,nose,side,ov0)
tilt=axis_for(head,lambda ov:wpos(head,ov)+world(head,ov)[:3,:3]@np.array([0,.1,0])*0+ (world(head,ov)@np.append(np.array([.08,0,0])*1,1))[:3]-0,np.array([0,1,0]),ov0)
print('head nod axis',nod,'turn',turn)
def ax_sw(j,hand,dirn): return axis_for(j,lambda ov:wpos(hand,ov),dirn,ov0)
up_r_fwd=ax_sw(G('upperarm_r_0105'),hand_r,fr);lo_r_fwd=ax_sw(G('lowerarm_r_0106'),hand_r,fr)
up_l_fwd=ax_sw(G('upperarm_l_084'),hand_l,fr);lo_l_fwd=ax_sw(G('lowerarm_l_085'),hand_l,fr)
print('arm axes',up_r_fwd[1:],lo_r_fwd[1:],up_l_fwd[1:],lo_l_fwd[1:])
def A(spec,ang): return (spec[1],spec[2]*ang)
spine3=G('spine_03_082');neck=G('neck_01_0125')
def pose(deltas,ov=None):
    o=dict(base0 if ov is None else ov)
    for j,(ax,ang) in deltas.items(): o[j]=qmul(o[j],qaxis(ax,ang))
    return o
def keyed(fn,dur,fps=12):
    ts=np.arange(0,dur+1e-6,1/fps);tr={j:([],[]) for j in base0}
    for t in ts:
        d=fn(t);o=pose(d)
        for j in base0: tr[j][0].append(t);tr[j][1].append(o[j])
    return {j:(np.array(v[0]),np.array(v[1])) for j,v in tr.items()}
S=np.sin;P2=2*np.pi
def TALK(t):
    ph=P2*t/2.4   # loops every 2.4 s
    d={}
    d[head]=A(nod,.06*S(ph*3+.4)+.035*S(ph*5)); 
    d[neck]=A(nod,.03*S(ph*3+.4))
    d[spine3]=A(turn,.02*S(ph))
    d[G('upperarm_r_0105')]=A(up_r_fwd,.30+.10*S(ph*2+1)); d[G('lowerarm_r_0106')]=A(lo_r_fwd,.55+.30*S(ph*2+.2))
    d[G('upperarm_l_084')]=A(up_l_fwd,.06*S(ph*2+2)); 
    return d
# ---- WORK: both hands forward at keyboard height, head tilted down, fingers tapping
tgt_r=wpos(G('spine_03_082'),ov0)+fr*0.30-np.array([0,.12,0])-side*0.09;tgt_l=tgt_r+side*0.18
def fit(up,lo,hand,tgt):
    best=None
    for a1 in np.linspace(-.4,1.9,24):
        for a2 in np.linspace(-.2,2.2,24):
            o=pose({up[0]:(up[1][1],a1*up[1][2]),lo[0]:(lo[1][1],a2*lo[1][2])})
            e=np.linalg.norm(wpos(hand,o)-tgt)
            if best is None or e<best[0]: best=(e,a1,a2)
    return best
fr_r=fit((G('upperarm_r_0105'),up_r_fwd),(G('lowerarm_r_0106'),lo_r_fwd),hand_r,tgt_r)
fr_l=fit((G('upperarm_l_084'),up_l_fwd),(G('lowerarm_l_085'),lo_l_fwd),hand_l,tgt_l)
print('work fit err',round(fr_r[0],3),round(fr_l[0],3),'angles',[round(x,2) for x in fr_r[1:]+fr_l[1:]])
fingers_r=[n for n in nmj if n.startswith(('index_02_r','middle_02_r','ring_02_r','pinky_02_r'))];fingers_l=[n.replace('_r_','_l_') for n in fingers_r]
def finger_ax(n):
    j=G(n);pf=lambda ov:wpos(j,ov)  # axis: rotate child toward -y (curl)
    return axis_for(G(n.replace('_02_','_03_')),lambda ov:wpos(G(n.replace('_02_','_03_')),ov),np.array([0,-1,0]),ov0,.3) if False else None
def WORK(t):
    ph=P2*t/1.6;d={}
    d[G('upperarm_r_0105')]=A(up_r_fwd,fr_r[1]+.03*S(ph*2));d[G('lowerarm_r_0106')]=A(lo_r_fwd,fr_r[2]+.05*S(ph*2+1))
    d[G('upperarm_l_084')]=A(up_l_fwd,fr_l[1]+.03*S(ph*2+2));d[G('lowerarm_l_085')]=A(lo_l_fwd,fr_l[2]+.05*S(ph*2+3))
    d[head]=A(nod,.16+.025*S(ph));d[neck]=A(nod,.06);d[spine3]=A(nod,.03+.01*S(ph*.5))
    for k,n in enumerate(fingers_r+fingers_l):
        if n in nmj: d[G(n)]=((0,0,1),.22*max(0,S(ph*3+k*1.3)))
    return d
anims.append(mk_anim('Talk',keyed(TALK,2.4),2.4))
anims.append(mk_anim('Work',keyed(WORK,1.6),1.6))
EXTRA['anims']=anims
