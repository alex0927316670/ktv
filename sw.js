/* 讓點歌網頁打開就能用：先用手機裡存的版本，背景再抓新的。
   網頁每分鐘會比對 version.json，發現新版會清掉這裡的暫存再重新載入。 */
const SHELL='ktv-shell',LIB='ktv-lib';
self.addEventListener('install',()=>self.skipWaiting());
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()));
const bd=t=>(t.match(/const BUILD='(\d+)'/)||[])[1]||'';
/* 網站剛更新的十分鐘內可能還拿到舊網頁：不要讓舊的蓋掉已經存好的新版 */
async function net(key,req){const r=await fetch(req);if(r.ok){const c=await caches.open(SHELL);
  if(key.endsWith('/')){const o=await c.match(key);if(o&&bd(await r.clone().text())<bd(await o.clone().text()))return o}
  await c.put(key,r.clone())}return r}
self.addEventListener('fetch',e=>{
  const q=e.request,u=new URL(q.url);
  if(q.method!=='GET')return;
  if(u.hostname==='cdn.jsdelivr.net'){ /* 網址帶版本號，內容不會變 */
    e.respondWith((async()=>{const c=await caches.open(LIB),h=await c.match(u.href);if(h)return h;
      try{const r=await fetch(u.href,{mode:'cors',credentials:'omit'});if(r.ok)await c.put(u.href,r.clone());return r}catch(x){return fetch(q)}})());return}
  const root=new URL('./',self.location).href;
  if(!u.href.startsWith(root))return;
  const nav=q.mode==='navigate',home=nav||u.origin+u.pathname===root;
  if(!home&&(u.search||/version\.json$|sw\.js$/.test(u.pathname)))return;
  const key=home?root:u.origin+u.pathname;
  if(nav&&!(u.origin+u.pathname===root||/\/index\.html$/.test(u.pathname)))return;
  if(q.cache==='reload'||q.cache==='no-store'&&!nav){e.respondWith(net(key,new Request(key,{cache:'reload'})));return}
  e.respondWith((async()=>{
    const h=await (await caches.open(SHELL)).match(key),f=net(key,new Request(key,{cache:'no-cache'}));
    if(h){e.waitUntil(f.catch(()=>{}));return h}
    return f})());
});
