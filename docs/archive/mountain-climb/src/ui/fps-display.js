(() => {
  'use strict';
  const storageKey='gorge-performance-fps';

  window.createTrailFpsDisplay=function(tools) {
    const readout=document.createElement('span');
    readout.id='trail-fps';
    readout.setAttribute('aria-hidden','true');
    tools.append(readout);

    const label=document.createElement('label');
    label.htmlFor='show-trail-fps';
    label.textContent='显示帧数';
    const checkbox=document.createElement('input');
    checkbox.id=label.htmlFor;
    checkbox.type='checkbox';

    const metrics=tools.querySelector('#performance .generic-performance-metrics');
    if(metrics){
      const term=document.createElement('dt'),field=document.createElement('dd');
      term.append(label);
      field.append(checkbox);
      metrics.prepend(term,field);
    }else{
      const panel=document.createElement('details');
      panel.id='trail-performance';
      panel.innerHTML='<summary>性能</summary>';
      label.append(checkbox);
      panel.append(label);
      tools.append(panel);
      document.addEventListener('pointerdown',event=>{
        if(panel.open&&!panel.contains(event.target))panel.open=false;
      });
    }

    let since,frames=0;
    function reset() {
      since=undefined;
      frames=0;
      readout.textContent='— FPS';
    }
    function sample(timestamp) {
      if(readout.hidden||document.hidden)return;
      if(since===undefined){since=timestamp;return;}
      frames++;
      const elapsed=timestamp-since;
      if(elapsed<500)return;
      const value=Math.round(frames*1000/elapsed)+' FPS';
      if(readout.textContent!==value)readout.textContent=value;
      since=timestamp;
      frames=0;
    }

    try {checkbox.checked=localStorage.getItem(storageKey)==='1';} catch {}
    readout.hidden=!checkbox.checked;
    reset();
    checkbox.addEventListener('change',()=>{
      readout.hidden=!checkbox.checked;
      reset();
      try {localStorage.setItem(storageKey,checkbox.checked?'1':'0');} catch {}
    });
    document.addEventListener('visibilitychange',reset);
    return {sample,reset};
  };
})();
