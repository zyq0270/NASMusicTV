(() => {
  'use strict';
  const sdkURL='https://s1.hdslb.com/bfs/seed/toy/app/sdk/toy-sdk.js';
  let loading,config,unsubscribe;
  function deadline(request){
    let timer;
    const timeout=new Promise((_,reject)=>{
      timer=setTimeout(()=>reject(new Error('Toy SDK timeout')),6000);
    });
    return Promise.race([request,timeout]).finally(()=>clearTimeout(timer));
  }
  function sdk(){
    if(window.toy)return Promise.resolve(window.toy);
    if(location.protocol==='file:'||/^(localhost|127\.0\.0\.1|\[::1\]|appassets\.androidplatform\.net)$/.test(location.hostname))return Promise.resolve(null);
    if(!loading){
      const tag=document.createElement('script');
      loading=deadline(new Promise((resolve,reject)=>{
        tag.src=sdkURL;tag.async=true;
        tag.onload=()=>window.toy?resolve(window.toy):reject(new Error('Toy SDK missing'));
        tag.onerror=()=>reject(new Error('Toy SDK unavailable'));
        document.head.append(tag);
      })).catch(()=>{tag.remove();loading=null;return null;});
    }
    return loading;
  }
  async function supports(api,name){
    if(typeof api?.[name]!=='function')return false;
    try{return !api.isSupport||await deadline(api.isSupport(name));}catch{return false;}
  }
  async function container(){
    const api=await sdk();
    if(!api)return;
    const [watch,read,mode]=await Promise.all(['onContainerChange','getContainerState','setContainerMode'].map(k=>supports(api,k)));
    let revision=0;
    const apply=state=>{revision++;TrailScreen.update(state);};
    if(watch){
      try{unsubscribe=api.onContainerChange(apply);}catch{}
    }
    async function refresh(){
      const before=revision;
      try{
        const state=await deadline(api.getContainerState());
        if(before===revision)apply(state);
      }catch{}
    }
    let refreshTimer;
    function afterRotation(){
      if(!read)return;
      clearTimeout(refreshTimer);
      refreshTimer=setTimeout(refresh,320);
    }
    if(read){
      if(!revision)refresh();
      window.addEventListener('resize',afterRotation);
    }
    if(mode)TrailScreen.setModeHandler(async orientation=>{
      // The request is only a hint. The viewport callback is authoritative.
      try{await deadline(api.setContainerMode({orientation}));}catch{}
      afterRotation();
    });
  }
  window.addEventListener('pagehide',event=>{
    if(!event.persisted&&typeof unsubscribe==='function')unsubscribe();
  });
  async function getConfig(){
    return config??=window.trailToyConfig||await deadline(fetch('config/toy.json').then(r=>r.json()));
  }
  function videoId(link){
    const url=new URL(link);
    const id=url.pathname.match(/^\/video\/(BV[0-9a-zA-Z]{10})\/?$/)?.[1];
    if(url.protocol==='https:'&&/^(www\.|m\.)?bilibili\.com$/.test(url.hostname)&&id)return id;
    throw new Error('Invalid toy.json video');
  }
  async function destination(kind){
    const {authorMid,coinVideo}=await getConfig();
    if(kind==='follow'){
      const id=String(authorMid||'').trim();
      if(/^[1-9]\d{0,19}$/.test(id))return {type:'space',id};
    }else if(kind==='coin'){
      return {type:'video',id:videoId(coinVideo)};
    }
    throw new Error('Invalid toy.json destination');
  }
  async function check(kind){
    const api=await sdk();
    if(!await supports(api,kind==='coin'?'getVideoUserActions':'getAuthorRelation'))return 'unsupported';
    try{
      if(kind==='coin'){
        const {coinVideo,additionalCoinVideos=[]}=await getConfig();
        const pending=new Set([coinVideo,...additionalCoinVideos].map(videoId));
        const videos=Array.from(pending,bvid=>({bvid}));
        const result=await deadline(api.getVideoUserActions({videos}));
        if(result?.status==='unauthorized')return 'login';
        if(!['ok','partial'].includes(result?.status))return 'unavailable';
        // One confirmed coin unlocks the tour. Only prompt when every count is known to be zero.
        for(const item of result.items??[]){
          const id=item?.bvid??item?.ref?.bvid;
          if(!pending.has(id)||item.status!=='ok'||!Number.isSafeInteger(item.coinCount))continue;
          if(item.coinCount>=1)return 'allowed';
          if(item.coinCount===0)pending.delete(id);
        }
        return pending.size?'unavailable':'coin';
      }
      const result=await deadline(api.getAuthorRelation());
      if(result?.status==='unauthorized')return 'login';
      if(result?.status!=='ok')return 'unavailable';
      if(result.data?.isFollowing===true||result.data?.isAuthor===true)return 'allowed';
      return result.data?.isFollowing===false?'follow':'unavailable';
    }catch(error){return ['unauthorized','not_logged_in'].includes(error?.type)?'login':'unavailable';}
  }
  window.TrailToy={check,destination,navigate:target=>window.toy.navigate(target)};
  container().catch(()=>{});
})();
