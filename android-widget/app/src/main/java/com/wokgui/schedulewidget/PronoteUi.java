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
                  try{weeks[letter]=window.pronoteDisplayWeek782(letter,kind);return old.apply(this,arguments)}
                  finally{weeks[letter]=prior;state=priorState}
                };
                wrapped.__pronote782=true;window[name]=wrapped;
                if(name==='renderWeek')renderWeek=wrapped;else renderToday=wrapped;
              }
              function install(){wrap('renderWeek','week');wrap('renderToday','today');ensure()}
              document.addEventListener('click',function(e){
                if(!selected()||!e.target.closest)return;
                var cell=e.target.closest('#weekGrid .wc,#todayList .todayCourse:not(.gap):not(.lunch)');
                if(cell){
                  e.preventDefault();e.stopImmediatePropagation();
                  var label=cell.querySelector('.cellLabel,.label'),room=cell.querySelector('.cellRoom,.room');
                  if(!label||cell.matches('.gapCell,.lunchCell,.emptyCell'))return;
                  var modal=document.getElementById('modal');
                  if(!modal)return;
                  var dialog=document.createElement('div');dialog.className='modal show';dialog.style.zIndex='100';
                  var sheet=document.createElement('div');sheet.className='sheet';
                  var heading=document.createElement('h3');heading.textContent='Cours PRONOTE';sheet.appendChild(heading);
                  function field(title,value){var box=document.createElement('div');box.className='field';var caption=document.createElement('label');caption.textContent=title;var input=document.createElement('input');input.value=value;input.readOnly=true;box.appendChild(caption);box.appendChild(input);sheet.appendChild(box)}
                  field('Cours',label.textContent.trim());field('Salle',room?room.textContent.trim().replace(/^salle +/i,'').split(' · ')[0]:'');
                  var save=document.createElement('button');save.type='button';save.className='btn primary';save.textContent='Fermer';save.style.cssText='display:block;margin:10px auto 0';save.onclick=function(){dialog.remove()};sheet.appendChild(save);dialog.appendChild(sheet);document.body.appendChild(dialog);
                }
              },true);
              window.refreshPronoteDisplay=function(){install();if(typeof mode!=='undefined'){if(mode==='week')renderWeek();else if(mode==='today')renderToday()}ensure()};
              var css=document.createElement('style');css.textContent='#courseForm .sheetActions{position:relative;display:grid;grid-template-columns:1fr 1fr 1fr;align-items:center}#courseForm .rightActions{display:contents}#courseForm #cancelEdit{grid-column:3;grid-row:1;justify-self:end}#courseForm button[type=submit]{grid-column:2;grid-row:1;justify-self:center}#courseForm #deleteCourse{grid-column:1;grid-row:1;justify-self:start}';document.head.appendChild(css);
              install();if(selected())window.refreshPronoteDisplay();
            })();
            """;
    }
}
