(() => {
  'use strict';
  window.createTrailAccess=function(controls){
    let verify=TrailToy.check;
    
    const backdrop=document.createElement('div');
    backdrop.id='trail-follow';backdrop.hidden=true;
    backdrop.innerHTML=`<section role="dialog" aria-modal="true" aria-labelledby="follow-title">
      <h2 id="follow-title"></h2><p></p><p role="status"></p>
      <div><button type="button"></button><button type="button">重新检查</button></div>
      <button type="button">暂不开启</button>
    </section>`;
    const [open,retry,cancel]=backdrop.querySelectorAll('button');
    const [description,message]=backdrop.querySelectorAll('p');
    const note=document.createElement('div');
    note.id='trail-follow-note';note.hidden=true;note.setAttribute('role','status');
    document.body.append(backdrop,note);
    const tools=document.getElementById('tools');
    let active=null,timer;
    function status(text){
      if(!backdrop.hidden){message.textContent=text;return;}
      clearTimeout(timer);note.textContent=text;note.hidden=!text;
      if(text)timer=setTimeout(()=>{note.hidden=true;},3600);
    }
    function pending(value){
      active.busy=value;retry.disabled=value;
      active.button.setAttribute('aria-busy',String(value));
      active.button.disabled=value;
    }
    function close(){
      if(!active)return;
      pending(false);
      const {button}=active;
      active=null;
      if(backdrop.hidden)return;
      backdrop.hidden=true;tools.inert=false;
      if(document.getElementById('settings')?.hidden!==false)controls.setEnabled(true);
      button.focus({preventScroll:true});
    }
    function show(job){
      const coin=job.kind==='coin';
      backdrop.querySelector('h2').textContent=coin?'开启自动游览':'切换山间天气';
      description.textContent=coin?'给新旧两个视频中的任意一个投 1 枚硬币，即可开启自动游览。已投过币，无需重复投。':'关注 UP 主后，即可切换雨后、晴天、山雾和细雨。';
      open.textContent=coin?'去视频投币':'去关注';
      controls.setEnabled(false);tools.inert=true;
      backdrop.hidden=false;open.disabled=true;
      cancel.focus({preventScroll:true});
      TrailToy.destination(job.kind).then(target=>{
        if(active!==job)return;
        job.target=target;open.disabled=false;
      }).catch(()=>{if(active===job)status('无法读取跳转配置，请稍后重试。');});
    }
    async function inspect(){
      const job=active;
      if(!job||job.busy)return;
      pending(true);status(backdrop.hidden?'':'正在重新检查…');
      let state;
      try{state=await verify(job.kind);}catch{state='unavailable';}
      if(active!==job)return;
      pending(false);
      if(state==='allowed'){
        close();
        if(!document.hidden)job.begin();
      }else if(state===job.kind){
        const first=backdrop.hidden;
        if(first)show(job);
        status(first?'完成后返回这里，会自动重新检查。':'暂未检测到'+job.label+'，请稍后再试。');
      }else{
        status(state==='login'?'请先登录 B 站再试。':state==='unsupported'?
          '请在 B 站 Toy 中打开，才能验证'+job.label+'状态。':'暂时无法确认'+job.label+'状态，请稍后重试。');
        if(backdrop.hidden)close();
      }
    }
    open.onclick=async()=>{
      const job=active;
      if(!job?.target||job.busy)return;
      job.away=true;status('返回后会重新检查，也可以手动检查。');
      try{await TrailToy.navigate(job.target);}
      catch{if(job===active){job.away=false;status('未能打开页面，请在 B 站完成后重新检查。');}}
    };
    retry.onclick=inspect;cancel.onclick=close;
    backdrop.onclick=e=>{if(e.target===backdrop)close();};
    backdrop.onkeydown=e=>{
      if(e.key==='Escape'){e.preventDefault();close();}
      if(e.key==='Tab'){
        const first=open.disabled?(retry.disabled?cancel:retry):open;
        if(e.shiftKey&&e.target===first){e.preventDefault();cancel.focus();}
        else if(!e.shiftKey&&e.target===cancel){e.preventDefault();first.focus();}
      }
    };
    function returned(){
      if(active?.away&&!document.hidden&&!backdrop.hidden){active.away=false;inspect();}
    }
    document.addEventListener('visibilitychange',returned);
    window.addEventListener('focus',returned);
    window.addEventListener('pageshow',returned);
    return {
      check(kind,button,begin){
        // 本地离线副本：天气切换与自动游览不再校验 B 站「关注 / 投币」状态，
        // 直接放行，避免本地打开时被「请在 B 站 Toy 中打开」拦下。
        try{begin();}catch(error){console.error(error);}
      },
      cancel(){if(backdrop.hidden){close();status('');}}
    };
  };
})();
