from pathlib import Path
base=Path('app/src/main/java/org/teslasoft/assistant')
p=base/'ui/activities/MainActivity.kt'
s=p.read_text().replace('splashScreen = installSplashScreen()', 'org.teslasoft.assistant.Bench.start()\n        splashScreen = installSplashScreen()')
p.write_text(s)
p=base/'ui/activities/ChatActivity.kt'
s=p.read_text().replace('val tCreate = Bench.now()', 'Bench.chat()\nval tCreate = Bench.now()').replace('chat?.adapter = adapter','''chat?.adapter = adapter
        chat?.let { list ->
            val manager = list.layoutManager as LinearLayoutManager
            var prev = ""
            list.viewTreeObserver.addOnDrawListener {
                val first = manager.findFirstVisibleItemPosition()
                val last = manager.findLastVisibleItemPosition()
                val gap = list.height-list.paddingBottom-(manager.findViewByPosition(last)?.bottom ?: 0)
                val icons = (first..last).joinToString(",") { i ->
                    val v = manager.findViewByPosition(i)?.findViewById<android.widget.ImageView>(R.id.icon)
                    val d = v?.drawable
                    if(d is android.graphics.drawable.BitmapDrawable) {
                        val b=d.bitmap
                        if(b.config==android.graphics.Bitmap.Config.HARDWARE) "hw" else Integer.toHexString(b.getPixel(b.width/2,b.height/2))
                    } else d?.javaClass?.simpleName ?: "_"
                }
                val edit=messageInput?.let { it.isShown && it.isEnabled && it.keyListener!=null } == true
                val state="rows=$first..$last gap=$gap edit=$edit focus="+hasWindowFocus()+" icons=$icons"
                if(state!=prev){ Bench.event(state); prev=state }
            }
            list.postDelayed({Bench.event("summary "+Bench.take())},3000)
        }''')
p.write_text(s)
p=base/'ui/adapters/chat/ChatAdapter.kt'
s=p.read_text().replace('Bench.time("bind") {','Bench.time("bind") { org.teslasoft.assistant.Bench.count("bind"+position);').replace('Bench.time("markdown") {','Bench.time("markdown") { org.teslasoft.assistant.Bench.count("marks");')
p.write_text(s)
p=base/'ui/chat/ChatTranscriptRecyclerView.kt'
p.write_text(p.read_text().replace('Bench.time("rvLayout") {','Bench.time("rvLayout") { org.teslasoft.assistant.Bench.count("layouts");'))
p=base/'util/ProfileImageResolver.kt'
p.write_text(p.read_text().replace('        resolveRef(context, ownRef)', '''        if(java.io.File(context.filesDir,"slow").exists()) Thread.sleep(700)
        org.teslasoft.assistant.Bench.event("lookup")
        resolveRef(context, ownRef)'''))
p=Path(str(base).replace('/main/','/debug/'))/'Bench.kt'
p.write_text(p.read_text().replace('object Bench {','''object Bench {
    var epoch=0L
    var launcher=false
    fun count(key:String)=add(key,1000000L)
    fun event(s:String){ android.util.Log.i("P1Frame","t="+(SystemClock.elapsedRealtime()-epoch)+" "+s) }
    fun start(){
        take()
        epoch=SystemClock.elapsedRealtime()
        launcher=true
        event("main")
        val run=epoch
        val h=Handler(Looper.getMainLooper())
        Thread {
            while(epoch==run && SystemClock.elapsedRealtime()-run<7000){
                val wait=java.util.concurrent.CountDownLatch(1)
                val t=now()
                h.post { if(epoch==run) max("queue",now()-t); wait.countDown() }
                wait.await()
                Thread.sleep(20)
            }
        }.start()
    }
    fun chat(){ if(!launcher) { take(); epoch=SystemClock.elapsedRealtime() }; launcher=false; event("chat") }
'''))
p=next(base.rglob('ChatSession.kt'))
s=p.read_text().replace('val result = tts!!.setLanguage(', 'org.teslasoft.assistant.Bench.event("language")\n            val result = tts!!.setLanguage(').replace('if (result == TextToSpeech.LANG_MISSING_DATA', 'org.teslasoft.assistant.Bench.event("languageEnd")\n            if (result == TextToSpeech.LANG_MISSING_DATA',1).replace('                tts!!.voices\n','''                org.teslasoft.assistant.Bench.event("voices")
                tts!!.voices.also { org.teslasoft.assistant.Bench.event("voicesEnd") }
''')
p.write_text(s)
p=base/'ui/activities/ChatActivity.kt'
s=p.read_text().replace('            var prev = ""','''            var prev = ""
            val editor = findViewById<android.widget.EditText>(R.id.message_input)
            fun reportEditor() {
                val r=android.graphics.Rect()
                if(editor.getGlobalVisibleRect(r) && editor.hasWindowFocus() && editor.isEnabled && editor.keyListener!=null) {
                    Bench.event("editor "+r.centerX()+" "+r.centerY()+" typed="+editor.text.toString().endsWith("sample",true)+" ime="+(editor.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime())==true))
                }
            }
            list.viewTreeObserver.addOnWindowFocusChangeListener { reportEditor() }
            list.viewTreeObserver.addOnDrawListener { reportEditor() }
''')
p.write_text(s)
