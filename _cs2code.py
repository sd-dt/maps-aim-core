ALPHA="ABCDEFGHJKLMNOPQRSTUVWXYZabcdefhijkmnopqrstuvwxyz23456789"
print("alphabet len", len(ALPHA), "unique", len(set(ALPHA)))
CODE="CSGO-frCAy-PRXin-PY8Kj-wDTUo-TWAwO"
print("code len", len(CODE))
clean=CODE[5:10]+CODE[11:16]+CODE[17:22]+CODE[23:28]+CODE[29:34]
num=0
for ch in reversed(clean):
    num=num*57+ALPHA.index(ch)
raw=num.to_bytes(18,"big")
print("bytes", raw.hex())
print("chk", raw[0]==(sum(raw[1:16])&0xFF), "version", raw[1])
b2=raw[2]
print("style",b2&0x0F,"recoil",bool(b2&0x10),"outline",bool(b2&0x20),"dot",bool(b2&0x40),"tstyle",bool(b2&0x80))
print("rgba",raw[3],raw[4],raw[5],raw[6],"gap",raw[7],"len",raw[8],"spreadlimit",raw[9])
d=int.from_bytes(raw[10:14],"little")
print("splitdist",d&0x7F,"inner",(d>>7)&0x1F,"outer",(d>>12)&0x0F,"ratio",(d>>16)&0x7F,"thick",(d>>23)&0x1F)
print("screenH",int.from_bytes(raw[14:16],"little"))
