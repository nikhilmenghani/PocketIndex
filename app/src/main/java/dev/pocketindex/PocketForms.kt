@file:OptIn(ExperimentalMaterial3Api::class)
package dev.pocketindex

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@Composable internal fun Record(m:PocketModel,editing:Boolean,saveCopy:(JSONObject)->Unit){
    val row=m.current
    var title by rememberSaveable(row?.optString("id"),editing){mutableStateOf(row?.optString("title")?:"")}
    var category by rememberSaveable(row?.optString("id"),editing){mutableStateOf(row?.optString("category")?:"Other")}
    var reference by rememberSaveable(row?.optString("id"),editing){mutableStateOf(row?.optString("ref")?:"")}
    var notes by rememberSaveable(row?.optString("id"),editing){mutableStateOf(row?.optString("notes")?:"")}
    var reveal by remember{mutableStateOf(false)}
    var confirmExport by remember{mutableStateOf(false)}
    var confirmRemove by remember{mutableStateOf(false)}
    PageColumn{
        if(editing){
            OutlinedTextField(title,{title=it},Modifier.fillMaxWidth(),label={Text("Title")},singleLine=true)
            Choice("Category",categories.drop(1),category,{category=it})
            OutlinedTextField(reference,{reference=it},Modifier.fillMaxWidth(),label={Text("Number or booking reference")},
                visualTransformation=if(reveal)androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation())
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(reveal,{reveal=it});Text("Show number")}
            OutlinedTextField(notes,{notes=it},Modifier.fillMaxWidth().heightIn(min=140.dp),label={Text("Notes")})
            Hint("Use last four digits for cards. Keep passwords, PINs and recovery codes in your password manager.")
            Button(onClick={m.attempt{m.saveRecord(row,title,category,reference,notes)}}){Icon(Icons.Rounded.Check,null);Text(" Save record")}
        }else if(row!=null){
            Text(m.title(row),style=MaterialTheme.typography.headlineSmall)
            AssistChip(onClick={},label={Text(row.optString("category"))},leadingIcon={Icon(Icons.Rounded.Description,null)})
            if(row.optString("ref").isNotBlank()){
                Text("Number or reference",style=MaterialTheme.typography.labelLarge)
                SelectionContainer { Text(if(reveal)row.optString("ref") else "••••••••",style=MaterialTheme.typography.titleLarge) }
                TextButton(onClick={reveal=!reveal}){Icon(if(reveal)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,null);Text(if(reveal)" Hide" else " Show")}
            }
            if(row.optString("notes").isNotBlank())SelectionContainer{Text(row.optString("notes"))}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilledTonalButton(onClick={m.screen="edit"}){Icon(Icons.Rounded.Edit,null);Text(" Edit")}
                Button(onClick={m.selected.clear();m.selected.add(row.getString("id"));m.screen="sync"}){Icon(Icons.Rounded.Sync,null);Text(" Sync")}
            }
            if(row.has("file")){
                Text("Attachment",style=MaterialTheme.typography.titleMedium);Text(row.getString("file"))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilledTonalButton(onClick={m.showPreview(row)}){Icon(Icons.Rounded.Visibility,null);Text(" Preview")}
                    OutlinedButton(onClick={confirmExport=true}){Icon(Icons.Rounded.SaveAlt,null);Text(" Save copy")}
                }
                OutlinedButton(onClick={m.recognize(row)}){Icon(Icons.Rounded.DocumentScanner,null);Text(" Recognize text")}
            }
            if(row.has("ocr")){
                Text("Recognized text",style=MaterialTheme.typography.titleMedium)
                SelectionContainer { Text(row.optString("ocr")) }
            }
            TextButton(onClick={confirmRemove=true}){Icon(Icons.Rounded.DeleteOutline,null);Text(" Remove local copy")}
        }
    }
    if(confirmExport&&row!=null)AlertDialog(onDismissRequest={confirmExport=false},title={Text("Save an unencrypted copy?")},
        text={Text("The exported original is outside PocketIndex protection. Choose a trusted location.")},
        confirmButton={TextButton(onClick={confirmExport=false;saveCopy(row)}){Text("Choose location")}},
        dismissButton={TextButton(onClick={confirmExport=false}){Text("Cancel")}})
    if(confirmRemove&&row!=null)AlertDialog(onDismissRequest={confirmRemove=false},title={Text("Remove local copy?")},
        text={Text("This removes the local record and attachment. Repository files are retained.")},
        confirmButton={TextButton(onClick={confirmRemove=false;m.attempt{
            val index=m.vault.entries.objects().indexOfFirst{it.optString("id")==row.getString("id")}
            if(index>=0)m.vault.remove(index);m.revision++;m.current=null;m.screen="home"
        }}){Text("Remove")}},dismissButton={TextButton(onClick={confirmRemove=false}){Text("Cancel")}})
}
@Composable internal fun Preview(m:PocketModel){
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={m.current?.let{m.showPreview(it,m.page-1)}},enabled=m.page>0){Icon(Icons.Rounded.ChevronLeft,"Previous page")}
            Text((m.page+1).toString()+" / "+m.pageCount)
            IconButton(onClick={m.current?.let{m.showPreview(it,m.page+1)}},enabled=m.page+1<m.pageCount){Icon(Icons.Rounded.ChevronRight,"Next page")}
        }
        m.preview?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),contentScale=ContentScale.Fit)}
    }
}
@Composable internal fun Bundle(m:PocketModel,open:(String)->Unit){
    var password by remember{mutableStateOf("")}
    PageColumn{
        OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Transfer passphrase")},visualTransformation=PasswordVisualTransformation())
        Button(onClick={val value=password;password="";open(value)}){Text("Import encrypted bundle")}
    }
}
@Composable internal fun Rules(m:PocketModel){
    val rules=m.state.getJSONObject("book").getJSONArray("rules").objects()
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{Hint("The first matching enabled rule wins. Missing text waits for review. Exceptions apply to this rule revision and document version.")}
        item{Button(onClick={m.editingRule=null;m.screen="rule-edit"}){Icon(Icons.Rounded.Add,null);Text(" Add rule")}}
        itemsIndexed(rules,key={_,it->it.optString("id")}){index,rule->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(16.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(rule.getString("name"),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        Switch(rule.optBoolean("enabled",true),{enabled->m.attempt{
                            val book=copy(m.state.getJSONObject("book"));book.getJSONArray("rules").getJSONObject(index).put("enabled",enabled);m.saveRules(book)
                        }})
                    }
                    Text(rule.getString("action")+" · match "+rule.optString("mode","all")+" conditions",style=MaterialTheme.typography.bodySmall)
                    for(c in rule.getJSONArray("conditions").objects())Text(c.getString("field")+" "+c.getString("operator")+" "+c.getString("value"),style=MaterialTheme.typography.bodyMedium)
                    Row{
                        TextButton(onClick={m.editingRule=copy(rule);m.screen="rule-edit"}){Text("Edit")}
                        IconButton(enabled=index>0,onClick={m.attempt{
                            val book=copy(m.state.getJSONObject("book"));val array=book.getJSONArray("rules")
                            val prev=array.getJSONObject(index-1);array.put(index-1,array.getJSONObject(index));array.put(index,prev);m.saveRules(book)
                        }}){Icon(Icons.Rounded.ArrowUpward,"Higher priority")}
                        IconButton(enabled=index<rules.lastIndex,onClick={m.attempt{
                            val book=copy(m.state.getJSONObject("book"));val array=book.getJSONArray("rules")
                            val after=array.getJSONObject(index+1);array.put(index+1,array.getJSONObject(index));array.put(index,after);m.saveRules(book)
                        }}){Icon(Icons.Rounded.ArrowDownward,"Lower priority")}
                    }
                }
            }
        }
        if(rules.isEmpty())item{Hint("No organization rules yet. Import exclusions still apply.")}
    }
}
private data class Condition(val field:String="name",val operator:String="contains",val value:String="")
@Composable internal fun RuleEditor(m:PocketModel){
    val rule=m.editingRule
    var name by remember{mutableStateOf(rule?.optString("name")?:"")}
    var action by remember{mutableStateOf(rule?.optString("action")?:"exclude")}
    var mode by remember{mutableStateOf(rule?.optString("mode")?:"all")}
    val conditions=remember{mutableStateListOf<Condition>().apply{
        addAll(rule?.getJSONArray("conditions")?.objects()?.map{Condition(it.getString("field"),it.getString("operator"),it.getString("value"))}?:listOf(Condition()))
    }}
    PageColumn{
        OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),label={Text("Rule name")})
        Choice("Action",listOf("include","exclude"),action,{action=it})
        Choice("Match",listOf("all","any"),mode,{mode=it})
        conditions.forEachIndexed{index,c->
            Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,shape=MaterialTheme.shapes.large){
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Choice("Condition "+(index+1),listOf("name","path","extension","category","repository","text"),c.field,{conditions[index]=c.copy(field=it)})
                    Choice("Comparison",listOf("contains","equals"),c.operator,{conditions[index]=c.copy(operator=it)})
                    OutlinedTextField(c.value,{conditions[index]=c.copy(value=it)},Modifier.fillMaxWidth(),label={Text("Value")})
                    if(conditions.size>1)TextButton(onClick={conditions.removeAt(index)}){Text("Remove condition")}
                }
            }
        }
        TextButton(onClick={conditions.add(Condition())}){Icon(Icons.Rounded.Add,null);Text(" Add condition")}
        Hint("Text rules use saved OCR. Choose Analyze text in Needs review to read missing text on this device. Nothing is removed from GitHub.")
        Button(onClick={m.attempt{
            val book=copy(m.state.getJSONObject("book"));val items=book.getJSONArray("rules")
            val value=JSONObject().put("id",rule?.optString("id")?:UUID.randomUUID().toString()).put("name",name.trim())
                .put("enabled",rule?.optBoolean("enabled",true)?:true).put("mode",mode).put("action",action)
                .put("conditions",JSONArray(conditions.map{JSONObject().put("field",it.field).put("operator",it.operator).put("value",it.value.trim())}))
            RuleBook.validate(value)
            val index=items.objects().indexOfFirst{it.optString("id")==value.getString("id")}
            if(index<0)items.put(value)else items.put(index,value)
            m.saveRules(book);m.screen="rules"
        }}){Text("Save rule")}
        if(rule!=null)TextButton(onClick={m.attempt{
            val book=copy(m.state.getJSONObject("book"));val items=book.getJSONArray("rules")
            val index=items.objects().indexOfFirst{it.optString("id")==rule.getString("id")}
            if(index>=0)items.remove(index);m.saveRules(book);m.screen="rules"
        }}){Text("Remove rule")}
    }
}
@Composable internal fun ReviewItems(m:PocketModel,docs:List<DisplayDoc>,excluded:Boolean){
    val records=docs.filter{it.decision.result==if(excluded)RuleBook.Result.EXCLUDE else RuleBook.Result.REVIEW}
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{Hint(if(excluded)"Hidden from the normal synced view. Saved copies and repository files are retained. Overrides expire when the rules or document version changes." else "These rules need text or a manual decision. The decision and any failures are saved in Activity & exceptions.")}
        if(!excluded&&records.isNotEmpty())item{FilledTonalButton(onClick={m.analyzePending()}){Icon(Icons.Rounded.DocumentScanner,null);Text(" Analyze text on device")}}
        if(records.isEmpty())item{Hint("Nothing here")}
        items(records,key={it.key}){doc->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.padding(16.dp)){
                    Text(m.title(doc.row),style=MaterialTheme.typography.titleMedium)
                    Text(doc.decision.reason,style=MaterialTheme.typography.bodySmall)
                    Row{
                        TextButton(onClick={m.open(doc)}){Text(if(doc.local)"Open copy" else "Download for review")}
                        TextButton(onClick={m.attempt{m.override(doc,true)}}){Text("Include")}
                        if(!excluded)TextButton(onClick={m.attempt{m.override(doc,false)}}){Text("Exclude")}
                    }
                }
            }
        }
    }
}
@Composable internal fun History(m:PocketModel){
    val rows=m.state.getJSONArray("history").objects().reversed()
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(m.state.has("pending"))item{Hint("Interrupted sync retained. Refresh the repositories, then prepare a new preview to reconcile the current version.")}
        val versions=m.state.optJSONArray("versions")?.objects().orEmpty().reversed()
        if(versions.isNotEmpty())item{Text("Earlier local details",style=MaterialTheme.typography.titleMedium)}
        items(versions){snapshot->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(snapshot.optString("title"),Modifier.weight(1f))
                    TextButton(onClick={m.attempt{m.restoreDetails(snapshot)}}){Text("Restore details")}
                }
            }
        }
        if(rows.isEmpty())item{Hint("Sync outcomes, manual rule exceptions and text-analysis failures will appear here.")}
        items(rows){row->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(16.dp)){
                    Text(row.optString("title"),style=MaterialTheme.typography.titleMedium)
                    Text(row.optString("detail"))
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.optLong("time"))),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
@Composable internal fun SyncTarget(m:PocketModel,docs:List<DisplayDoc>){
    var repo by rememberSaveable{mutableStateOf(m.state.getJSONObject("defaults").optString("repo","PersonalBackup"))}
    var folder by rememberSaveable{mutableStateOf(m.state.getJSONObject("defaults").optString("folder","PocketIndex"))}
    val eligible=docs.filter{it.local&&it.decision.result==RuleBook.Result.INCLUDE}
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Choose an upload destination",style=MaterialTheme.typography.titleLarge)}
        item{Choice("Repository",Backups.SOURCES,repo,{repo=it})}
        item{
            val folders=m.backups.optJSONArray("rows")?.objects().orEmpty().filter{it.optString("repo")==repo}
                .flatMap{row->val parts=row.optString("path").split('/').dropLast(1);parts.indices.map{parts.take(it+1).joinToString("/")}}
                .distinct().sorted()
            Choice("Existing folders",listOf("Choose a folder…","Repository root")+folders,"Choose a folder…",{
                if(it!="Choose a folder…")folder=if(it=="Repository root")"" else it
            })
        }
        item{OutlinedTextField(folder,{folder=it},Modifier.fillMaxWidth(),label={Text("Folder path")},placeholder={Text("PocketIndex/Travel")})}
        item{Hint("Select local records for this destination. Attachments upload as originals with a JSON details file. Standalone records upload as JSON including their reference, notes and recognized text. Every upload is reviewed before publication.")}
        item{Row{
            TextButton(onClick={m.selected.clear();m.selected.addAll(eligible.map{it.key})}){Text("Select all")}
            TextButton(onClick={m.selected.clear()}){Text("Clear")}
        }}
        items(eligible,key={it.key}){doc->
            Surface(onClick={if(doc.key in m.selected)m.selected.remove(doc.key)else m.selected.add(doc.key)},shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                    Checkbox(doc.key in m.selected,{if(it)m.selected.add(doc.key)else m.selected.remove(doc.key)})
                    Column(Modifier.weight(1f)){Text(m.title(doc.row));Text(doc.row.optString("file","Record JSON"),style=MaterialTheme.typography.bodySmall)}
                }
            }
        }
        item{Button(onClick={m.attempt{m.prepareUpload(m.selected.filter{key->eligible.any{it.key==key}},repo,folder)}},enabled=m.selected.any{key->eligible.any{it.key==key}}){
            Icon(Icons.Rounded.Preview,null);Text(" Preview sync")
        }}
        if(m.token().isNotBlank())item{OutlinedButton(onClick={m.connect(m.token())}){Icon(Icons.Rounded.Refresh,null);Text(" Refresh synced view")}}
    }
}
@Composable internal fun UploadReview(m:PocketModel){
    val plan=m.uploadPlan?:return
    val rev=m.revision
    val rows=plan.getJSONArray("rows").objects()
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text(plan.getString("repo")+" / main",style=MaterialTheme.typography.titleLarge)}
        item{Hint("Uploads and replacements below will be committed together. Repository deletions are never generated. Resolve each conflicting path or skip it. Keep both adds a separate filename.")}
        itemsIndexed(rows){index,row->
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(row.getString("title"),style=MaterialTheme.typography.titleMedium)
                    Text(row.getString("path"),style=MaterialTheme.typography.bodySmall)
                    if(row.optString("metadata").isNotBlank())Text("+ "+row.getString("metadata"),style=MaterialTheme.typography.bodySmall)
                    Text(when(row.getString("status")){"conflict"->"Conflict: destination differs";"same"->"File already matches";"update"->"Update previously synced file";else->"New upload"})
                    val options=if(row.optString("status")=="conflict")listOf("Choose…","Keep local","Keep repository","Keep both","Skip")else listOf("Upload","Skip")
                    val choice=row.optString("choice")
                    val display=if(row.optString("status")=="conflict")when(choice){"local"->"Keep local";"remote"->"Keep repository";"both"->"Keep both";"skip"->"Skip";else->"Choose…"}else if(choice=="skip")"Skip" else "Upload"
                    Choice("Action",options,display,{value->
                        row.put("choice",when(value){"Keep local","Upload"->"local";"Keep repository"->"remote";"Keep both"->"both";"Skip"->"skip";else->""})
                        m.revision++
                    })
                }
            }
        }
        item{Button(onClick={m.executeUpload()},enabled=rows.all{it.optString("choice").isNotEmpty()}){Icon(Icons.Rounded.CloudUpload,null);Text(" Apply reviewed sync")}}
        item{TextButton(onClick={m.uploadPlan=null;m.screen="sync"}){Text("Change destination")}}
    }
}
