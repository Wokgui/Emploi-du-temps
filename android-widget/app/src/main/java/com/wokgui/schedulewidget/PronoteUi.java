package com.wokgui.schedulewidget;
final class PronoteUi {
    static String script() {
        return """
            (function(){
              var sheet=document.getElementById('settingsSheet');
              if(!sheet||document.getElementById('pronoteSettings781'))return;
              var box=document.createElement('div');box.id='pronoteSettings781';box.className='settingBox';
              var title=document.createElement('div');title.className='settingTitle';title.textContent='Source de l’emploi du temps';
              var button=document.createElement('button');button.type='button';button.className='settingsAction';button.textContent='Saisie manuelle / PRONOTE';
              button.style.cssText='display:block;margin:8px auto;width:95%';
              button.onclick=function(){if(window.AndroidSchedule&&AndroidSchedule.configurePronote)AndroidSchedule.configurePronote()};
              box.appendChild(title);box.appendChild(button);sheet.insertBefore(box,sheet.querySelector('.settingsActions')||null);
            })();
            """;
    }
}
