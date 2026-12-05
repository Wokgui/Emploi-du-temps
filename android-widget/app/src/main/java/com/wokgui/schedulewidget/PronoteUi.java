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
                const monday=kind==='today'?mondayOf(window.edtViewedDate757?window.edtViewedDate757():new Date()):(window.edtViewedMonday757?window.edtViewedMonday757():mondayOf(new Date()));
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
              function tr(fr,en,de){const lang=String(document.documentElement.lang||'fr').toLowerCase();return lang.startsWith('en')?en:lang.startsWith('de')?de:fr}
              function statusLabel(c){return c.badge==='Annulé'?tr('Annulé','Cancelled','Entfällt'):c.badge==='Déplacé'?tr('Déplacé','Moved','Verlegt'):''}
              // The physical-touch router calls target.onclick, not click listeners.
              // Capture the exact course at construction time, before display state is restored.
              window.pronoteBindCourse782=function(cell,c){
                if(!selected()||!c)return;
                cell.__pronoteCourse782=c;cell.onclick=function(){showDetails(c);return false};
                const label=statusLabel(c);
                if(!label)return;
                cell.classList.add(c.badge==='Annulé'?'pronoteCancelled782':'pronoteMoved782');
                if(c.badge==='Annulé'){cell.classList.remove('current');const current=cell.querySelector('.badge');if(current)current.remove()}
                const caption=cell.querySelector('.cellLabel,.label');
                if(caption){
                  caption.querySelectorAll('.courseBadgePill').forEach(p=>p.remove());
                  const tag=document.createElement('span');tag.className='pronoteStatusBadge782';tag.textContent=label;
                  caption.parentElement.appendChild(tag);
                }
              };
              function modal(id,title){
                const previous=document.getElementById(id);if(previous)return null;
                const dialog=document.createElement('div');dialog.id=id;dialog.className='modal show';dialog.setAttribute('role','dialog');dialog.setAttribute('aria-modal','true');
                const sheet=document.createElement('div');sheet.className='sheet';
                const heading=document.createElement('h3');heading.textContent=title;sheet.appendChild(heading);
                dialog.appendChild(sheet);document.body.appendChild(dialog);return {dialog,sheet};
              }
              function button(label,primary,action){
                const b=document.createElement('button');b.type='button';b.className='btn'+(primary?' primary':'');b.textContent=label;b.addEventListener('click',action);return b;
              }
              function showDetails(c){
                const m=modal('pronoteDetails782',tr('Cours PRONOTE','PRONOTE class','PRONOTE-Unterricht'));if(!m)return;
                function field(id,title,value){const box=document.createElement('div');box.className='field';const caption=document.createElement('label');caption.htmlFor=id;caption.textContent=title;const input=document.createElement('input');input.id=id;input.value=value||'';input.readOnly=true;box.append(caption,input);m.sheet.appendChild(box)}
                field('pronoteCourse782',tr('Cours','Class','Unterricht'),c.label);
                field('pronoteRoom782',tr('Salle','Room','Raum'),c.room);
                field('pronoteTime782',tr('Horaires','Times','Uhrzeiten'),c.start+' – '+c.end);
                if(statusLabel(c))field('pronoteState782',tr('Statut','Status','Status'),statusLabel(c));
                const row=document.createElement('div');row.className='pronoteDialogActions782';
                row.appendChild(button(tr('Fermer','Close','Schließen'),true,()=>m.dialog.remove()));m.sheet.appendChild(row);
                m.dialog.onclick=e=>{if(e.target===m.dialog)m.dialog.remove()};
              }
              window.showExitConfirmation782=function(){
                const m=modal('exitConfirmation782',tr('Quitter l’application ?','Exit the app?','App verlassen?'));if(!m)return true;
                const row=document.createElement('div');row.className='pronoteDialogActions782 exitActions782';
                row.append(button(tr('Annuler','Cancel','Abbrechen'),false,()=>m.dialog.remove()),button(tr('Confirmer','Confirm','Bestätigen'),true,()=>AndroidSchedule.confirmExit()));
                m.sheet.appendChild(row);m.dialog.onclick=e=>{if(e.target===m.dialog)m.dialog.remove()};return true;
              };
              window.refreshPronoteDisplay=function(){install();if(typeof mode!=='undefined'){if(mode==='week')renderWeek();else if(mode==='today')renderToday()}ensure()};
              var css=document.createElement('style');css.textContent=`
                html body #courseForm .saveLastLine{display:flex!important;justify-content:center!important;margin-top:7px!important}
                html body #courseForm:has(#deleteCourse[hidden]) .sheetActions{display:flex!important;justify-content:center!important}
                html body #courseForm:has(#deleteCourse[hidden]) .rightActions{display:flex!important;width:100%!important;justify-content:center!important}
                html body #courseForm:has(#deleteCourse[hidden]) .leftActions85{display:none!important}
                html body #courseForm:has(#deleteCourse[hidden]) #cancelEdit,html body #courseForm .saveLastLine button,html body .pronoteDialogActions782 .btn{box-sizing:border-box!important;width:132px!important;max-width:100%!important;min-height:42px!important;padding:9px 12px!important;font-family:inherit!important;font-size:.85rem!important;font-weight:760!important;line-height:1.2!important;text-align:center!important}
                #pronoteDetails782,#exitConfirmation782{z-index:2000!important}
                html body #pronoteDetails782 .field label,html body #pronoteDetails782 .field input{text-align:center!important}
                #exitConfirmation782{z-index:2001!important;align-items:center!important;justify-content:center!important}
                html body #exitConfirmation782 .sheet{box-sizing:border-box!important;width:92vw!important;max-width:440px!important;min-height:156px!important;margin:auto!important;padding:24px 20px 22px!important;border-radius:6px!important;display:flex!important;flex-direction:column!important;justify-content:center!important}
                html body #exitConfirmation782 .sheet h3{text-align:center!important;margin:0 0 30px!important;font-size:1.12rem!important}
                html body #exitConfirmation782 .exitActions782{margin-top:0!important;gap:14px!important}
                .pronoteDialogActions782{display:flex;justify-content:center;gap:10px;margin-top:14px}
                .pronoteDialogActions782.exitActions782{justify-content:space-between}
                .pronoteDialogActions782.exitActions782 .btn{flex:1;max-width:none!important}
                .pronoteDialogActions782 .btn.primary{background:var(--blue,#0877f9)!important;border-color:var(--blue,#0877f9)!important;color:#fff!important}
                html body #settingsSheet #settingsTitle{font-size:1.16rem!important}
                html body #settingsSheet{--settings86-heading-size:1.02rem!important}
                html body #settingsSheet>.settingsSection86,html body #settingsSheet>#advancedSettings85{margin-top:13px!important;margin-bottom:3px!important}
                html body #settingsSheet #pronoteSettings781>.settingTitle{font-size:1.02rem!important}
                html body #viewWeek #weekGrid#weekGrid#weekGrid .wc.pronoteCancelled782,html body #todayList#todayList .todayCourse.pronoteCancelled782{background:#eef0f3!important;background-color:#eef0f3!important;border-color:#cbd2da!important;color:#64748b!important}
                html body #viewWeek #weekGrid#weekGrid#weekGrid .wc.pronoteCancelled782:before,html body #todayList#todayList .todayCourse.pronoteCancelled782:before{display:none!important}
                html body #viewWeek #weekGrid#weekGrid#weekGrid .wc.pronoteCancelled782 .cellLabel,html body #todayList#todayList .todayCourse.pronoteCancelled782 .label{color:#64748b!important;text-decoration:line-through!important}
                html body #viewWeek #weekGrid#weekGrid#weekGrid .wc .pronoteStatusBadge782,html body #todayList#todayList .todayCourse .pronoteStatusBadge782{display:block!important;visibility:visible!important;font-size:.62rem!important;line-height:1.1!important;font-weight:800!important;color:#9b3434!important;text-decoration:none!important}
                html body #viewWeek #weekGrid#weekGrid#weekGrid .wc.pronoteMoved782 .pronoteStatusBadge782,html body #todayList#todayList .todayCourse.pronoteMoved782 .pronoteStatusBadge782{color:#075fae!important}
              `;document.head.appendChild(css);var form=document.getElementById('courseForm');if(form){var save=form.querySelector('button[type=submit]');if(save){var line=document.createElement('div');line.className='saveLastLine';line.appendChild(save);form.appendChild(line)}}
              install();if(selected())window.refreshPronoteDisplay();
            })();
            """;
    }
}

