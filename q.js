
const fs=require('fs');
const j=JSON.parse(fs.readFileSync('D:/1sd_dt/mapsaimcore/mappings.json','utf8'));
const keys=Object.keys(j.method).filter(k=>k.startsWith('net/minecraft/entity/LivingEntity#')&&k.includes('(Lnet/minecraft/util/math/Vec3d;)V'));
for(const k of keys) console.log(k+'  =>  '+j.method[k]);
console.log('--- search method_6078 ---');
for(const [k,v] of Object.entries(j.method)) if(v==='method_6078') console.log('  '+k);
