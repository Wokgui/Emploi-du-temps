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
   window.AndroidSchedule=new Proxy({},{get(t,k){return (...args)=>{
     if(k==='isPronoteSelected')return window.__pronoteSelected;
     if(k==='pronoteStatus')return window.__pronoteSelected?'PRONOTE : 7 cours reçus':'Saisie manuelle';
     if(k==='loadEffectiveCourses'){
       if(!window.__pronoteSelected)return '{}';
       return JSON.stringify({dayOff:false,courses:[{start:'08:00',end:'09:00',label:'PRONOTE '+args[0],room:'P99',slot:1}]});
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
 await page.locator('#weekNext757').click();
 await page.waitForFunction(before=>{const now=[...document.querySelectorAll('#weekGrid .cellLabel')].map(x=>x.textContent);return now.some(x=>x.includes('PRONOTE')&&!before.includes(x))},first);
 await page.evaluate(()=>{window.setModeFromAndroid('today');window.refreshPronoteDisplay()});
 await page.waitForFunction(()=>document.querySelector('#todayList')?.textContent.includes('PRONOTE'));
 const result=await page.evaluate(()=>({manualUntouched:JSON.stringify(weeks)===window.__manualBefore,noWrites:window.__pronoteSaves.length===window.__savedBefore}));
 assert.equal(result.manualUntouched,true);assert.equal(result.noWrites,true);
 await page.evaluate(()=>{window.__pronoteSelected=false;window.setModeFromAndroid('week');window.refreshPronoteDisplay()});
 await page.waitForFunction(()=>!document.querySelector('#weekGrid')?.textContent.includes('PRONOTE'));
 console.log('PRONOTE dates, navigation, today, manual preservation, no writes, and manual return passed');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
