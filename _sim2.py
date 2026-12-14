import math
TICK=0.05; HU=0.01905; MS_TO_WISH=2.383
svF=5.2; svAcc=5.5; svStop=80.0
CF=1.4; CA=2.0; EPS=0.03
STOP=svStop*HU*TICK
MAXS=0.3036
ACC_R=0.34

def step(v, wish, ms, mag, counter, surface=1.0):
    speed=math.hypot(*v)
    if speed>1e-4:
        control=max(speed,STOP)
        drop=control*svF*TICK*surface*(CF if counter else 1.0)
        ns=max(0.0,speed-drop); s=ns/speed
        v=(v[0]*s,v[1]*s)
    if wish:
        ws=ms*MS_TO_WISH*mag
        cur=v[0]*wish[0]+v[1]*wish[1]
        add=ws-cur
        if add>0:
            a=min(add, svAcc*TICK*ws*(CA if counter else 1.0))
            v=(v[0]+wish[0]*a, v[1]+wish[1]*a)
    if counter and math.hypot(*v)<EPS:
        v=(0.0,0.0)
    return v

def run(v0, ms, mag, wish, counter, n=6, surface=1.0):
    out=[math.hypot(*v0)]
    v=v0
    for _ in range(n):
        v=step(v,wish,ms,mag,counter,surface)
        out.append(math.hypot(*v))
    return out

def ratio(s): return s/MAXS

print("=== 反按急停（疾跑满速 0.3036，按 S）===")
for i,s in enumerate(run((0.3036,0.0),0.13,0.98,(-1.0,0.0),True)):
    print("  tick %d |v|=%.4f  ratio=%.0f%%  %s"%(i,s,ratio(s)*100,"精确区" if ratio(s)<=ACC_R else ""))

print("=== 反按急停（走路 0.2335）===")
for i,s in enumerate(run((0.2335,0.0),0.1,0.98,(-1.0,0.0),True,4)):
    print("  tick %d |v|=%.4f  ratio=%.0f%%  %s"%(i,s,ratio(s)*100,"精确区" if ratio(s)<=ACC_R else ""))

print("=== 松手滑行（无反向输入，纯 Source 摩擦）===")
for i,s in enumerate(run((0.2335,0.0),0.1,0.98,None,False,8)):
    print("  tick %d |v|=%.4f  ratio=%.0f%%  %s"%(i,s,ratio(s)*100,"精确区" if ratio(s)<=ACC_R else ""))

print("=== 低速度松手后点一下反方向（用户 1.8.5 描述的手法）===")
v=(0.2335,0.0)
for _ in range(2): v=step(v,None,0.1,0.98,False)
print("  松手 2 tick 后 |v|=%.4f"%math.hypot(*v))
v=step(v,(-1.0,0.0),0.1,0.98,True)
print("  点一下反方向后 |v|=%.4f  %s"%(math.hypot(*v),"已归零" if math.hypot(*v)<1e-9 else ""))

print("=== 冰面急停（surface=0.05）===")
for i,s in enumerate(run((0.2335,0.0),0.1,0.98,(-1.0,0.0),True,4,0.05)):
    print("  tick %d |v|=%.4f ratio=%.0f%%"%(i,s,ratio(s)*100))

print("=== 侧向急停（前跑中按 A，wish 垂直速度）===")
for i,s in enumerate(run((0.2335,0.0),0.1,0.98,(0.0,1.0),False,4)):
    print("  tick %d |v|=%.4f"%(i,s))
