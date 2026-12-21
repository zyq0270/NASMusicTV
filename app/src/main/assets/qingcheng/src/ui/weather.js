(() => {
  'use strict';
  TrailNature.weatherMenu=function(access,names,select){
    const dock=document.querySelector('#stage .trail-walk-actions');
    if(!dock)return;
    const toggle=document.createElement('button'),options=document.createElement('div');
    toggle.type='button';
    toggle.id='trail-weather';
    toggle.setAttribute('aria-expanded','false');
    toggle.setAttribute('aria-controls','weather-options');
    options.id='weather-options';
    options.hidden=true;
    options.setAttribute('role','group');
    options.setAttribute('aria-label','选择天气');
    dock.append(toggle,options);
    function expand(on){
      options.hidden=!on;
      toggle.setAttribute('aria-expanded',String(on));
    }
    function mark(key){
      toggle.innerHTML=TrailNature.icon(key)+'切换天气';
      toggle.setAttribute('aria-label','切换天气，当前'+names[key]);
      toggle.title='当前天气 · '+names[key];
      for(const button of options.children)button.setAttribute('aria-pressed',String(button.value===key));
    }
    for(const [key,label] of Object.entries(names)){
      const button=document.createElement('button');
      button.type='button';button.value=key;
      button.innerHTML=TrailNature.icon(key)+label;
      button.onclick=()=>{
        select(key);mark(key);expand(false);
        document.getElementById('view').focus({preventScroll:true});
      };
      options.append(button);
    }
    mark('after');
    toggle.onclick=()=>{
      if(!options.hidden){expand(false);return;}
      access.check('follow',toggle,()=>{
        expand(true);
        options.querySelector('[aria-pressed=true]').focus({preventScroll:true});
      });
    };
    document.addEventListener('pointerdown',event=>{
      if(!options.hidden&&!toggle.contains(event.target)&&!options.contains(event.target))expand(false);
    },true);
    document.addEventListener('keydown',event=>{
      if(event.key==='Escape'&&!options.hidden){
        event.stopImmediatePropagation();expand(false);toggle.focus({preventScroll:true});
      }
    },true);
    window.addEventListener('blur',()=>expand(false));
    window.addEventListener('trail-layout',()=>expand(false));
  };
})();
