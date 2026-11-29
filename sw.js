const CACHE='daymark-shell-v3';
self.addEventListener('install',event=>{self.skipWaiting();event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(['./','./index.html','./manifest.webmanifest'])))});
self.addEventListener('activate',event=>event.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(key=>key!==CACHE).map(key=>caches.delete(key)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',event=>{const request=event.request;if(request.method!=='GET'||new URL(request.url).origin!==self.location.origin)return;const navigation=request.mode==='navigate'||new URL(request.url).pathname.endsWith('/index.html');event.respondWith((async()=>{try{const fresh=await fetch(request,{cache:navigation?'no-store':'default'});if(fresh.ok)caches.open(CACHE).then(cache=>cache.put(request,fresh.clone()));return fresh}catch{return await caches.match(request)||await caches.match('./index.html')}})())});

