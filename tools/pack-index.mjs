/* 把 pack.txt 整理成 packx.txt：手機打開就能搜尋，不必每次重新轉繁體。用的就是 index.html 裡的同一套函式。
   第 1 行版本；接著每位歌手一行「原名、繁體小寫、比對鑰匙」；空一行；之後每首歌一行繁體歌名（跟原本一樣就寫 =） */
import fs from 'node:fs';import vm from 'node:vm';
const lib=fs.readFileSync(new URL(process.argv[2]||'../node_modules/opencc-js/dist/umd/cn2t.js',import.meta.url),'utf8'),html=fs.readFileSync('index.html','utf8');
const code=[...html.matchAll(/\/\*IDX<\*\/([\s\S]*?)\/\*>IDX\*\//g)].map(m=>m[1]);if(code.length!==3)throw new Error('找不到共用函式');
const one=n=>{const m=html.match(new RegExp('^const sgF=.*$','m'));if(!m)throw new Error('找不到 '+n);return m[0]};
const c=vm.createContext({console});c.window=c;c.self=c;c.globalThis=c;vm.runInContext(lib,c);
const P=fs.readFileSync('pack.txt','utf8').split('\n').filter(Boolean),v=JSON.parse(fs.readFileSync('pack.json','utf8')).v;c.P=P;
const out=vm.runInContext(code.join('\n')+'\n'+one('sgF')+`
;(()=>{if(tw('发')==='发')throw new Error('繁體轉換沒有載入');const S=new Set(),N=[];for(const l of P){const f=l.split('|');S.add(f[2]);const n=nmF(f[1]);N.push(n===f[1]?'=':n)}
return [[...S].map(g=>{const f=sgF(g);return [g,f===g.toLowerCase()?'':f,sgKs(g).join('\\u0001')].join('\\t')}),N]})()`,c);
if(out[0].some(x=>x===''))throw new Error('歌手名稱空白');
fs.writeFileSync('packx.txt',[v,...out[0],'',...out[1]].join('\n'));console.log('索引完成',out[0].length,'位',out[1].length,'首');
