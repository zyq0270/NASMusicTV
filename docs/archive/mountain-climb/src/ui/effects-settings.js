(() => {
  'use strict';
  const groups=[
    ['林风与雨后',[
      ['wind','枝叶风动',70],['leaves','飘落树叶',65],['drops','岩壁与林间滴水',70],
      ['rings','落水涟漪',70],['drift','随溪漂叶',75],['rainfall','细雨雨丝',75]
    ]],
    ['山雾与生物',[
      ['mist','流动山雾',55],['flies','逆光飞虫',60],['butterflies','蝴蝶',65]
    ]],
    ['环境声音',[
      ['volume','总音量',55],['music','背景音乐',36],['rain','细雨声',48],
      ['breeze','风吹枝叶',60],['birds','林鸟',60],['crickets','虫鸣',35],
      ['brook','溪流',65],['falls','跌水',70],['steps','脚步',65],['drips','水滴',55],['echo','峡谷回声',55]
    ]]
  ];
  const key='qingcheng-nature-v1';
  TrailNature.settings=function(){
    const settings=document.getElementById('settings');
    if(!settings){
      const values={};
      for(const [,items] of groups)for(const [id,,initial] of items)values[id]=initial/100;
      return {values,status(){}};
    }
    const panel=document.createElement('details');
    panel.className='post-wrapper';
    panel.id='nature-settings';
    panel.innerHTML=`<summary>自然特效与声音</summary>
      <div style="padding:0 10px 10px;accent-color:#adc09a">
        <div style="display:flex;align-items:center;gap:8px;justify-content:space-between">
          <label><input type="checkbox" checked> 特效</label>
          <label><input type="checkbox" checked> 声音</label>
          <button type="button">恢复默认</button>
        </div>
        <small style="display:block;color:#bfd2bf;margin-top:6px" role="status">首次点击或按键后开启声音</small>
      </div>`;
    const box=panel.lastElementChild,notice=box.querySelector('small');
    const [visual,sound]=box.querySelectorAll('input'),values={},rows=[];
    let saved={};
    try{saved=JSON.parse(localStorage.getItem(key))||{};}catch{}
    visual.checked=saved.visual!==false;
    sound.checked=saved.sound!==false;
    for(const [section,items] of groups){
      const title=document.createElement('div');
      title.style.cssText='margin:10px 0 4px;border-top:1px solid var(--border);padding-top:9px;color:#bfd2bf';
      title.textContent=section;
      box.append(title);
      for(const [id,label,initial] of items){
        const row=document.createElement('div');
        row.style.cssText='display:grid;grid-template-columns:minmax(108px,1fr) minmax(48px,1fr) 38px;gap:5px;align-items:center;min-height:32px';
        row.innerHTML=`<label><input type="checkbox"> </label>
          <input type="range" min="0" max="100" step="1" style="min-width:0;width:100%;margin:0">
          <output style="text-align:right;font-variant-numeric:tabular-nums"></output>`;
        row.firstElementChild.append(label);
        const [check,slider]=row.querySelectorAll('input');
        slider.setAttribute('aria-label',label+'强度');
        check.checked=saved[id]?.on!==false;
        slider.value=Number.isFinite(saved[id]?.level)?saved[id].level:initial;
        rows.push({id,check,slider,initial,row,audio:section==='环境声音'});
        box.append(row);
      }
    }
    let state='首次点击或按键后开启声音';
    function status(message){
      if(message)state=message;
      notice.textContent=values.volume?state:'已静音';
    }
    function sync(persist){
      const record={visual:visual.checked,sound:sound.checked};
      for(const {id,check,slider,row,audio} of rows){
        const level=slider.valueAsNumber;
        record[id]={level,on:check.checked};
        const enabled=audio?sound.checked:visual.checked;
        check.disabled=!enabled;
        slider.disabled=!enabled||!check.checked;
        row.style.opacity=enabled?'1':'.55';
        row.lastElementChild.value=level+'%';
        values[id]=slider.disabled?0:level/100;
      }
      status();
      if(persist)try{localStorage.setItem(key,JSON.stringify(record));}catch{}
    }
    box.addEventListener('input',()=>sync(true));
    box.querySelector('button').onclick=()=>{
      visual.checked=sound.checked=true;
      for(const {check,slider,initial} of rows){check.checked=true;slider.value=initial;}
      sync(true);
    };
    sync(false);
    settings.insertBefore(panel,settings.querySelector('#segment-debug')||settings.querySelector('.panel-footer'));
    return {values,status};
  };
})();
