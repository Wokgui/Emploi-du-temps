const {chromium}=require('playwright');
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const {pathToFileURL}=require('url');
const root=path.resolve(__dirname,'../..'),chunks=path.resolve(process.env.EDT_UI_CHUNKS||'smoke-browser/chunks');
(async()=>{
 const browser=await chromium.launch({headless:true,...(process.env.EDT_BROWSER_CHANNEL?{channel:process.env.EDT_BROWSER_CHANNEL}:{})});
 try{
 const page=await browser.newPage({viewport:{width:412,height:915},isMobile:true,hasTouch:true});
 await page.addInitScript(()=>{
   window.__pronoteSelected=false;
   window.__pronoteSaves=[];
   window.__pronoteFixture='normal';
   window.__exitConfirmed=0;
   window.AndroidSchedule=new Proxy({},{get(t,k){return (...args)=>{
     if(k==='confirmExit'){window.__exitConfirmed++;return true}
     if(k==='isPronoteSelected')return window.__pronoteSelected;
     if(k==='pronoteStatus')return window.__pronoteSelected?'PRONOTE : 7 cours reçus':'Saisie manuelle';
     if(k==='loadEffectiveCourses'){
       if(!window.__pronoteSelected)return '{}';
       const courses=[{start:'08:00',end:'09:00',label:'PRONOTE '+args[0],room:'P99',slot:1,badge:'Annulé'},{start:'10:00',end:'11:00',label:'PRONOTE '+args[0],room:'P98',slot:3,badge:'Déplacé'}];
       if(window.__pronoteFixture==='holiday'||(window.__pronoteFixture==='emptyToday'&&args[0]===window.__emptyDate))return JSON.stringify({dayOff:false,courses:[]});
       if(window.__pronoteFixture==='late'&&args[0]===window.__lateDate)courses.push({start:'14:00',end:'15:00',label:'Dernier cours',room:'P97',slot:6});
       return JSON.stringify({dayOff:false,courses});
     }
     if(k==='loadSchedule')return '';
     if(k==='saveSchedule'){window.__pronoteSaves.push(args[0]);return true}
     if(k==='loadUiSettings')return '{"language":"fr","theme":"blue"}';
     if(k==='loadAdvancedSettings')return '{"cycleLength":2}';
     if(k==='listProfiles')return '{"current":"main","profiles":[{"id":"main","name":"Principal"}]}';
     if(k==='loadWidgetPalette')return 'vivid';
     if(k==='loadLanguagePacks'||String(k).startsWith('list')||String(k).startsWith('supported'))return '[]';
     return '{}';
   }}});
   window.alert=()=>{};window.confirm=()=>true;
 });
 await page.goto(pathToFileURL(path.join(root,'app/src/main/assets/index.html')).href);
 for(const name of fs.readdirSync(chunks).sort()){
   await page.evaluate(fs.readFileSync(path.join(chunks,name),'utf8')+'\n//# sourceURL='+name);
   await page.evaluate(()=>new Promise(r=>requestAnimationFrame(r)));
 }
 await page.waitForFunction(()=>window.__pronote782);
 await page.evaluate(()=>{window.setModeFromAndroid('week');window.__manualBefore=JSON.stringify(weeks);window.__savedBefore=window.__pronoteSaves.length;window.__pronoteSelected=true;window.refreshPronoteDisplay()});
 await page.waitForFunction(()=>document.querySelector('#weekGrid .cellLabel')?.textContent.includes('PRONOTE')||[...document.querySelectorAll('#weekGrid .cellLabel')].some(x=>x.textContent.includes('PRONOTE')));
 const first=await page.locator('#weekGrid .cellLabel').allTextContents();
 assert.ok(first.some(x=>x.includes('PRONOTE')));
 const cancelled=page.locator('#weekGrid .wc.pronoteCancelled782').first();
 assert.equal(await cancelled.locator('.pronoteStatusBadge782').textContent(),'Annulé');
 assert.equal(await cancelled.locator('.cellLabel').evaluate(el=>getComputedStyle(el).textDecorationLine),'line-through');
 await cancelled.tap();
 assert.match(await page.locator('#pronoteCourse782').inputValue(),/^PRONOTE /);
 assert.equal(await page.locator('#pronoteRoom782').inputValue(),'P99');
 assert.equal(await page.locator('#pronoteTime782').inputValue(),'08:00 – 09:00');
 assert.equal(await page.locator('#pronoteState782').inputValue(),'Annulé');
 const aligned=await page.locator('#pronoteDetails782 .field label,#pronoteDetails782 .field input').evaluateAll(els=>els.map(el=>getComputedStyle(el).textAlign));
 assert.ok(aligned.length>=6&&aligned.every(x=>x==='center'),JSON.stringify(aligned));
 await page.locator('#pronoteDetails782 button').click();
 await page.locator('#weekGrid .wc.pronoteMoved782').first().tap();
 assert.equal(await page.locator('#pronoteRoom782').inputValue(),'P98');
 assert.equal(await page.locator('#pronoteTime782').inputValue(),'10:00 – 11:00');
 await page.locator('#pronoteDetails782 button').click();
 assert.ok(!(await page.locator('#weekGrid .wh.timecol').allTextContents()).some(x=>x.includes('17:00')));
 // Vacation: every configured hour remains, even though the entire week is empty.
 await page.evaluate(()=>{window.__pronoteFixture='holiday';window.refreshPronoteDisplay()});
 const holiday=await page.evaluate(()=>({slots:slots.map(s=>s.start+'|'+s.end),rows:[...document.querySelectorAll('#weekGrid .wh.timecol')].map(e=>(e.textContent.match(/\d{2}:\d{2}/g)||[]).join('|')),courses:document.querySelectorAll('#weekGrid .wc.has').length}));
 assert.equal(holiday.courses,0);assert.ok(holiday.slots.every(t=>holiday.rows.includes(t)),JSON.stringify(holiday));
 // A single late lesson on Friday retains all previous rows and removes only later ones.
 await page.evaluate(()=>{const d=new Date(window.edtViewedMonday757());d.setDate(d.getDate()+4);window.__lateDate=d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');window.__pronoteFixture='late';window.refreshPronoteDisplay()});
 const late=await page.evaluate(()=>({rows:[...document.querySelectorAll('#weekGrid .wh.timecol')].map(e=>(e.textContent.match(/\d{2}:\d{2}/g)||[]).join('|')).filter(Boolean),until:slots.filter(s=>s.start<'14:00').map(s=>s.start+'|'+s.end),n:[...document.querySelectorAll('#weekGrid .wc.has')].filter(e=>e.textContent.includes('Dernier cours')).length}));
 assert.equal(late.n,1);assert.equal(late.rows.at(-1),'14:00|15:00');assert.ok(late.until.every(t=>late.rows.includes(t)),JSON.stringify(late));
 await page.evaluate(()=>{window.__pronoteFixture='normal';window.refreshPronoteDisplay()});
 await page.evaluate(()=>window.showExitConfirmation782());
 const exit=page.locator('#exitConfirmation782');
 await exit.waitFor({state:'visible'});
 const cancel=exit.getByRole('button',{name:'Annuler'}),confirm=exit.getByRole('button',{name:'Confirmer'});
 const cb=await cancel.boundingBox(),fb=await confirm.boundingBox();
 assert.ok(Math.abs(cb.width-fb.width)<2 && Math.abs(cb.height-fb.height)<2 && cb.x<fb.x);
 const exitSheet=await exit.locator('.sheet').boundingBox(),exitHeading=await exit.locator('h3').boundingBox();
 assert.ok(exitSheet.width>=350&&exitSheet.height>=140&&cb.y-(exitHeading.y+exitHeading.height)>=24,JSON.stringify({exitSheet,exitHeading,cb}));
 await cancel.click();await exit.waitFor({state:'detached'});
 await page.evaluate(()=>window.showExitConfirmation782());await confirm.click();
 await page.waitForFunction(()=>window.__exitConfirmed===1);
 await page.evaluate(()=>document.getElementById('exitConfirmation782').remove());
 await page.locator('#weekNext757').click();
 await page.waitForFunction(before=>{const now=[...document.querySelectorAll('#weekGrid .cellLabel')].map(x=>x.textContent);return now.some(x=>x.includes('PRONOTE')&&!before.includes(x))},first);
 await page.evaluate(()=>{window.setModeFromAndroid('today');window.refreshPronoteDisplay()});
 await page.waitForFunction(()=>document.querySelector('#todayList')?.textContent.includes('PRONOTE'));
 const viewedKey=await page.evaluate(()=>{const d=window.edtViewedDate757();return d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0')});
 assert.ok((await page.locator('#todayList').textContent()).includes('PRONOTE '+viewedKey));
 await page.evaluate(key=>{window.__emptyDate=key;window.__pronoteFixture='emptyToday';window.refreshPronoteDisplay()},viewedKey);
 assert.equal(await page.locator('#todayList .todayCourse').count(),0);
 assert.equal(await page.locator('#todayProgress').evaluate(e=>e.style.width),'0%');
 assert.equal(await page.locator('#scaleStart').textContent(),'');
 await page.evaluate(()=>{window.__pronoteFixture='normal';window.refreshPronoteDisplay()});
 await page.locator('#todayList .todayCourse.pronoteMoved782').tap();
 assert.equal(await page.locator('#pronoteRoom782').inputValue(),'P98');
 await page.locator('#pronoteDetails782 button').click();
 const todayBefore=await page.evaluate(()=>window.edtViewedDate757().getTime());
 await page.locator('#todayNext757').click();
 await page.waitForFunction(before=>window.edtViewedDate757().getTime()!==before,todayBefore);
 await page.locator('#todayList .todayCourse.pronoteCancelled782').tap();
 assert.equal(await page.locator('#pronoteRoom782').inputValue(),'P99');
 assert.equal(await page.locator('#pronoteCourse782').inputValue(),await page.evaluate(()=>{const d=window.edtViewedDate757();return 'PRONOTE '+d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0')}));
 await page.locator('#pronoteDetails782 button').click();
 const result=await page.evaluate(()=>({manualUntouched:JSON.stringify(weeks)===window.__manualBefore,noWrites:window.__pronoteSaves.length===window.__savedBefore}));
 assert.equal(result.manualUntouched,true);assert.equal(result.noWrites,true);
 await page.evaluate(()=>{window.__pronoteSelected=false;window.setModeFromAndroid('week');window.refreshPronoteDisplay()});
 await page.waitForFunction(()=>!document.querySelector('#weekGrid')?.textContent.includes('PRONOTE'));
 await page.evaluate(()=>{window.setModeFromAndroid('edit');window.openEditor(null)});
 await page.waitForFunction(()=>document.getElementById('modal').getAttribute('data-edt-open')==='true'||document.getElementById('modal').classList.contains('show'));
 const form=page.locator('#courseForm');
 const saveBox=await form.locator('button[type=submit]').boundingBox(),cancelBox=await form.locator('#cancelEdit').boundingBox();
 assert.ok(saveBox && cancelBox && Math.abs(saveBox.width-cancelBox.width)<2 && Math.abs(saveBox.height-cancelBox.height)<2 && Math.abs(saveBox.x-cancelBox.x)<2 && saveBox.y>cancelBox.y);
 await form.locator('#cancelEdit').click();
 const typography=await page.evaluate(()=>{const title=document.getElementById('settingsTitle'),category=document.querySelector('#settingsSheet>.settingsSection86>summary');return {title:parseFloat(getComputedStyle(title).fontSize),category:parseFloat(getComputedStyle(category).fontSize),space:parseFloat(getComputedStyle(category.parentElement).marginTop)}});
 assert.ok(typography.title>typography.category&&typography.space>=13,JSON.stringify(typography));
 // Native widget routing is checked at source level; no physical launcher is simulated here.
 const native=name=>fs.readFileSync(path.join(root,'app/src/main/java/com/wokgui/schedulewidget',name+'.java'),'utf8');
 const sync=native('PronoteSync'),provider=native('ScheduleWidgetProvider'),store=native('ScheduleStore'),upcoming=native('UpcomingCoursesService'),condensed=native('CondensedCoursesService');
 assert.match(sync,/write\(c,id,next\)[\s\S]*if\(id.equals\(key\(c\)\)\)[\s\S]*refresh\(c\)/);
 assert.match(sync,/refreshAfterScheduleChange\(app\)/);
 assert.match(sync,/setPeriodic\(15\*60\*1000L\)\.setPersisted\(true\)/);
 assert.match(provider,/refreshAfterScheduleChange\(Context context\)[\s\S]*updateAll\(context\)[\s\S]*scheduleNextBoundary\(context\)/);
 assert.match(provider,/Class<\?>\[\] providers=\{ScheduleWidgetProvider.class,ScheduleWidgetCondensedProvider.class,ScheduleWidgetMiniProvider.class\}/);
 assert.match(provider,/manager.updateAppWidget\(widgetId,views\)[\s\S]*manager.notifyAppWidgetViewDataChanged\(widgetId,R.id.upcomingList\)/);
 assert.match(provider,/ACTION_MY_PACKAGE_REPLACED[\s\S]*PronoteSync.schedule\(context\);PronoteSync.refreshSoon\(context\)/);
 assert.match(sync,/setTimeoutAfter\(45000L\)/);
 assert.doesNotMatch(sync,/ic_popup_sync/);
 assert.match(sync,/visibleScheduleChanged\(previous,parsed/);
 assert.match(sync,/AUTO_COOLDOWN_MS=10\*60\*1000L/);
 const job=native('PronoteJobService');assert.match(job,/jobFinished\(p, false\)/);
 const progress=native('WidgetDayProgress');assert.match(progress,/return 1000/);
 assert.match(provider,/onDisabled\(Context context\)[\s\S]*ids.length>0[\s\S]*scheduleNextBoundary\(context\);return;[\s\S]*cancelBoundary\(context\)/);
 assert.match(store,/PronoteSync.courses\(context, date\)/);
 assert.equal((upcoming.match(/onDataSetChanged\(\) \{ reload\(\); \}/g)||[]).length,2);
 assert.match(condensed,/onDataSetChanged\(\) \{ reload\(\); \}/);
 for(const source of [upcoming,condensed])assert.match(source,/ScheduleStore.getCourses\(context,/);
 assert.match(fs.readFileSync(path.join(root,'app/src/main/AndroidManifest.xml'),'utf8'),/android.intent.action.MY_PACKAGE_REPLACED/);
 // All three widget formats filter cancellations before building their rows.
 assert.equal((upcoming.match(/WidgetCourses\.visible\(ScheduleStore\.getCourses\(context,/g)||[]).length,2);
 assert.match(condensed,/WidgetCourses\.visible\(ScheduleStore\.getCourses\(context,/);
 assert.match(progress,/WidgetCourses\.visible\(courses\)\.isEmpty\(\)/);
 assert.match(condensed,/setTextViewText\(R.id.rowCondensedMeta, meta\)/);
 assert.match(condensed,/setTextViewText\(R.id.rowCondensedRoom, room\)/);
 for(const file of ['widget_adaptive_condensed_row.xml','widget_course_row.xml']){
   const xml=fs.readFileSync(path.join(root,'app/src/main/res/layout',file),'utf8');
   assert.match(xml,/rowCondensedMeta"[^>]+android:gravity="center"/);
   assert.match(xml,/rowCondensedRoom"[^>]+android:gravity="end\|center_vertical"/);
 }
 const modes=native('WidgetModeStore');
 assert.match(modes,/date.add\(Calendar.DAY_OF_YEAR,dayOffset/);
 assert.match(modes,/offset=reset\?0:Math.min/);
 assert.match(provider,/WidgetModeStore.navigate\(context,id,ACTION_DATE_TODAY.equals\(action\)\)/);
 assert.match(provider,/setOnClickPendingIntent\(R.id.widgetToday,datePending/);
 assert.match(provider,/setOnClickPendingIntent\(R.id.widgetNext,datePending/);
 for(const source of [upcoming,condensed]){assert.match(source,/WidgetModeStore.displayDate\(context,widgetId,now\)/);assert.doesNotMatch(source,/add < 21/)}
 for(const file of ['widget_schedule.xml','widget_schedule_adaptive.xml']){
   const xml=fs.readFileSync(path.join(root,'app/src/main/res/layout',file),'utf8');assert.match(xml,/widgetToday[\s\S]*widgetNext/);
   for(const id of ['widgetToday','widgetNext']){
     const button=xml.match(new RegExp('<ImageView android:id="@\\+id/'+id+'"[^>]+/>'))?.[0]||'';
     assert.match(button,/android:layout_width="24dp" android:layout_height="24dp"/);
     assert.match(button,/android:padding="4dp" android:scaleType="centerInside"/);
   }
 }
 assert.doesNotMatch(fs.readFileSync(path.join(root,'app/src/main/res/layout/activity_main.xml'),'utf8'),/android:indeterminate="true"/);
 console.log('Dated widgets, empty current day, exit dialog and startup indicator passed (widget routing source checks)');
 console.log('PRONOTE holiday grid, last occupied row across days, centered detail fields, date navigation, manual preservation and native widget routing passed');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});

