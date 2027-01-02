// Legacy paketini üretir (Android 1.1–4.4): node kaynak/derle-legacy.js [sürüm]. Ekranlar launcher/ ile ortaktır, ağ ve kurulum legacy/ içindedir.
// Sürüm verilirse paket o numarayı taşır: eski yayınlara eklenen paketler böyle üretilir
const fs=require('fs'),path=require('path'),os=require('os');
const trial=false,root=__dirname,g=path.join(root,'launcher'),dist=path.join(root,'../dist'),out=path.join(dist,'ara-legacy');
const sdk=process.env.ANDROID_HOME||path.join(os.homedir(),'Android/Sdk'),jdk=process.env.JAVA_HOME||path.join(os.homedir(),'Android/jdk17');
const newest=d=>path.join(d,fs.readdirSync(d).sort((a,b)=>parseFloat(a.replace(/\D*/,''))-parseFloat(b.replace(/\D*/,''))).pop());
const bt=newest(path.join(sdk,'build-tools')),plat=newest(path.join(sdk,'platforms')),jar=path.join(plat,'android.jar'),java=path.join(jdk,'bin/java'),javac=path.join(jdk,'bin/javac');
const run=(c,a,o={})=>{const r=require('child_process').spawnSync(c,a,{maxBuffer:1e9,encoding:'utf8',...o});if(r.status!==0){console.error(path.basename(c)+' hata verdi\n'+(r.stderr||r.error)+(r.stdout||'').slice(0,3000));process.exit(1)}return r.stdout};
const walk=(d,e)=>fs.readdirSync(d,{withFileTypes:true}).flatMap(f=>f.isDirectory()?walk(path.join(d,f.name),e):f.name.endsWith(e)?[path.join(d,f.name)]:[]);
const own0=fs.readFileSync(path.join(g,'surum.txt'),'utf8').trim(),version=process.argv[2]||own0,[a,b,c]=version.split('.').map(Number);
// Oyunlarla aynı düzen: normal paketin numarası 5 milyon büyüktür
const code=1e6+a*1e5+b*1e3+c;
const L=path.join(root,'legacy'),pkg='com/renstek/gamelauncher';
require('./diller.js')('launcher');
fs.rmSync(out,{recursive:true,force:true});for(const d of['gen','liste','dex','src','res'])fs.mkdirSync(path.join(out,d),{recursive:true});
fs.copyFileSync(path.join(root,'../oyunlar.json'),path.join(out,'liste/oyunlar.json'));
for(const f of['CHANGELOG.md','CHANGELOG.en.md'])fs.copyFileSync(path.join(root,'..',f),path.join(out,'liste',f));
fs.cpSync(path.join(L,'res'),path.join(out,'res'),{recursive:true});fs.cpSync(path.join(g,'res/raw'),path.join(out,'res/raw'),{recursive:true});fs.rmSync(path.join(out,'res/raw/kokler.txt'));
for(const f of['App','Game','MainActivity','Rules']){let s=fs.readFileSync(path.join(g,'src',pkg,f+'.java'),'utf8');if(f==='App'){if(!s.includes(`VERSION = "${own0}"`))throw 'App.VERSION ile surum.txt farklı';s=s.replace(`VERSION = "${own0}"`,`VERSION = "${version}"`)}fs.writeFileSync(path.join(out,'src',f+'.java'),s)}
const res=path.join(out,'res.zip'),raw=path.join(out,'ham.apk'),al=path.join(out,'hizali.apk'),apk=path.join(dist,`renstek-apps-${version}-legacy.apk`);
run(path.join(bt,'aapt2'),['compile','--dir',path.join(out,'res'),'-o',res]);
run(path.join(bt,'aapt2'),['link','-o',raw,'-I',jar,'--manifest',path.join(L,'AndroidManifest.xml'),...['launcher/assets','cekirdek/assets'].flatMap(d=>['-A',path.join(root,d)]),'-A',path.join(out,'liste'),'--java',path.join(out,'gen'),'--min-sdk-version','2','--target-sdk-version','19','--version-name',version,'--version-code',''+code,res]);
const cls=path.join(out,'sinif'),src=[path.join(out,'src'),path.join(L,'src'),path.join(root,'cekirdek/src'),path.join(out,'gen')].flatMap(d=>walk(d,'.java'));
run(javac,['-nowarn','-Xlint:none','-source','8','-target','8','-encoding','UTF-8','-bootclasspath',jar+path.delimiter+path.join(bt,'core-lambda-stubs.jar'),'-d',cls,...src]);
denetle();
run(java,['-cp',path.join(bt,'lib/d8.jar'),'com.android.tools.r8.D8','--release','--min-api','2','--lib',jar,'--output',path.join(out,'dex'),...walk(cls,'.class')]);
run(path.join(jdk,'bin/jar'),['--update','--no-manifest','--file',raw,'-C',path.join(out,'dex'),'.']);
run(path.join(bt,'zipalign'),['-f','4',raw,al]);
const own=path.join(os.homedir(),'Renstek-imza');
// Eski sürümler yalnızca v1 imzasını ve SHA-1 özetini tanır
run(java,['-jar',path.join(bt,'lib/apksigner.jar'),'sign','--min-sdk-version','2','--v1-signing-enabled','true','--v4-signing-enabled','false','--ks-pass','env:SIFRE','--ks-key-alias','renstek','--ks',path.join(own,'renstek-oyunlar.keystore'),'--out',apk,al],{env:{...process.env,SIFRE:fs.readFileSync(path.join(own,'sifre.txt'),'utf8').trim()}});
console.log(path.basename(apk),Math.round(fs.statSync(apk).size/1024)+' KB, sürüm kodu '+code);

// Modern.java dışında Android 1.1'den (API 2) yeni hiçbir sınıf, yöntem ya da alan kullanılamaz
function denetle(){
 const api=new Map();let cur;
 for(const l of fs.readFileSync(path.join(plat,'data/api-versions.xml'),'utf8').split('\n')){
  let m=l.match(/<class name="([^"]+)"(?:.*? since="([\d.]+)")?/);if(m){cur={since:+(m[2]||1),up:[],mem:new Map()};api.set(m[1].replace(/\$/g,'$'),cur);continue}
  m=l.match(/<(extends|implements) name="([^"]+)"/);if(m){cur.up.push(m[2]);continue}
  m=l.match(/<(method|field) name="([^"]+)"(?:.*? since="([\d.]+)")?/);if(m)cur.mem.set(m[2].replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/\).*/,')'),+(m[3]||0))}
 const find=(c,n)=>{const k=api.get(c);if(!k)return null;if(k.mem.has(n))return Math.max(k.mem.get(n),k.since);let best=null;for(const u of k.up){const r=find(u,n);if(r!=null&&(best==null||r<best))best=r}return best};
 const bad=new Set();
 for(const f of walk(cls,'.class')){if(/Modern(\$\d+)?\.class$/.test(f))continue;
  for(const l of run(path.join(jdk,'bin/javap'),['-c','-p','-cp',cls,f]).split('\n')){
   const m=l.match(/\/\/ (?:Interface)?(Method|Field) ([\w\/$]+)\.("?<?[\w$]+>?"?):(\([^)]*\))?/),k=l.match(/\/\/ class ([\w\/$]+)$/);
   if(k&&api.has(k[1])&&api.get(k[1]).since>2)bad.add(k[1]);
   if(!m||!api.has(m[2]))continue;const n=m[3].replace(/"/g,'')+(m[4]||''),s=find(m[2],n);
   if(s==null||s>2)bad.add(`${m[2]}.${n} (${s}) ${path.basename(f)}`)}}
 if(bad.size)throw 'Android 1.1 dışında kalanlar:\n'+[...bad].join('\n');console.log('Android 1.1 denetimi temiz');}
