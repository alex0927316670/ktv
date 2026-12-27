/* 整理「常用歌單」pack.txt／pack.json：熱門歌手、排行榜歌手的歌＋主機內建的歌。
   只讀音王公開的歌單查詢，不含任何主機資料，也不會對主機送指令。 */
import fs from 'node:fs';
import * as OpenCC from 'opencc-js';
import { pinyin } from 'pinyin-pro';
const rd=f=>JSON.parse(fs.readFileSync(f,'utf8')),tw=OpenCC.Converter({from:'cn',to:'tw'}),T=s=>tw(String(s??''));
const API='https://wx-apis.jiashilian.com/api/wechat_service/search',sleep=ms=>new Promise(r=>setTimeout(r,ms));
const initials=name=>{let r='';for(const w of String(name).replace(/\(.*?\)|（.*?）/g,'').match(/[A-Za-z0-9]+|[\u3400-\u9fff]/g)||[])r+=/[\u3400-\u9fff]/.test(w)?pinyin(w,{pattern:'first',toneType:'none'}):w[0];return r.toLowerCase()};
const GEN=/^(群星|佚名|華語群星|高清|合唱)$/;
const S=rd('singers.json'),P=rd('public.json'),D=rd('seed.json'),L=rd('locals.json').rows,names=new Map();
const put=(n,q)=>{n=String(n||'').trim();const k=T(n).toLowerCase().replace(/\s+/g,'');if(n&&!GEN.test(T(n))&&!names.has(k))names.set(k,q||n)};
S.rows.forEach(x=>put(x.singer_name,x.q));Object.values(P.sgAdd||{}).forEach(x=>put(x.singer_name));(S.more||[]).forEach(x=>put(x[0]));
for(const k of ['zh','tw','tw_top','tw_nat','zh_duet','tw_duet','newrel'])(D[k]||[]).forEach(x=>String(x.singer_name||'').split(/[,，]/).forEach(n=>put(n)));
const list=[...names.values()].slice(0,+process.env.LIMIT||undefined),rows=new Map();let err=0;
async function page(n,pg){for(let k=0;k<4;k++){try{const r=await fetch(API+'?'+new URLSearchParams({vername:'jlink',set_lang:1,_query:'',singer_name:n,song_lib_id:'04',page:pg,limit:100}),{signal:AbortSignal.timeout(20000)}),j=await r.json();if(j.status===200)return (j.result||{}).items||[]}catch(e){}await sleep(2000*(k+1))}return null}
async function one(n){const nT=T(n).toLowerCase(),whole=[...n].length===1||/^[a-z]+$/i.test(n);
  for(let pg=1;pg<=20;pg++){const it=await page(n,pg);if(!it){err++;return}
    for(const s of it){const f=T(s.singer_name).toLowerCase();if(whole?f.split(/[,，、&\/]/).some(x=>x.trim()===nT):f.includes(nT))rows.set(String(s.song_no),[s.song_no,s.song_name,s.singer_name,s.lang,s.picture_type])}
    if(it.length<100)return;await sleep(200)}}
for(let i=0;i<list.length;i+=2){await Promise.all(list.slice(i,i+2).map(one));await sleep(150);if(i%60===0)console.log(i+'/'+list.length,rows.size,'err',err);if(err>20)throw new Error('雲端連線失敗太多次')}
for(const r of L){const a=r.split('|');if(!rows.has(a[0]))rows.set(a[0],a.slice(0,5))}
const cl=x=>String(x??'').replace(/[|\r\n]/g,' ').trim(),out=[...rows.values()].map(r=>[...r.map(cl),initials(cl(r[1]))].join('|')).sort(),txt=out.join('\n');
const old=fs.existsSync('pack.json')?rd('pack.json'):null;
if(old&&out.length<old.n*.7)throw new Error('歌曲數異常減少，保留舊的');
if(old&&fs.existsSync('pack.txt')&&fs.readFileSync('pack.txt','utf8')===txt){console.log('沒有變動');process.exit(0)}
fs.writeFileSync('pack.txt',txt);fs.writeFileSync('pack.json',JSON.stringify({v:Date.now(),n:out.length,s:list.length}));console.log('完成',out.length,'首',list.length,'位歌手 err',err);
