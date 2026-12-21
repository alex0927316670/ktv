/* 只為了讓手機可以「安裝成 APP」；不快取，永遠抓最新版 */
self.addEventListener('install',()=>self.skipWaiting());
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()));
