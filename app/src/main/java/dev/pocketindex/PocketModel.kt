package dev.pocketindex

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

internal fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
internal fun copy(row: JSONObject) = JSONObject(row.toString())
internal val categories = listOf("All", "Identity", "Work", "Travel", "Banking", "Cards", "Accounts", "Other")
internal data class DisplayDoc(val key: String, val row: JSONObject, val local: Boolean, val decision: RuleBook.Decision)

class PocketModel(app: Application) : AndroidViewModel(app) {
    internal val vault = Vault(app.noBackupFilesDir)
    internal var rules = vault.readRules()
    internal var backups = vault.readBackups()
    internal var state = vault.state("experience")
    internal var revision by mutableIntStateOf(0)
    internal var screen by mutableStateOf("home")
    internal var category by mutableStateOf("All")
    internal var query by mutableStateOf("")
    internal var selected = mutableStateListOf<String>()
    internal var editingRule:JSONObject? by mutableStateOf(null)
    internal var current by mutableStateOf<JSONObject?>(null)
    internal var preview by mutableStateOf<Bitmap?>(null)
    internal var page by mutableIntStateOf(0)
    internal var pageCount by mutableIntStateOf(1)
    internal var progress by mutableStateOf<String?>(null)
    internal var message by mutableStateOf<String?>(null)
    internal var uploadPlan by mutableStateOf<JSONObject?>(null)
    internal var theme by mutableStateOf(app.getSharedPreferences("appearance",0).getString("theme","Follow device") ?: "Follow device")
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    internal val thumbnails = mutableStateMapOf<String,Bitmap>()
    private val requestedThumbnails = mutableSetOf<String>()
    init {
        val legacy=JSONArray(vault.entries.toString())
        var changed=false
        for(row in legacy.objects()){
            if(row.has("path"))continue
            val origin=backups.optJSONArray("rows")?.objects()?.find{it.optString("sha")==row.optString("git")&&row.has("git")}
            if(origin!=null){row.put("path",origin.getString("path")).put("originRepo",origin.getString("repo"));changed=true}
            else {
                val note=row.optString("notes").substringAfterLast('\n').replace('\\','/')
                val repo=Backups.SOURCES.find{note.startsWith(it+"/")}
                if(repo!=null){row.put("path",note.removePrefix(repo+"/")).put("originRepo",repo);changed=true}
            }
        }
        if(changed)vault.save(legacy)
        if (!state.has("book")) state.put("book",JSONObject().put("revision",1).put("rules",JSONArray()))
        for (key in listOf("overrides","text","links","defaults")) if(!state.has(key)) state.put(key,JSONObject())
        if(!state.has("history"))state.put("history",JSONArray())
        if(state.has("pending")) message="An earlier sync was interrupted. Refresh and review before retrying."
    }
    internal fun saveState() { vault.state("experience",state); revision++ }
    internal fun worker(label: String, block: () -> Unit) {
        if(progress!=null)return
        progress=label
        executor.execute {
            try { block() } catch(e: Exception) {
                try { log(label+" needs review",if(e is Backups.Problem || e is IllegalArgumentException)e.message?:"Please review" else "Operation did not finish. Retry from a fresh preview.") } catch(_:Exception){}
                main.post { message=when(e) {
                    is Backups.Problem,is IllegalArgumentException -> e.message ?: "Please check the input."
                    else -> "Could not finish. Your saved documents are retained. Check the connection or try again."
                }}
            } finally { main.post { progress=null; revision++ } }
        }
    }
    internal fun ui(block: () -> Unit) { main.post(block) }
    internal fun persistRows(next: JSONArray) { vault.save(next); revision++ }
    internal fun token()=backups.optString("access")
    internal fun log(title:String, detail:String) {
        val history=state.getJSONArray("history")
        history.put(JSONObject().put("time",System.currentTimeMillis()).put("title",title).put("detail",detail))
        while(history.length()>200)history.remove(0)
        saveState()
    }
    internal fun decision(row: JSONObject): RuleBook.Decision {
        if(row.optBoolean("superseded"))return RuleBook.Decision(RuleBook.Result.EXCLUDE,"Earlier local version")
        val text=if(row.has("ocr"))row.optString("ocr") else state.getJSONObject("text").optString(row.optString("sha"),null)
        return RuleBook.evaluate(row,rules,state.getJSONObject("book"),state.getJSONObject("overrides"),text)
    }
    internal fun documents(): List<DisplayDoc> {
        revision
        val locals=vault.entries.objects()
        val saved=locals.mapNotNull { it.optString("git").takeIf(String::isNotEmpty) }.toSet()
        val remote=backups.optJSONArray("rows")?.objects().orEmpty()
        val paths=remote.map { it.optString("repo")+"/"+it.optString("path") }.toSet()
        val list=locals.map { DisplayDoc(it.getString("id"),it,true,decision(it)) }.toMutableList()
        for(row in remote){
            if(row.optString("sha") in saved)continue
            val p=row.getString("path")
            if(p.endsWith(".pocketindex.json") && (row.getString("repo")+"/"+p.removeSuffix(".pocketindex.json")) in paths)continue
            list.add(DisplayDoc(RuleBook.key(row),row,false,decision(row)))
        }
        return list
    }
    internal fun title(row:JSONObject)=row.optString("title",row.optString("file")).removeSuffix(".pocketindex.json")
    internal fun matches(doc: DisplayDoc):Boolean {
        if(category!="All"&&doc.row.optString("category")!=category)return false
        val terms=(title(doc.row)+" "+doc.row.optString("category")+" "+doc.row.optString("notes")+" "+
            doc.row.optString("ref")+" "+doc.row.optString("ocr")+" "+state.getJSONObject("text").optString(doc.row.optString("sha"))+" "+
            doc.row.optString("repo",doc.row.optString("originRepo"))+" "+doc.row.optString("path")).lowercase().replace("aadhaar","aadhar")
        val clean=terms.filter { it.isLetterOrDigit() }
        return query.trim().lowercase().replace("aadhaar","aadhar").split(Regex("\\s+")).all { word -> clean.contains(word.filter { it.isLetterOrDigit() }) }
    }
    internal fun override(doc:DisplayDoc,include:Boolean) {
        if(include&&doc.local&&doc.row.optBoolean("superseded")){
            val next=JSONArray(vault.entries.toString())
            next.objects().find{it.optString("id")==doc.key}?.remove("superseded")
            persistRows(next)
        }
        state.getJSONObject("overrides").put(state.getJSONObject("book").optLong("revision").toString()+":"+RuleBook.key(doc.row),if(include)"include" else "exclude")
        log("Rule exception saved",title(doc.row)+" · "+if(include)"Included" else "Excluded")
    }
    internal fun open(doc:DisplayDoc) {
        if(!doc.local){download(doc.row);return}
        current=copy(doc.row);screen="detail";markOpened(doc.row.getString("id"))
    }
    internal fun markOpened(id:String){
        val next=JSONArray(vault.entries.toString())
        next.objects().find { it.optString("id")==id }?.put("opened",System.currentTimeMillis())
        persistRows(next)
    }
    internal fun thumbnail(row:JSONObject){
        val id=row.optString("id")
        if(!row.has("file")||id in requestedThumbnails)return
        requestedThumbnails.add(id)
        executor.execute {
            try {
                Reader(vault.get(row)).use { doc ->
                    val big=doc.page(0)
                    val small=Bitmap.createScaledBitmap(big,300, maxOf(1,big.height*300/big.width),true)
                    if(small!==big)big.recycle()
                    ui { thumbnails[id]=small }
                }
            }catch(_:Exception){}
        }
    }
    internal fun saveRecord(original:JSONObject?,title:String,cat:String,ref:String,notes:String){
        require(title.isNotBlank()){"Enter a title"}
        require(cat!="Cards"||ref.count(Char::isDigit)<=4){"Use the last four card digits"}
        val next=JSONArray(vault.entries.toString())
        val row=original?.let { prev -> next.objects().find { it.optString("id")==prev.optString("id") } }
            ?: JSONObject().put("id",UUID.randomUUID().toString()).put("created",System.currentTimeMillis()).also { next.put(it) }
        row.put("title",title.trim()).put("category",cat).put("ref",ref.trim()).put("notes",notes).put("modified",System.currentTimeMillis())
        persistRows(next);current=copy(row);screen="detail"
    }
    internal fun connect(value:String) {
        val access=Backups.parseToken(value)
        worker("Reading both repositories") {
            val fresh=Backups.sync(access);vault.setBackups(fresh)
            ui { backups=fresh; screen="github"; log("Repositories refreshed","Rule exclusions only affect PocketIndex.") }
        }
    }
    internal fun disconnect() { vault.setBackups(JSONObject());backups=JSONObject();revision++ }
    internal fun read(uri:Uri):ByteArray {
        getApplication<Application>().contentResolver.openInputStream(uri).use { stream ->
            requireNotNull(stream)
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(32768)
            while(true){val n=stream.read(buffer);if(n<0)break
                require(out.size()+n<=Crypto.MAX){"Choose a document up to 24 MB"}
                out.write(buffer,0,n)}
            require(out.size()>0){"File is empty"};return out.toByteArray()
        }
    }
    internal fun addFile(name:String,bytes:ByteArray,notes:String="",scanned:Boolean=false):String? {
        if(!rules.allows(notes.substringAfterLast('\n')+"/"+name))return null
        val next=JSONArray(vault.entries.toString());vault.add(next,name,"Other",notes,bytes)
        val id=Crypto.hash(bytes)
        if(scanned && state.optBoolean("autoOcr",true)){
            try{ Reader(bytes).use { next.objects().find { row -> row.getString("id")==id }?.put("ocr",it.scan()) } }
            catch(_:Exception){ui{log("OCR needs review",name+" · scan retained; recognize text again from details.")}}
        }
        vault.save(next);return id
    }
    internal fun importUris(uris:List<Uri>,scan:Boolean=false) {
        worker(if(scan)"Saving scan and recognizing text" else "Importing documents") {
            var last:String?=null;var added=0;var skipped=0
            for(uri in uris){
                val name=if(scan)"Scan "+java.text.SimpleDateFormat("yyyy-MM-dd HHmmss",java.util.Locale.ROOT).format(java.util.Date())+".pdf"
                    else getApplication<Application>().contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst())it.getString(0) else "Document" }?:"Document"
                if(!rules.allows(name)){skipped++;continue}
                last=addFile(name,read(uri),scanned=scan);if(last!=null)added++ else skipped++
            }
            ui{
                revision++
                if(last!=null){current=vault.entries.objects().find { it.optString("id")==last }?.let(::copy);screen="detail"}else screen="home"
                message=added.toString()+" imported · "+skipped+" skipped"
            }
        }
    }
    internal fun importBundle(uri:Uri,password:CharArray){
        worker("Importing encrypted bundle"){
            val next=JSONArray(vault.entries.toString());var count=0
            getApplication<Application>().contentResolver.openInputStream(uri).use { input ->
                Crypto.unpack(input,password){name,cat,notes,bytes ->
                    if(rules.allows(notes.substringAfterLast('\n')+"/"+name))
                        if(vault.add(next,name,if(cat in categories)cat else "Other",notes,bytes))count++
                }
            }
            vault.save(next);ui{screen="home";message=count.toString()+" imported";revision++}
        }
    }
    private fun imported(row:JSONObject,data:ByteArray):JSONObject {
        if(row.optString("path").endsWith(".pocketindex.json")){
            val meta=JSONObject(String(data,Charsets.UTF_8))
            require(meta.optString("schema")=="pocketindex.record.v1"){"Unsupported record format"}
            if(meta.has("attachment")){
                val path=meta.getString("attachment")
                require(!path.startsWith("/")&&!path.split('/').contains("..")){"Invalid attachment path"}
                val source=JSONObject().put("repo",row.getString("repo")).put("path",path)
                    .put("sha",meta.getString("attachmentSha")).put("size",meta.getInt("attachmentSize"))
                val bytes=Backups.fetch(source,token());val next=JSONArray(vault.entries.toString())
                vault.add(next,path.substringAfterLast('/'),meta.optString("category","Other"),meta.optString("notes"),bytes)
                val local=next.objects().first{it.getString("id")==Crypto.hash(bytes)}
                for(f in listOf("title","category","ref","notes","ocr"))if(meta.has(f))local.put(f,meta.getString(f))
                local.put("git",meta.getString("attachmentSha")).put("path",path).put("originRepo",row.getString("repo"))
                vault.save(next);return copy(local)
            }
            val next=JSONArray(vault.entries.toString());val id=meta.optString("uuid",row.getString("sha"))
            val local=next.objects().find {it.optString("id")==id} ?: JSONObject().put("id",id).also{next.put(it)}
            for(f in listOf("title","category","ref","notes","ocr"))if(meta.has(f))local.put(f,meta.getString(f))
            local.put("git",row.getString("sha")).put("path",row.getString("path")).put("originRepo",row.getString("repo"))
            vault.save(next);return copy(local)
        }
        val next=JSONArray(vault.entries.toString())
        vault.add(next,row.getString("file"),row.optString("category","Other"),row.optString("repo")+"/"+row.optString("path"),data)
        val local=next.objects().first{it.getString("id")==Crypto.hash(data)}
        local.put("git",row.getString("sha")).put("path",row.getString("path")).put("originRepo",row.getString("repo"))
        vault.save(next);return copy(local)
    }
    internal fun download(row:JSONObject){
        worker("Downloading verified document"){
            var source=row
            if(!row.getString("path").endsWith(".pocketindex.json")){
                backups.optJSONArray("rows")?.objects()?.find{
                    it.optString("repo")==row.optString("repo")&&it.optString("path")==row.optString("path")+".pocketindex.json"
                }?.let{source=it}
            }
            val local=imported(source,Backups.fetch(source,token()))
            ui{current=local;screen="detail";markOpened(local.getString("id"));revision++}
        }
    }
    internal fun recognize(row:JSONObject){
        worker("Recognizing text on this device"){
            val text=Reader(vault.get(row)).use{it.scan()}
            val next=JSONArray(vault.entries.toString());val found=next.objects().first{it.getString("id")==row.getString("id")}
            found.put("ocr",text);vault.save(next)
            ui{current=copy(found);revision++;message="Text indexed. Check important numbers against the original."}
        }
    }
    internal fun analyzePending(){
        val pending=documents().filter{it.decision.result==RuleBook.Result.REVIEW}
        worker("Analyzing text for rules"){
            var done=0
            for(doc in pending){
                try{
                    val data=if(doc.local)vault.get(doc.row)else Backups.fetch(doc.row,token())
                    val text=Reader(data).use{it.scan()}
                    if(doc.local){
                        val next=JSONArray(vault.entries.toString());next.objects().find{it.optString("id")==doc.key}?.put("ocr",text);vault.save(next)
                    }else state.getJSONObject("text").put(doc.row.getString("sha"),text)
                    done++
                }catch(_:Exception){log("Rule analysis exception",title(doc.row)+" · could not read text; manual review retained.")}
            }
            saveState();ui{screen="exceptions";message=done.toString()+" documents analyzed"}
        }
    }
    internal fun showPreview(row:JSONObject,number:Int=0){
        worker("Opening document"){
            Reader(vault.get(row)).use{
                val bitmap=it.page(number);val count=it.count()
                ui{preview=bitmap;page=number;pageCount=count;current=copy(row);screen="preview";markOpened(row.getString("id"))}
            }
        }
    }
    internal fun export(row:JSONObject,uri:Uri){
        worker("Saving original copy"){
            val bytes=vault.get(row)
            getApplication<Application>().contentResolver.openOutputStream(uri,"wt").use{requireNotNull(it).write(bytes)}
            ui{message="Original copy saved"}
        }
    }
    internal fun prepareUpload(ids:List<String>,repo:String,folder:String){
        require(token().isNotBlank()){"Connect GitHub in Settings first"}
        val selected=JSONArray()
        for(row in vault.entries.objects())if(row.getString("id") in ids)selected.put(copy(row))
        require(selected.length()>0){"Select at least one local record"}
        require(selected.objects().all{decision(it).result==RuleBook.Result.INCLUDE}){"Resolve excluded or pending rules for selected items first"}
        worker("Preparing upload preview"){
            val plan=GitUploads.plan(repo,folder,selected,state.getJSONObject("links"),GitUploads.Http(token())){vault.get(it)}
            state.getJSONObject("defaults").put("repo",repo).put("folder",folder);saveState()
            ui{uploadPlan=plan;screen="upload-review"}
        }
    }
    internal fun executeUpload(){
        val plan=uploadPlan?:return
        worker("Syncing reviewed documents"){
            state.put("pending",JSONObject().put("repo",plan.getString("repo")).put("parent",plan.getString("parent"))
                .put("items",JSONArray(plan.getJSONArray("rows").objects().map{JSONObject().put("id",it.getString("id")).put("path",it.getString("path")).put("sha",it.getString("sha"))})))
            saveState()
            val result=GitUploads.execute(plan,GitUploads.Http(token()))
            state.put("receipt",result);saveState()
            val repo=result.getString("repo")
            for(item in result.getJSONArray("results").objects()){
                val choice=item.getString("choice")
                if(choice=="skip"){log("Sync exception",item.getString("path")+" · skipped by choice");continue}
                log("Sync choice",item.getString("path")+" · "+when(choice){"remote"->"Kept repository version";"both"->"Kept both versions";else->"Uploaded local version"})
                if(choice=="remote"){
                    val hasMeta=item.optString("metadataRemote").isNotBlank()
                    val path=if(hasMeta)item.getString("metadata") else item.getString("path")
                    val remote=JSONObject().put("repo",repo).put("path",path).put("file",path.substringAfterLast('/'))
                        .put("sha",item.getString(if(hasMeta)"metadataRemote" else "sha"))
                        .put("size",item.getInt(if(hasMeta)"metadataSize" else "size"))
                        .put("category",Backups.category(repo,path))
                    val before=vault.entries.objects().find{it.getString("id")==item.getString("id")}?.let(::copy)
                    if(before!=null){
                        val versions=state.optJSONArray("versions")?:JSONArray().also{state.put("versions",it)}
                        versions.put(before);while(versions.length()>50)versions.remove(0);saveState()
                    }
                    val fetched=imported(remote,Backups.fetch(remote,token()))
                    if(before!=null&&before.getString("id")!=fetched.getString("id")){
                        val next=JSONArray(vault.entries.toString())
                        next.objects().find{it.getString("id")==before.getString("id")}?.put("superseded",true)
                        vault.save(next)
                    }
                }else{
                    state.getJSONObject("links").put(item.getString("id")+"@"+repo+"/"+item.getString("path"),item.getString("sha"))
                    if(item.optString("metadata").isNotBlank())state.getJSONObject("links").put(item.getString("id")+"@"+repo+"/"+item.getString("metadata"),item.getString("metaSha"))
                    val next=JSONArray(vault.entries.toString())
                    next.objects().find{it.optString("id")==item.getString("id")}?.put("git",item.getString("sha"))
                        ?.put("path",item.getString("path"))?.put("originRepo",repo)
                    vault.save(next)
                }
            }
            state.remove("pending");state.remove("receipt")
            log("Sync complete",repo+" · commit "+result.getString("commit").take(10))
            val fresh=Backups.sync(token());vault.setBackups(fresh)
            ui{backups=fresh;uploadPlan=null;selected.clear();screen="library";message="Sync complete"}
        }
    }
    internal fun saveRules(book:JSONObject) {
        for(rule in book.getJSONArray("rules").objects())RuleBook.validate(rule)
        book.put("revision",state.getJSONObject("book").optLong("revision")+1)
        state.put("book",book);saveState()
    }
    internal fun restoreDetails(snapshot:JSONObject){
        val next=JSONArray(vault.entries.toString())
        val index=next.objects().indexOfFirst{it.optString("id")==snapshot.optString("id")}
        val restored=copy(snapshot).put("modified",System.currentTimeMillis())
        restored.remove("superseded")
        if(index>=0)next.put(index,restored)else next.put(restored)
        persistRows(next);log("Earlier details restored",restored.optString("title"))
        current=restored;screen="detail"
    }
    internal fun chooseTheme(value:String){
        getApplication<Application>().getSharedPreferences("appearance",0).edit().putString("theme",value).apply()
        theme=value
    }
    override fun onCleared(){executor.shutdown()}
}
