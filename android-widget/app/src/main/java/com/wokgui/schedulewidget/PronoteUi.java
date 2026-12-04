package com.wokgui.schedulewidget;
final class PronoteUi {
    static String script() {
        return """
            (function(){
              if(window.__pronote782)return;window.__pronote782=true;
              function selected(){try{return window.AndroidSchedule&&AndroidSchedule.isPronoteSelected()===true}catch(e){return false}}
              window.isPronoteDisplay782=selected;
              function key(date){return date.getFullYear()+'-'+String(date.getMonth()+1).padStart(2,'0')+'-'+String(date.getDate()).padStart(2,'0')}
              function dateForDay(monday,day){const date=new Date(monday);date.setDate(date.getDate()+(Number(day)===1?6:Number(day)-2));return date}
              function mondayOf(date){const d=new Date(date);d.setDate(d.getDate()-((d.getDay()+6)%7));return d}
              function actualDay(date){const raw=AndroidSchedule.loadEffectiveCourses(key(date));const data=JSON.parse(raw||'{}');return Array.isArray(data.courses)?data.courses:[]}
              function projection(monday,original){
                const result={};for(const day of [1,2,3,4,5,6,7])result[day]={...(original&&original[day]||{}),enabled:true,courses:actualDay(dateForDay(monday,day))};return result;
              }
              window.pronoteDisplayWeek782=function(letter,kind){
                if(!selected())return null;
                const monday=kind==='today'?mondayOf(new Date()):(window.edtViewedMonday757?window.edtViewedMonday757():mondayOf(new Date()));
                return projection(monday,weeks[letter]);
              };
              function status(){try{return String(AndroidSchedule.pronoteStatus()||'')}catch(e){return ''}}
              function ensure(){
                var sheet=document.getElementById('settingsSheet');if(!sheet)return;
                var box=document.getElementById('pronoteSettings781');
                if(!box){
                  box=document.createElement('div');box.id='pronoteSettings781';box.className='settingBox';
                  var title=document.createElement('div');title.className='settingTitle';title.textContent='Source de l’emploi du temps';
                  var button=document.createElement('button');button.type='button';button.className='settingsAction';button.textContent='Saisie manuelle / PRONOTE';
                  button.style.cssText='display:block;margin:8px auto;width:95%;font-size:.78rem;font-weight:600;padding:8px 10px';button.onclick=function(){if(window.AndroidSchedule&&AndroidSchedule.configurePronote)AndroidSchedule.configurePronote()};
                  var info=document.createElement('div');info.id='pronoteStatus782';info.style.cssText='font-size:.72rem;text-align:center;overflow-wrap:anywhere';
                  box.appendChild(title);box.appendChild(button);box.appendChild(info);sheet.insertBefore(box,sheet.querySelector('.settingsActions')||null);
                }
                var info=document.getElementById('pronoteStatus782');if(info)info.textContent=status();
              }
              function wrap(name,kind){
                const old=window[name];if(typeof old!=='function'||old.__pronote782)return;
                const wrapped=function(){
                  if(!selected())return old.apply(this,arguments);
                  const letter=kind==='today'?currentWeek:(window.edtWeekLetterForDate757&&window.edtViewedMonday757?window.edtWeekLetterForDate757(window.edtViewedMonday757()):activeWeek);
                  const prior=weeks[letter],priorState=state;
                  try{weeks[letter]=window.pronoteDisplayWeek782(letter,kind);const result=old.apply(this,arguments);bindCourses(kind,weeks[letter]);return result}
                  finally{weeks[letter]=prior;state=priorState}
                };
                wrapped.__pronote782=true;window[name]=wrapped;
                if(name==='renderWeek')renderWeek=wrapped;else renderToday=wrapped;
              }
              function install(){wrap('renderWeek','week');wrap('renderToday','today');ensure()}
              function bindCourses(kind,data){
                const root=document.getElementById(kind==='today'?'todayList':'weekGrid');if(!root)return;
                const courses=kind==='today'?(data[new Date().getDay()+1]?.courses||[]):Object.values(data).flatMap(d=>d.courses||[]);
                const cells=root.querySelectorAll(kind==='today'?'.todayCourse:not(.gap):not(.lunch)':'.wc.has');
                for(const cell of cells){
                  const normalized=v=>String(v||'').trim().toLowerCase();
                  const content=normalized(cell.textContent);
                  const matches=courses.filter(c=>c.label&&content.includes(normalized(c.label)));
                  const c=matches.find(c=>c.room&&content.includes(normalized(c.room)))||matches[0];
                  if(!c)continue;
                  if(c.badge==='Annulé'){cell.style.background='#eef0f3';cell.style.color='#64748b';const tag=document.createElement('span');tag.textContent='Annulé';tag.style.cssText='display:block;font-size:.65rem;color:#9b3434;font-weight:700';cell.appendChild(tag);const label=cell.querySelector('.cellLabel,.label');if(label)label.style.textDecoration='line-through';}
                  cell.addEventListener('click',function(e){e.preventDefault();e.stopImmediatePropagation();showDetails(c)},true);
                }
              }
              function showDetails(c){
                var dialog=document.createElement('div');dialog.className='modal show';dialog.style.zIndex='100';
                var sheet=document.createElement('div');sheet.className='sheet';
                var heading=document.createElement('h3');heading.textContent=c.badge==='Annulé'?'Cours annulé':'Cours PRONOTE';sheet.appendChild(heading);
                function field(title,value){var box=document.createElement('div');box.className='field';var caption=document.createElement('label');caption.textContent=title;var input=document.createElement('input');input.value=value||'';input.readOnly=true;box.appendChild(caption);box.appendChild(input);sheet.appendChild(box)}
                field('Cours',c.label);field('Salle',c.room);field('Horaires',c.start+' – '+c.end);
                var save=document.createElement('button');save.type='button';save.className='btn primary';save.textContent='Fermer';save.style.cssText='display:block;margin:10px auto 0';save.onclick=function(){dialog.remove()};sheet.appendChild(save);dialog.appendChild(sheet);document.body.appendChild(dialog);
              }
              window.refreshPronoteDisplay=function(){install();if(typeof mode!=='undefined'){if(mode==='week')renderWeek();else if(mode==='today')renderToday()}ensure()};
              var css=document.createElement('style');css.textContent='#courseForm .saveLastLine{display:flex;justify-content:center;margin-top:7px}';document.head.appendChild(css);var form=document.getElementById('courseForm');if(form){var save=form.querySelector('button[type=submit]');if(save){var line=document.createElement('div');line.className='saveLastLine';line.appendChild(save);form.appendChild(line)}}
              install();if(selected())window.refreshPronoteDisplay();
            })();
            """;
    }
}
