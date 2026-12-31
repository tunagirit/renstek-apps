// APK üretir: node kaynak/derle.js [deneme]. Gradle yok: aapt2 → javac → d8 → zipalign → apksigner
// "deneme": kalıcı anahtar yerine Android'in deneme anahtarıyla imzalar; yayınlanmaz
const fs=require('fs'),path=require('path'),os=require('os');
const trial=process.argv[2]==='deneme',root=__dirname,g=path.join(root,'launcher'),dist=path.join(root,'../dist'),out=path.join(dist,'ara');
const sdk=process.env.ANDROID_HOME||path.join(os.homedir(),'Android/Sdk'),jdk=process.env.JAVA_HOME||path.join(os.homedir(),'Android/jdk17');
const newest=d=>path.join(d,fs.readdirSync(d).sort((a,b)=>parseFloat(a.replace(/\D*/,''))-parseFloat(b.replace(/\D*/,''))).pop());
const bt=newest(path.join(sdk,'build-tools')),plat=newest(path.join(sdk,'platforms')),jar=path.join(plat,'android.jar'),java=path.join(jdk,'bin/java'),javac=path.join(jdk,'bin/javac');
const run=(c,a,o={})=>{const r=require('child_process').spawnSync(c,a,{maxBuffer:1e9,encoding:'utf8',...o});if(r.status!==0){console.error(path.basename(c)+' hata verdi\n'+(r.stderr||r.error)+(r.stdout||'').slice(0,3000));process.exit(1)}return r.stdout};
const walk=(d,e)=>fs.readdirSync(d,{withFileTypes:true}).flatMap(f=>f.isDirectory()?walk(path.join(d,f.name),e):f.name.endsWith(e)?[path.join(d,f.name)]:[]);
const version=fs.readFileSync(path.join(g,'surum.txt'),'utf8').trim(),[a,b,c]=version.split('.').map(Number);
// Oyunlarla aynı düzen; Rust sürümlerinin (0.4.1 → 4001) üstüne kurulabilir
const code=6e6+a*1e5+b*1e3+c;
if(!fs.readFileSync(path.join(g,'src/com/renstek/gamelauncher/App.java'),'utf8').includes(`VERSION = "${version}"`))throw 'App.VERSION ile surum.txt farklı';
try{require('./diller.js')('launcher')}catch(e){console.error(e);process.exit(1)}
fs.rmSync(out,{recursive:true,force:true});for(const d of['gen','liste','dex'])fs.mkdirSync(path.join(out,d),{recursive:true});
// Oyun listesi gömülür: internetsiz ilk açılışta da oyunlar görünür
fs.copyFileSync(path.join(root,'../oyunlar.json'),path.join(out,'liste/oyunlar.json'));
for(const f of['CHANGELOG.md','CHANGELOG.en.md']){const s=fs.readFileSync(path.join(root,'..',f),'utf8');if(!s.includes(`## [${version}]`))throw f+' içinde '+version+' yok';fs.writeFileSync(path.join(out,'liste',f),s)}
const res=path.join(out,'res.zip'),raw=path.join(out,'ham.apk'),al=path.join(out,'hizali.apk'),apk=path.join(dist,`renstek-apps-${version}.apk`);
run(path.join(bt,'aapt2'),['compile','--dir',path.join(g,'res'),'-o',res]);
run(path.join(bt,'aapt2'),['link','-o',raw,'-I',jar,'--manifest',path.join(g,'AndroidManifest.xml'),...['launcher/assets','cekirdek/assets'].flatMap(d=>['-A',path.join(root,d)]),'-A',path.join(out,'liste'),'--java',path.join(out,'gen'),'--min-sdk-version','21','--target-sdk-version','37','--version-name',version,'--version-code',''+code,res]);
const cls=path.join(out,'sinif'),src=[path.join(g,'src'),path.join(root,'cekirdek/src'),path.join(out,'gen')].flatMap(d=>walk(d,'.java'));
run(javac,['-nowarn','-Xlint:none','-source','8','-target','8','-encoding','UTF-8','-bootclasspath',jar+path.delimiter+path.join(bt,'core-lambda-stubs.jar'),'-d',cls,...src]);
run(java,['-cp',path.join(bt,'lib/d8.jar'),'com.android.tools.r8.D8','--release','--min-api','21','--lib',jar,'--output',path.join(out,'dex'),...walk(cls,'.class')]);
run(path.join(jdk,'bin/jar'),['--update','--no-manifest','--file',raw,'-C',path.join(out,'dex'),'.']);
run(path.join(bt,'zipalign'),['-f','4',raw,al]);
const own=path.join(os.homedir(),'Renstek-imza'),key=trial?[path.join(os.homedir(),'.android/debug.keystore'),'androiddebugkey','android']:[path.join(own,'renstek-oyunlar.keystore'),'renstek',fs.readFileSync(path.join(own,'sifre.txt'),'utf8').trim()];
run(java,['-jar',path.join(bt,'lib/apksigner.jar'),'sign','--v4-signing-enabled','false','--ks-pass','env:SIFRE','--ks-key-alias',key[1],'--ks',key[0],'--out',apk,al],{env:{...process.env,SIFRE:key[2]}});
console.log(path.basename(apk),Math.round(fs.statSync(apk).size/1024)+' KB, sürüm kodu '+code+(trial?', DENEME imzası':''));
