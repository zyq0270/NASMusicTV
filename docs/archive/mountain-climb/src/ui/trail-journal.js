(() => {
  'use strict';
  const drawings={
    leaf:'<path d="M6 20Q4 9 24 4Q22 23 8 21M3 25Q12 14 19 10M11 17l1-5m2 2 5-1"/>',
    letter:'<path d="M4 8h20v15H4zM4 9l10 8L24 9M4 23l7-8m13 8-7-8M9 5h10"/>',
    wind:'<path d="M9 26Q13 13 9 2M7 17l5-1M8 9l5-1M11 10q8-6 13-4-5 4-13 4M11 15q8 0 11 7-7-2-11-7M10 12Q4 11 3 6q5 1 7 6"/>',
    bridge:'<path d="M3 6q11 16 22 0M3 13q11 10 22 0M4 4v15M24 4v15M9 12v5m5-3v4m5-6v5M5 23q4-2 9 0t9 0"/>',
    sky:'<path d="M2 25L6 8l5-4-2 21m17 0L23 5l-5 4 1 16M12 6q2 0 3 2 1-2 3-2"/>',
    pool:'<path d="M3 17q5-2 11 0t11 0M5 22q5-2 9 0t9 0M2 12l6-8 7 8m-2-2 5-5 8 8"/>',
    gate:'<path d="M2 23l2-13 6-6 11 1 4 6 1 10h-6l-1-10-5-3-5 3-1 10zM12 21l2-3 2 3"/>',
    bell:'<path d="M14 2v3M5 16c5-3 0-10 9-10s4 7 9 10zM8 12h12M14 17v4l-2 5 6-2-1-5"/>',
    stone:'<path d="M4 24q-4-7 7-7h9q7 1 4 7zM7 16q-3-5 4-6h6q6 1 4 6zM10 9q-1-5 5-5 4 1 3 5z"/>',
    ribbon:'<path d="M2 8q14 5 24-4M12 10Q3-1 6 6l6 5M15 10q6-12 7-5 0 4-7 6M12 11Q4 16 6 25l5-4q-1-5 3-9M15 11q0 8 7 13l-1-7q-4-2-4-7"/>',
    birds:'<path d="M3 10q7 0 9 6Q17 7 25 8M12 16l1 3M14 5q4-1 5 1 2-3 5-3M2 19q3 0 5 3 2-3 4-3"/>',
    glow:'<path d="M10 3v3m-8 7h3m5 7v3m-6-4 2-2M4 7l2 2m9-2-2 2M13 13a3 3 0 1 1-6 0 3 3 0 1 1 6 0M21 9q0 8 5 9-5 0-5 7 0-7-5-7 5-1 5-9z"/>'
  };
  const icon=key=>'<svg viewBox="0 0 28 28" fill="none" stroke="currentColor" stroke-width="1.45" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+drawings[key]+'</svg>';
  // Paint a translucent ink landscape once, with mist between the ridges.
  function landscape(canvas){
    const g=canvas.getContext('2d'),r=Gorge.random(170,21);
    const w=canvas.width=1080,h=canvas.height=240;
    const sun=g.createRadialGradient(744,78,16,744,78,114);
    sun.addColorStop(0,'#f9d68c47');sun.addColorStop(1,'#f9d68c00');
    g.fillStyle=sun;g.fillRect(612,0,264,h);
    const ratio=canvas.clientWidth/Math.max(1,canvas.clientHeight)*h/w;
    g.fillStyle='#efce91';g.beginPath();g.ellipse(744,78,27,27*ratio,0,0,Math.PI*2);g.fill();
    for(let k=0;k<5;k++){
      const ridge=x=>110+k*35-27*Math.sin(.009*x+k*2.3)-.00022*(x-555)**2
        -43*Gorge.noise(x*.009,k,45)-15*Gorge.noise(x*.042,k,61)-5*Gorge.noise(x*.13,k,82);
      g.fillStyle=['#d3c28d49','#849987b8','#547365e0','#2c5149ee','#153934'][k];
      g.beginPath();g.moveTo(0,h);
      for(let x=0;x<=w;x++)g.lineTo(x,ridge(x)+2*r());
      g.lineTo(w,h);g.closePath();g.fill();
      if(k===1||k===3){
        g.lineWidth=1.5;g.strokeStyle='#ead5a883';g.beginPath();
        for(let x=0;x<=w;x+=2)g.lineTo(x,ridge(x)+2*r());g.stroke();
      }
      if(k<2)continue;
      for(let x=0;x<w;x+=2+r()*6){
        const y=ridge(x)+3,size=(r()**3+.16)*(k*11);
        g.beginPath();g.moveTo(x,y-size);
        for(let j=1;j<=7;j++)g.lineTo(x-size*(.018*j+.02*r()),y-size+j*size/7);
        for(let j=7;j>0;j--)g.lineTo(x+size*(.017*j+.025*r()),y-size+j*size/7);
        g.fill();
      }
    }
    g.strokeStyle='#f2db9faa';g.lineWidth=2;
    for(const [x,y,s] of [[445,68,15],[486,49,11],[504,75,8]]){
      g.beginPath();g.moveTo(x-s,y-4);g.quadraticCurveTo(x-4,y-4,x,y+5);
      g.quadraticCurveTo(x+4,y-3,x+s,y-6);g.stroke();
    }
  }
  // Each row keeps its place for the whole walk, even after the route reshuffles.
  const wishes={
    leaf:['一叶随流','轻点溪面放叶','一叶已随水远去','轻点溪面，放一叶随水'],
    letter:['山中有信','轻触路边木牌','收下山中的来信','轻触木牌，读一封山信'],
    bell:['风铃寄语','轻摇石桥风铃','余音落在溪上','轻触桥头风铃，听一声清响'],
    wind:['竹里听风','在竹林静听五秒','听过竹梢的风','在竹林停五秒，听一听风'],
    stone:['叠石祈愿','轻触浅滩石堆','叠起一座小山','轻触溪畔的石堆，叠石许愿'],
    pool:['潭边小坐','在幽潭看水五秒','潭中藏着远山','面向幽潭，停下看水五秒'],
    ribbon:['古树系愿','轻触古道树枝','红绸系上老枝','轻触古树枝头，系一缕红绸'],
    birds:['惊起飞鸟','轻触谷口的鸟','飞鸟归入远山','轻触石上的鸟，看它飞入山谷'],
    gate:['石门深处','走过天然石门','门后别有一程','往前走，穿过这道石门'],
    glow:['萤火相随','轻触洞中流萤','流萤照过来路','轻触一点流萤，借一程微光'],
    sky:['仰见一线','一线天里抬头','石壁间天光一线','抬头望一望，石壁间的天光'],
    bridge:['桥上听泉','在吊桥停十秒','听过桥下泉声','在吊桥上停十秒，听泉声']
  };
  const numeral=['零','一','二','三','四','五','六','七','八','九','十','十一','十二'];
  const stamp=title=>TrailInk(title,'seal');
  TrailNature.trailJournal=function(ctx){
    const keys=Object.keys(wishes).filter(key=>ctx.world.water||!['leaf','pool'].includes(key));
    const overlay=document.querySelector('#stage .first-person-overlay');
    const layer=document.createElement('div');
    layer.id='trail-journal';
    layer.innerHTML=`
      <button type="button" id="journal-toggle" aria-label="山行拾景" aria-expanded="false" aria-controls="journal-page">
        <svg width="23" height="23" viewBox="0 0 28 28" fill="none" stroke="currentColor" stroke-width="1.45" stroke-linejoin="round" aria-hidden="true">
          <path d="M14 8Q9 4 2.5 6v16Q9 20 14 24q5-4 11.5-2V6Q19 4 14 8v16M5 17l3-5 4 6M17 12h5m-5 4h4"/>
        </svg><span>拾景</span><i></i>
      </button>
      <div id="journal-shade" hidden></div>
      <section id="journal-page" role="dialog" aria-modal="true" aria-label="山行拾景" hidden>
        <canvas class="paper-ridges" aria-hidden="true"></canvas>
        <header><h2>${TrailInk('山行拾景')}<span>${TrailInk('青城','column')}</span><i class="ink-seal" aria-label="青城山行纪念印" hidden>${stamp('青城山行')}</i></h2><small></small></header>
        <button id="journal-close" aria-label="收起拾景册" type="button"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"><path d="M6 6l12 12M6 18 18 6"/></svg></button>
        <ol tabindex="0" aria-label="此行拾景">${keys.map(key=>{
          const [name,action]=wishes[key];
          return `<li data-wish="${key}"><span>${icon(key)}</span><i class="ink-seal" hidden aria-label="已拾">${stamp(name)}</i><div><strong>${TrailInk(name)}</strong><small>${action}</small></div></li>`;
        }).join('')}</ol>
        <div class="journal-more" hidden>下滑阅览<svg viewBox="0 0 16 8" fill="none" stroke="currentColor"><path d="m2 1 6 5 6-5"/></svg></div>
      </section>
      <div id="trail-whisper" role="status"></div>
      <div id="journal-award" role="status" aria-atomic="true" hidden></div>
      <div id="mountain-letter" role="status"><div><span></span><span></span><i>${TrailInk('青城','column')}</i></div></div>`;
    overlay.append(layer);
    const byId=id=>layer.querySelector('#'+id);
    const toggle=byId('journal-toggle'),page=byId('journal-page'),close=byId('journal-close');
    const shade=byId('journal-shade');
    const ridges=page.querySelector('canvas'),list=page.querySelector('ol'),more=page.querySelector('.journal-more');
    const hint=byId('trail-whisper'),letter=byId('mountain-letter'),counter=page.querySelector('header small');
    const medal=page.querySelector('header i'),received=new Set(),lastHint=new Map();
    const loading=document.getElementById('loading'),weather=overlay.querySelector('#weather-options');
    const events=new AbortController(),listener={capture:true,signal:events.signal};
    const award=byId('journal-award'),queue=[],reduced=matchMedia('(prefers-reduced-motion: reduce)');
    let time=0,letterUntil=0,hintUntil=0,guideKey='',placedUntil=0;
    let dwell,flight;
    function dismissAwards(){
      clearTimeout(dwell);
      flight?.cancel();flight=null;
      queue.length=0;
      award.hidden=true;award.replaceChildren();
    }
    function showAward(){
      if(!queue.length||!page.hidden)return;
      const {title,n}=queue.shift();
      award.classList.remove('filing');
      award.innerHTML='<i aria-hidden="true">'+stamp(title)+'</i><div><small>'+
        (n?TrailInk('已解锁')+'<em>'+n+' / '+keys.length+'</em>':TrailInk('诸景皆遇'))+
        '</small><strong>'+TrailInk(title)+'</strong></div>';
      award.hidden=false;
      dwell=setTimeout(fileAward,2200);
    }
    function fileAward(){
      const seal=award.firstElementChild;
      const from=seal.getBoundingClientRect(),to=toggle.querySelector('svg').getBoundingClientRect();
      const dx=to.left+to.width/2-from.left-from.width/2;
      const dy=to.top+to.height/2-from.top-from.height/2;
      // The WebView can be portrait while the game is rotated clockwise.
      const [x,y]=document.documentElement.classList.contains('trail-rotated')?[dy,-dx]:[dx,dy];
      award.classList.add('filing');
      flight=seal.animate(reduced.matches?[{opacity:1},{opacity:0}]:[
        {transform:'rotate(-7deg)',opacity:1},
        {transform:'translate(0,-5px) rotate(-4deg) scale(1.06)',offset:.19},
        {transform:'translate('+x*.42+'px,'+y*.69+'px) rotate(7deg) scale(.76)',offset:.64,opacity:1},
        {transform:'translate('+x+'px,'+y+'px) rotate(0deg) scale(.23)',opacity:0}
      ],{duration:reduced.matches?200:730,easing:'cubic-bezier(.46,0,.28,1)',fill:'forwards'});
      flight.onfinish=()=>{
        flight=null;award.hidden=true;award.replaceChildren();
        if(!reduced.matches)toggle.animate([{transform:'scale(1)'},{transform:'scale(1.1)',boxShadow:'0 0 18px #ffdf91ba'},{transform:'scale(1)'}],{duration:420});
        showAward();
      };
    }
    function scrollHint(){
      more.hidden=list.scrollTop+list.clientHeight>=list.scrollHeight-2;
    }
    const resize=new ResizeObserver(()=>{
      if(page.hidden)return;
      // Fit an integral number of rows between the title and the painted footer.
      const h=list.clientHeight;
      const rows=Math.max(1,Math.min(keys.length/2,Math.floor(h/55)));
      list.style.setProperty('--row-height',Math.max(55,h/rows)+'px');
      landscape(ridges);scrollHint();
    });
    resize.observe(list);resize.observe(ridges);
    list.onscroll=scrollHint;
    // The browser doesn't translate native vertical scrolling after a CSS quarter-turn.
    let drag=null;
    list.onpointerdown=e=>{
      if(!e.isPrimary||!document.documentElement.classList.contains('trail-rotated'))return;
      list.setPointerCapture(e.pointerId);
      drag={id:e.pointerId,x:e.clientX,top:list.scrollTop};
    };
    list.onpointermove=e=>{
      if(drag?.id===e.pointerId)list.scrollTop=drag.top+e.clientX-drag.x;
    };
    list.onlostpointercapture=()=>{drag=null;};
    function expand(open){
      page.hidden=!open;shade.hidden=!open;
      document.body.classList.toggle('journal-open',open);
      toggle.setAttribute('aria-expanded',String(open));
      if(open){
        dismissAwards();
        toggle.classList.remove('new-print');
        hintUntil=letterUntil=0;
        hint.classList.remove('show');letter.classList.remove('show');
        close.focus({preventScroll:true});
        scrollHint();
      }else toggle.focus({preventScroll:true});
    }
    toggle.onclick=()=>expand(page.hidden);
    close.onclick=()=>expand(false);
    shade.onpointerdown=()=>expand(false);
    document.addEventListener('keydown',event=>{
      if(page.hidden)return;
      if(event.code==='Escape')expand(false);
      if(event.key==='Tab'){
        event.preventDefault();
        (document.activeElement===close?list:close).focus({preventScroll:true});
      }
    },listener);
    function count(){
      const n=received.size,total=keys.length;
      counter.textContent='已拾'+numeral[n]+'景 · 共'+numeral[total]+'景';
      toggle.setAttribute('aria-label','山行拾景，'+counter.textContent);
      medal.hidden=n<total;
      page.querySelector('header span').hidden=!medal.hidden;
    }
    const saveKey='qingcheng-journal-v1';
    function savedKeys(){
      try{
        const saved=JSON.parse(localStorage.getItem(saveKey)||'[]');
        if(Array.isArray(saved))return saved.filter(k=>typeof k==='string'&&Object.prototype.hasOwnProperty.call(wishes,k));
      }catch{}
      return [];
    }
    function restore(){
      for(const key of savedKeys())if(keys.includes(key))mark(key);
      count();
    }
    restore();
    window.addEventListener('storage',e=>{if(e.key===saveKey)restore();},{signal:events.signal});
    function whisper(key,words){
      hint.innerHTML=icon(key)+'<span>'+TrailInk(words)+'</span>';
      hint.classList.add('show');
      hintUntil=time+5.8;
    }
    function placed(){
      placedUntil=time+1.2;
      if(guideKey==='leaf')hint.classList.remove('show');
    }
    function pending(key){
      return keys.includes(key)&&!received.has(key)&&(key!=='leaf'||time>=placedUntil);
    }
    function mark(key){
      if(received.has(key))return;
      const row=list.children[keys.indexOf(key)];
      if(!row)return;
      received.add(key);
      row.querySelector('i').hidden=false;
      row.querySelector('span').hidden=true;
      row.querySelector('small').textContent=wishes[key][2];
      return true;
    }
    function earn(key){
      if(!mark(key))return;
      try{
        localStorage.setItem(saveKey,JSON.stringify([...new Set([...savedKeys(),...received])]));
      }catch{}
      count();
      if(!page.hidden)return;
      toggle.classList.add('new-print');
      hintUntil=0;hint.classList.remove('show');
      queue.push({title:wishes[key][0],n:received.size});
      if(!medal.hidden)queue.push({title:'青城山行',n:0});
      if(award.hidden)showAward();
    }
    function read(lines,onLeft){
      const spans=letter.querySelectorAll('span');
      lines.forEach((line,i)=>spans[i].innerHTML=TrailInk(line,'column'));
      letter.classList.toggle('on-left',onLeft);
      letter.classList.add('show');
      letterUntil=time+7.8;
      hintUntil=0;
      hint.classList.remove('show');
      earn('letter');
    }
    function update(t){
      time=t;
      if(t>=letterUntil)letter.classList.remove('show');
      if(t>=hintUntil)hint.classList.remove('show');
      return page.hidden&&!overlay.hidden&&!document.hidden&&loading.hidden&&(!weather||weather.hidden);
    }
    function guide(key,site){
      if(time<letterUntil||!award.hidden)return false;
      if(guideKey!==key){
        guideKey=key;
        hint.classList.remove('show');
        hintUntil=time+.28;
      }
      if(!key||time<1.3)return false;
      const previous=lastHint.get(key);
      if(time>=hintUntil&&(!previous||previous.site!==site||time-previous.time>23)){
        lastHint.set(key,{site,time});
        whisper(key,wishes[key][3]);
      }
      return true;
    }
    return {read,earn,placed,pending,guide,update,dispose(){dismissAwards();events.abort();resize.disconnect();expand(false);layer.remove();}};
  };
})();
