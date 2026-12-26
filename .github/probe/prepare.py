from pathlib import Path
import re
root=Path('app/src/main/java/org/teslasoft/assistant')
import sys
here=Path(__file__).parent
detail='detail' in sys.argv
g=Path('app/build.gradle')
if 'test.uiautomator' not in g.read_text():
    g.write_text(g.read_text()+"\ndependencies { androidTestImplementation 'androidx.test.uiautomator:uiautomator:2.3.0' }\n")
p=root/'ui/activities/ChatActivity.kt'
s=p.read_text().replace('private var messages: ArrayList','internal var messages: ArrayList').replace('private var chatId = ""','internal var chatId = ""')
def insert(a,b,after=False):
    global s
    assert s.count(a)==1,a
    s=s.replace(a,a+'\n'+b if after else b+'\n'+a)
def span(start,end,k):
    insert(start,'val t'+k+' = Bench.now()')
    insert(end,'Bench.end("'+k+'",t'+k+')',True)
insert('override fun onCreate(savedInstanceState: Bundle?) {','val tCreate = Bench.now()',True)
insert('val startupAttempt = runCatching { prepareChatStartup() }','val tPrep = Bench.now()')
insert('val startupAttempt = runCatching { prepareChatStartup() }','Bench.end("prep",tPrep)',True)
s,n=re.subn(r'(val startupAttempt = runCatching \{ prepareChatStartup\(\) \}.*?\}\.start\(\))',r'\1\nBench.end("create",tCreate)',s,count=1,flags=re.S)
assert n
insert('val preparedPreferences = Preferences.getPreferences(this, preparedChatId)','val tprefs = Bench.now()')
insert('DefaultUsernameFill.markOpen(preparedChatId)','Bench.end("prefs",tprefs)')
for k,line in [('history','val historyResult = chatPreferences.getChatByIdResult(this, preparedChatId, DamagedChatOperation.OPENING_A_CHAT)'),('inflate','setContentView(R.layout.activity_chat)'),('adapter','adapter = ChatAdapter(messages, selectionMode.entries, this, preferences!!, chatId)'),('ui','            initUI()'),('logic','            initLogic()'),('geometry','        adjustPaddings()\n'),('settings',re.search(r'initSettings\(prepared.historyResult.*',s)[0]),('ai',re.search(r'^            (?:if \(!live\) )?initAI\(\)$',s,re.M)[0]),('complete','initializeChatUi(startupResult.preparedChat!!, savedInstanceState)')]:
    span(line,line,k)
insert('Bench.end("inflate",tinflate)','Bench.frames(window)',True)
p.write_text(s.replace('import android.', 'import org.teslasoft.assistant.Bench\nimport android.',1))
p=root/'preferences/ChatPreferences.kt'
s=p.read_text()
for k,line in [('file','SecurePrefs.get(context, name)'),('decrypt','chat.getString("chat", "[]")'),('json','gson.fromJson<Any>(json, type) as ArrayList<HashMap<String, Any>>')]:
    s=s.replace(line,'org.teslasoft.assistant.Bench.time("'+k+'") { '+line+' }')
p.write_text(s)
p=root/'ui/adapters/chat/ChatAdapter.kt'
s=p.read_text()
s,n=re.subn(r'(override fun onBindViewHolder\(holder: RecyclerView.ViewHolder, position: Int\).*?\{)(.*?\n    )\}',r'\1 org.teslasoft.assistant.Bench.time("bind") {\2} }',s,flags=re.S)
assert n==1
for k,line in [('markdown','applyMarkdown(display)'),('markSet','markwon.setMarkdown(message, pre)')]:
    s=s.replace(line,'org.teslasoft.assistant.Bench.time("'+k+'") { '+line+' }')
p.write_text(s)
p=Path(str(root).replace('/main/','/debug/'))/'Bench.kt'
p.parent.mkdir(exist_ok=True,parents=True)
p.write_text((here/'Bench.txt').read_text())
s=(here/'base.txt').read_text().replace('class LargePostDisplayInstrumentedTest','class ChatTimingTest').replace('import android.content.Context','import org.teslasoft.assistant.Bench\nimport android.content.Context')
s=s[:s.index('    @Test')] + (here/('visits.txt')).read_text() + s[s.index('    private fun usedHeap'):]
s=s[:s.index('    private fun visit(chat: Chat,')] + s[s.index('    private fun measure'):]
s=s[:s.index('    private fun scrollAndCheck')] + s[s.index('    private fun checkEdge'):]
s=s[:s.index('    private fun checkMiddle')] + s[s.index('    private fun switchFromDrawer'):]
s=s.replace('Runtime.getRuntime().gc()', 'Unit').replace('list.childCount > 0 &&\n                    list.isShown','(chat.posts.isEmpty() || list.childCount > 0) &&\n                    (chat.posts.isEmpty() || list.isShown)').replace('val start = SystemClock.elapsedRealtime()', '''val stats = Debug.getRuntimeStats()
        Bench.take()
        val start = SystemClock.elapsedRealtime()
        var last = start
        var name = "launch"
        val times = mutableListOf<String>()
        fun change(n:String) {
            val t = SystemClock.elapsedRealtime()
            times.add(name+"="+(t-last))
            name=n
            last=t
        }''').replace('{ phase.set(it) }','{ change(it); phase.set(it) }').replace('finished = SystemClock.elapsedRealtime()','finished = SystemClock.elapsedRealtime(); change("done")').replace('putString("phases_', '''val after = Debug.getRuntimeStats()
            fun delta(key:String):Long {
                val before=stats["art.gc."+key]?.toLongOrNull() ?: return -1L
                return (after["art.gc."+key]?.toLongOrNull() ?: return -1L)-before
            }
            putString("clock_"+label, times.joinToString(" ")+" gc="+delta("gc-time")+" block="+delta("blocking-gc-time")+" "+Bench.take())
            putString("phases_''').replace('if (pending.compareAndSet(0, now)) {','''val since=pending.get()
            if (since>0 && now-since>100 && now-lastSample.get()>100) {
                lastSample.set(now)
                val thread=Looper.getMainLooper().thread
                val stack=thread.stackTrace
                val top=stack.take(3).joinToString("/") { it.className.substringAfterLast('.')+"."+it.methodName }
                val own=stack.filter { it.className.startsWith("org.teslasoft") }.take(3).joinToString("/") { it.fileName+":"+it.lineNumber }
                samples.add("$posted@${now-since} ${thread.state} $top $own")
            }
            if (pending.compareAndSet(0, now)) {''').replace('val sampler =','val samples=mutableListOf<String>()\n        val lastSample=AtomicLong()\n        val sampler =').replace('putString("display_', 'samples.forEachIndexed { i,v -> putString("sample_"+label+"_"+i,v) }\n            putString("display_')
p=Path(str(root).replace('/main/','/androidTest/'))/'ui/activities/ChatTimingTest.kt'
p.parent.mkdir(exist_ok=True,parents=True)
p.write_text(s)
for helper in ['visit','usedHeap','measure','awaitTranscript','verifyRows','save','compare','switchFromDrawer']:
    assert s.count("fun "+helper+"(")==1,helper
if not detail: sys.exit(0)
# Second independent host, current revision only
p=root/'ui/activities/ChatActivity.kt'
s=p.read_text()
for k,line in [('resource','org.teslasoft.assistant.util.ResourceDiagnostics.chatScreenCreated(this, this, savedInstanceState != null)'),('release','session.releaseConversation("chat screen destroyed")'),('summarizer','            initSummarizer()'.strip()+'\n'),('voice','                initSpeechListener()'),('tts','                initTTS()'),('warmRecall','org.teslasoft.assistant.conversation.recall.LiveConversationRecall.warmUp(applicationContext, chatId)'),('doc','documentActions.loadHeader(preparedChatId)'),('images','                reconcileChatImages()'),('pdf','                reconcileChatPdfs()'),('session','ChatSession(applicationContext)'),('media','mediaPlayer = MediaPlayer()')]:
    line=line.strip() if k=='summarizer' else line
    if k=='summarizer': line='        initSummarizer()\n'
    if k=='warmRecall':
        s=s.replace(line,'Bench.time("warmRecall") { '+line+' }')
        continue
    if s.count(line)!=1:
        print('skip',k,s.count(line))
        continue
    s=s.replace(line,'Bench.time("'+k+'") { '+line.strip()+' }'+ ('\n' if line.endswith('\n') else ''))
insert('public override fun onDestroy() {','val tDestroy=Bench.now()',True)
insert('super.onDestroy()','Bench.end("destroy",tDestroy)',True)
insert('val liveReplyRowId = org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.active(chatId)','val tRows=Bench.now()')
insert('if (reconciledStreaming) saveSettings()','Bench.end("reconcile",tRows)\nval tModel=Bench.now()',True)
insert('            }\n\n            if (!live) {\n                loadPendingIncludes()', 'Bench.end("model",tModel)')
insert('Bench.frames(window)','val cpu0=android.os.Debug.threadCpuTimeNanos()',True)
insert('Bench.end("complete",tcomplete)','Bench.add("cpuComplete",android.os.Debug.threadCpuTimeNanos()-cpuStart)',True)
insert('val tcomplete = Bench.now()', 'val cpuStart=android.os.Debug.threadCpuTimeNanos()')
s=s.replace('val cpu0=android.os.Debug.threadCpuTimeNanos()','')
p.write_text(s)
p=root/'ui/chat/ChatTranscriptRecyclerView.kt'
s=p.read_text()
for k,line in [('rvMeasure','super.onMeasure(widthSpec, heightSpec)'),('rvLayout','super.onLayout(changed, l, t, r, b)')]:
    s=s.replace(line,'org.teslasoft.assistant.Bench.time("'+k+'") { '+line+' }')
p.write_text(s)
p=root/'ui/chat/PortraitAwareMessageTextView.kt'
s=p.read_text()
insert('    override fun onDraw(canvas: Canvas) {','''    override fun onMeasure(widthMeasureSpec:Int, heightMeasureSpec:Int) {
        val t=org.teslasoft.assistant.Bench.now()
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        org.teslasoft.assistant.Bench.end("textMeasure",t)
        org.teslasoft.assistant.Bench.add("textPasses",1000000L)
    }
''')
s=s.replace('super.setText(builder, BufferType.SPANNABLE)','org.teslasoft.assistant.Bench.time("rewrap") { super.setText(builder, BufferType.SPANNABLE) }')
p.write_text(s)
p=root/'preferences/documents/LocalDocuments.kt'
s=p.read_text().replace('return open(context).use {','return org.teslasoft.assistant.Bench.time("dbOpen") { open(context) }.use {').replace('action(it, owner)','org.teslasoft.assistant.Bench.time("dbList") { action(it, owner) }',1)
p.write_text(s)
