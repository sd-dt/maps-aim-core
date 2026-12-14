import math

TICK=0.05; HU=0.01905; MS_TO_WISH=2.383
svF=4.0; svAcc=5.0; svMaxAir=30.0; svStop=75.0
ACCEL_AIR_MAX=15.0
STOP=svStop*HU*TICK; CAP=svMaxAir*HU*TICK

def ground(v, wish, ms, mag, surface=1.0, ticks=1):
    for _ in range(ticks):
        speed=math.hypot(*v)
        if speed>1e-4:
            control=max(speed,STOP)
            ns=max(0.0,speed-control*svF*TICK*surface)
            s=ns/speed; v=(v[0]*s,v[1]*s)
        ws=ms*MS_TO_WISH*mag
        if wish:
            cur=v[0]*wish[0]+v[1]*wish[1]
            add=ws-cur
            if add>0:
                a=min(add,svAcc*TICK*ws)
                v=(v[0]+wish[0]*a, v[1]+wish[1]*a)
    return v

def air(v, wish, ms, mag, accel_raw=12.0, ticks=1):
    for _ in range(ticks):
        ws=ms*MS_TO_WISH*mag
        cap=min(CAP,ws)
        if wish:
            cur=v[0]*wish[0]+v[1]*wish[1]
            add=cap-cur
            if add>0:
                a=min(add, min(accel_raw,ACCEL_AIR_MAX)*TICK*ws)
                v=(v[0]+wish[0]*a, v[1]+wish[1]*a)
    return v

def perp(v, sign=1.0):
    # wish 恒垂直于当前速度（完美 strafe）
    l=math.hypot(*v)
    return (-v[1]/l*sign, v[0]/l*sign)

print("A. 地面加速 walk ms=0.1 mag=0.98")
v=(0.0,0.0)
for t in range(1,11):
    v=ground(v,(1.0,0.0),0.1,0.98)
    print("   tick %2d |v|=%.4f"%(t,math.hypot(*v)))

print("B. 疾跑 ms=0.13 终值")
v=(0.0,0.0); v=ground(v,(1.0,0.0),0.13,0.98,ticks=20)
print("   20 tick 后 |v|=%.4f (目标 %.4f)"%(math.hypot(*v),0.13*MS_TO_WISH*0.98))

print("C. 潜行")
print("   ms=0.1 mag=0.294 -> %.4f"%(0.1*MS_TO_WISH*0.98*0.3))

print("D. 孤立跳跃 起跳 0.286 零摩擦")
v=air((0.286,0.0),(1.0,0.0),0.13,0.98,ticks=12)
print("   12 tick |v|=%.4f 水平位移≈%.2f 格"%(math.hypot(*v),0.286*12))

print("E. 空中松手")
v=air((0.286,0.0),None,0.13,0.98,ticks=12)
print("   |v|=%.4f"%(math.hypot(*v),))

print("F. 完美 air-strafe（wish 恒垂直）")
v=(0.286,0.0)
for t in range(1,13):
    v=air(v,perp(v),0.13,0.98)
print("   1 跳后 |v|=%.4f (%+.1f%%)"%(math.hypot(*v),(math.hypot(*v)/0.286-1)*100))
vv=v
for j in range(5):
    v, vv = vv, vv
    for t in range(12):
        v=air(v,perp(v),0.13,0.98)
    # 落地一 tick 摩擦
    v=ground(v,None,0.13,0.98,ticks=1)
    vv=v
print("   连跳 6 次后 |v|=%.4f (落地摩擦 1 tick 后)"%math.hypot(*v))

print("G. 空中按反方向（制动）accel=12")
v=(0.286,0.0)
for t in range(1,6):
    v=air(v,(-1.0,0.0),0.13,0.98)
    print("   tick %d vx=%.4f"%(t,v[0]))

print("H. 地面急停（松手 / 按反方向）")
v=(0.233,0.0)
print("   松手:", ["%.4f"%math.hypot(*ground(v,None,0.1,0.98,ticks=t)) for t in (1,2,3,5,8)])
v=(0.233,0.0)
print("   反按:", ["%.4f"%math.hypot(*ground(v,(-1.0,0.0),0.1,0.98,ticks=t)) for t in (1,2,3,4,5)])

print("I. 跳跃高度")
vy=0.42; y=0.0; peak=0.0
for t in range(30):
    y+=vy; peak=max(peak,y); vy=(vy-0.08)*0.98
    if y<0: break
print("   峰值 %.3f 格"%peak)

print("J. 冰面 surface=0.05")
print("   冰上按前进 8 tick:", "%.4f"%math.hypot(*ground((0.0,0.0),(1.0,0.0),0.1,0.98,0.05,8)))
print("   冰上松手 5 tick:", "%.4f"%math.hypot(*ground((0.233,0.0),None,0.1,0.98,0.05,5)))
