/*
 * Copyright (C) 2026 Gabriel Fontán (BobbyESP)
 * Adapted from Docucraft HomeContent and grouped SettingsItem. GPL-3.0.
 */
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
package dev.pocketindex

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.carousel.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import org.json.JSONObject
import org.json.JSONArray

private val icon: (String)->ImageVector = { when(it){
    "Identity"->Icons.Rounded.Badge; "Work"->Icons.Rounded.Work; "Travel"->Icons.Rounded.Flight
    "Banking"->Icons.Rounded.AccountBalance; "Cards"->Icons.Rounded.CreditCard; "Accounts"->Icons.Rounded.Key
    else->Icons.Rounded.Description
}}
internal fun PocketModel.attempt(block:()->Unit){try{block()}catch(e:Exception){message=e.message?:"Could not save"}}

@Composable internal fun PocketApp(m:PocketModel,scan:()->Unit,importFiles:()->Unit,importBundle:()->Unit,saveCopy:(JSONObject)->Unit,openBundle:(String)->Unit){
    val dark=when(m.theme){"Dark"->true;"Light"->false;else->isSystemInDarkTheme()}
    val view=LocalView.current
    SideEffect{
        val activity=view.context as? android.app.Activity
        val flags=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        activity?.window?.insetsController?.setSystemBarsAppearance(if(dark)0 else flags,flags)
    }
    val scheme=if(dark)darkColorScheme(primary=Color(0xffc6eaa0),primaryContainer=Color(0xff374c2c),
        secondaryContainer=Color(0xff354840),surface=Color(0xff101512),background=Color(0xff101512),surfaceContainerLow=Color(0xff1a211c))
        else lightColorScheme(primary=Color(0xff456c30),primaryContainer=Color(0xffc6eaa0),
            secondaryContainer=Color(0xffdce8d8),surface=Color(0xfff6f9f1),background=Color(0xfff6f9f1),surfaceContainerLow=Color(0xffedf1e8))
    MaterialTheme(colorScheme=scheme,shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(20.dp),large=RoundedCornerShape(28.dp),extraLarge=RoundedCornerShape(32.dp))){
        var importMenu by remember{mutableStateOf(false)}
        val revision=m.revision
        val docs=remember(revision){m.documents()}
        BackHandler(m.screen!="home" && m.progress==null){
            m.screen=when(m.screen){"detail","library","search","settings","sync","excluded","exceptions","history"->"home"
                "preview","edit"->if(m.current==null)"home" else "detail"
                "upload-review"->"sync"
                else->"settings"}
        }
        Surface(Modifier.fillMaxSize()){
            Scaffold(topBar={
                if(m.screen=="home")LargeTopAppBar(title={Text("PocketIndex")},actions={
                    IconButton(onClick={m.screen="settings"}){Icon(Icons.Rounded.Settings,"Settings")}
                }) else TopAppBar(title={Text(when(m.screen){
                    "library"->if(m.category=="All")"All documents" else m.category
                    "search"->"Search documents";"detail"->"Document details";"edit"->"Edit record";"settings"->"Settings"
                    "github"->"GitHub";"rules"->"Organization rules";"rule-edit"->"Edit rule";"appearance"->"Appearance"
                    "imports"->"Import settings";"sync"->"Sync documents";"upload-review"->"Review sync"
                    "excluded"->"Excluded items";"exceptions"->"Needs review";"history"->"Activity & exceptions"
                    "scanning"->"Scanning";"preview"->"Document";else->"Import bundle"
                })},navigationIcon={IconButton(onClick={
                    m.screen=when(m.screen){"preview","edit"->if(m.current==null)"home" else "detail";"github","appearance","rules","imports","scanning"->"settings";"rule-edit"->"rules";else->"home"}
                }){Icon(Icons.Rounded.ArrowBack,"Back")}},
                actions={if(m.screen=="library"||m.screen=="search")IconButton(onClick={m.screen="sync"}){Icon(Icons.Rounded.Sync,"Sync selected")}})
            }){padding->
                AnimatedContent(m.screen,transitionSpec={fadeIn(tween(180))+slideInHorizontally{it/12} togetherWith fadeOut(tween(120))},label="Navigation",
                    modifier=Modifier.padding(padding).fillMaxSize()){screen->
                    when(screen){
                        "home"->Dashboard(m,docs,scan,{importMenu=true})
                        "library","search"->Library(m,docs,screen=="search")
                        "settings"->Settings(m)
                        "appearance"->Appearance(m)
                        "imports"->Imports(m)
                        "github"->Github(m)
                        "scanning"->Scanning(m)
                        "rules"->Rules(m)
                        "rule-edit"->RuleEditor(m)
                        "detail","edit"->Record(m,screen=="edit",saveCopy)
                        "preview"->Preview(m)
                        "sync"->SyncTarget(m,docs)
                        "upload-review"->UploadReview(m)
                        "excluded","exceptions"->ReviewItems(m,docs,screen=="excluded")
                        "history"->History(m)
                        "bundle"->Bundle(m,openBundle)
                    }
                }
            }
            if(m.progress!=null)AlertDialog(onDismissRequest={},confirmButton={},title={Text(m.progress!!)},text={
                Row(horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
                    CircularProgressIndicator(Modifier.size(24.dp));Text("Please wait. Your progress is retained while you use this screen.")
                }
            })
            m.message?.let{message->AlertDialog(onDismissRequest={m.message=null},title={Text("PocketIndex")},text={Text(message)},
                confirmButton={TextButton(onClick={m.message=null}){Text("OK")}})}
            if(importMenu)AlertDialog(onDismissRequest={importMenu=false},title={Text("Import")},text={
                Column{
                    TextButton(onClick={importMenu=false;importFiles()}){Icon(Icons.Rounded.Description,null);Text(" Documents or scans")}
                    TextButton(onClick={importMenu=false;importBundle()}){Icon(Icons.Rounded.FolderZip,null);Text(" Encrypted PC bundle")}
                }
            },confirmButton={TextButton(onClick={importMenu=false}){Text("Cancel")}})
        }
    }
}
@Composable private fun Section(title:String,extra:(@Composable ()->Unit)?=null){
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
        extra?.invoke()
    }
}
@Composable private fun Dashboard(m:PocketModel,docs:List<DisplayDoc>,scan:()->Unit,importFiles:()->Unit){
    val list=rememberLazyListState()
    val visible=docs.filter{it.decision.result==RuleBook.Result.INCLUDE}
    val recents=visible.filter{it.local&&it.row.optLong("opened")>0}.sortedByDescending{it.row.optLong("opened")}.take(5)
    Box(Modifier.fillMaxSize()){
        LazyColumn(state=list,contentPadding=PaddingValues(bottom=180.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            item{Section("Documents")}
            item{DashboardCard("All documents",visible.size,Icons.Rounded.Description){
                m.category="All";m.query="";m.screen="library"
            }}
            if(recents.isNotEmpty()){
                item{Section("Recents")}
                item{RecentCarousel(m,recents)}
            }
            item{Section("Categories")}
            items(categories.drop(1),key={it}){cat->
                DashboardCard(cat,if(cat=="All")visible.size else visible.count{it.row.optString("category")==cat},icon(cat),Modifier.animateItem()){
                    m.category=cat;m.query="";m.screen="library"
                }
            }
            item{Section("Your library")}
            item{DashboardCard("Needs review",docs.count{it.decision.result==RuleBook.Result.REVIEW},Icons.Rounded.Rule){m.screen="exceptions"}}
            item{DashboardCard("Excluded items",docs.count{it.decision.result==RuleBook.Result.EXCLUDE},Icons.Rounded.FilterAltOff){m.screen="excluded"}}
            item{DashboardCard("Sync documents",m.vault.entries.length(),Icons.Rounded.Sync){m.screen="sync"}}
        }
        val expanded=list.firstVisibleItemIndex==0
        Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max=720.dp),shape=RoundedCornerShape(32.dp),
            color=MaterialTheme.colorScheme.surfaceContainer.copy(alpha=.97f),tonalElevation=4.dp){
            Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Surface(onClick={m.query="";m.category="All";m.screen="search"},shape=CircleShape,color=MaterialTheme.colorScheme.surfaceContainerHigh,modifier=Modifier.weight(1f)){
                        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            Icon(Icons.Rounded.Search,null);Text("Search documents",maxLines=1)
                        }
                    }
                    IconButton(onClick={m.current=null;m.screen="edit"}){Icon(Icons.Rounded.NoteAdd,"Add record")}
                    IconButton(onClick=importFiles){Icon(Icons.Rounded.FileDownload,"Import")}
                    SmallExtendedFloatingActionButton(onClick=scan,icon={Icon(Icons.Rounded.DocumentScanner,"Scan document")},
                        text={Text("Scan")},expanded=expanded)
                }
            }
        }
    }
}
@Composable private fun DashboardCard(title:String,count:Int,icon:ImageVector,modifier:Modifier=Modifier,onClick:()->Unit){
    Surface(onClick=onClick,modifier=modifier.fillMaxWidth().padding(horizontal=16.dp),shape=MaterialTheme.shapes.large,
        color=MaterialTheme.colorScheme.surfaceContainerLow){
        Row(Modifier.padding(20.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
            Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            Badge(containerColor=MaterialTheme.colorScheme.secondaryContainer,contentColor=MaterialTheme.colorScheme.onSecondaryContainer){Text(count.toString())}
        }
    }
}
@Composable private fun RecentCarousel(m:PocketModel,docs:List<DisplayDoc>){
    val state=rememberCarouselState{docs.size}
    HorizontalMultiBrowseCarousel(state=state,preferredItemWidth=160.dp,modifier=Modifier.fillMaxWidth().height(224.dp),
        itemSpacing=8.dp,contentPadding=PaddingValues(horizontal=16.dp)){index->
        val doc=docs[index];val bitmap=m.thumbnails[doc.key]
        LaunchedEffect(doc.key){m.thumbnail(doc.row)}
        Box(Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable{m.open(doc)}
            .semantics{contentDescription=m.title(doc.row)}){
            if(bitmap!=null)Image(bitmap.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alignment=Alignment.TopCenter)
            else Icon(icon(doc.row.optString("category")),null,Modifier.align(Alignment.Center).size(48.dp))
            Text(m.title(doc.row),Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(alpha=.72f))))
                .padding(start=16.dp,top=32.dp,end=16.dp,bottom=16.dp),color=Color.White,style=MaterialTheme.typography.titleSmall,
                maxLines=2,overflow=TextOverflow.Ellipsis)
        }
    }
}
@Composable private fun Library(m:PocketModel,docs:List<DisplayDoc>,search:Boolean){
    Column {
        if(search)OutlinedTextField(m.query,{m.query=it},Modifier.fillMaxWidth().padding(16.dp),placeholder={Text("Name, number, reference or text")},
            leadingIcon={Icon(Icons.Rounded.Search,null)},singleLine=true,shape=CircleShape)
        if(m.selected.isNotEmpty())FilledTonalButton(onClick={m.screen="sync"},Modifier.padding(horizontal=16.dp)){
            Icon(Icons.Rounded.Sync,null);Text(" Sync "+m.selected.size+" selected")
        }
        val visible=docs.filter{it.decision.result==RuleBook.Result.INCLUDE&&m.matches(it)}
        LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(visible.isEmpty())item{Hint("No matching documents. Connect your repositories in Settings → GitHub or import a document.")}
            items(visible,key={it.key}){doc->
                Surface(onClick={m.open(doc)},shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier=Modifier.animateItem()){
                    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(icon(doc.row.optString("category")),null,tint=MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal=14.dp)){
                            Text(m.title(doc.row),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(if(doc.local)"On this device" else doc.row.optString("repo")+"\n"+doc.row.optString("path"),style=MaterialTheme.typography.bodySmall)
                        }
                        if(doc.local)Checkbox(doc.key in m.selected,{checked->if(checked)m.selected.add(doc.key)else m.selected.remove(doc.key)})
                        else Icon(Icons.Rounded.CloudDownload,"Download")
                    }
                }
            }
        }
    }
}
private data class Setting(val title:String,val subtitle:String,val icon:ImageVector,val action:()->Unit)
@Composable private fun Group(items:List<Setting>){
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
        items.forEachIndexed{index,item->
            val shape=when {
                items.size==1->RoundedCornerShape(24.dp)
                index==0->RoundedCornerShape(topStart=24.dp,topEnd=24.dp,bottomStart=4.dp,bottomEnd=4.dp)
                index==items.lastIndex->RoundedCornerShape(topStart=4.dp,topEnd=4.dp,bottomStart=24.dp,bottomEnd=24.dp)
                else->RoundedCornerShape(4.dp)
            }
            SegmentedListItem(onClick=item.action,modifier=Modifier.fillMaxWidth(),shapes=ListItemDefaults.shapes(shape),
                colors=ListItemDefaults.segmentedColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow),
                leadingContent={
                    Surface(Modifier.size(40.dp),shape=CircleShape,color=MaterialTheme.colorScheme.primaryContainer){
                        Box(contentAlignment=Alignment.Center){Icon(item.icon,null,Modifier.size(24.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer)}
                    }
                },trailingContent={Icon(Icons.Rounded.ChevronRight,null)},supportingContent={Text(item.subtitle)}){
                Text(item.title,style=MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
@Composable private fun Settings(m:PocketModel){
    LazyColumn(Modifier.fillMaxWidth().widthIn(max=720.dp),contentPadding=PaddingValues(bottom=32.dp)){
        item{Section("Preferences")}
        item{Group(listOf(
            Setting("Appearance",m.theme,Icons.Rounded.Palette){m.screen="appearance"},
            Setting("Scanning","Camera capture and text recognition",Icons.Rounded.DocumentScanner){m.screen="scanning"},
            Setting("Import settings","Skip books, folders and extensions",Icons.Rounded.FileDownload){m.screen="imports"}
        ))}
        item{Section("GitHub")}
        item{Group(listOf(
            Setting("GitHub",if(m.token().isBlank())"Connect your backup repositories" else "PersonalBackup · CorporateBackup",Icons.Rounded.Cloud){m.screen="github"},
            Setting("Sync documents","Per document or batch uploads",Icons.Rounded.Sync){m.screen="sync"}
        ))}
        item{Section("Organization")}
        item{Group(listOf(
            Setting("Organization rules","Ordered filters and text conditions",Icons.Rounded.Rule){m.screen="rules"},
            Setting("Excluded items","Retained and reversible",Icons.Rounded.FilterAltOff){m.screen="excluded"},
            Setting("Needs review","Resolve rules and record exceptions",Icons.Rounded.FactCheck){m.screen="exceptions"},
            Setting("Activity & exceptions","Sync outcomes and saved decisions",Icons.Rounded.History){m.screen="history"}
        ))}
        item{Section("About")}
        item{Hint("PocketIndex 0.4.0 · Docucraft interface and scanning adaptations\nGPL-3.0 · Copyright Gabriel Fontán (BobbyESP), 2026\nNo app lock is enabled in this development version.")}
    }
}
@Composable internal fun PageColumn(content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp),content=content)
}
@Composable internal fun Hint(text:String){Text(text,Modifier.padding(16.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
@Composable internal fun Choice(label:String,values:List<String>,current:String,onChange:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Column{
        Text(label,style=MaterialTheme.typography.labelLarge)
        Box{
            OutlinedButton(onClick={expanded=true},Modifier.fillMaxWidth()){Text(current,Modifier.weight(1f));Icon(Icons.Rounded.ExpandMore,null)}
            DropdownMenu(expanded,{expanded=false}){values.forEach{value->DropdownMenuItem(text={Text(value)},onClick={expanded=false;onChange(value)})}}
        }
    }
}
@Composable private fun Appearance(m:PocketModel){
    PageColumn{
        Text("Theme",style=MaterialTheme.typography.titleLarge)
        listOf("Follow device","Light","Dark").forEach{value->
            Surface(onClick={m.chooseTheme(value)},shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                    RadioButton(m.theme==value,{m.chooseTheme(value)});Text(value,Modifier.padding(start=12.dp))
                }
            }
        }
    }
}
@Composable private fun Scanning(m:PocketModel){
    PageColumn{
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text("Recognize text in new scans");Text("On-device OCR after capture",style=MaterialTheme.typography.bodySmall)}
            Switch(m.state.optBoolean("autoOcr",true),{m.state.put("autoOcr",it);m.saveState()})
        }
        Hint("Capture supports multiple pages, edge correction and gallery import through the Google document scanner. Review the saved document before syncing. OCR indexes the first five pages; important numbers should be checked against the original.")
    }
}
@Composable private fun Imports(m:PocketModel){
    var books by rememberSaveable{mutableStateOf(m.rules.skipBooks)}
    var folders by rememberSaveable{mutableStateOf(m.rules.folders)}
    var extensions by rememberSaveable{mutableStateOf(m.rules.extensions)}
    PageColumn{
        Row(verticalAlignment=Alignment.CenterVertically){Text("Skip books",Modifier.weight(1f));Switch(books,{books=it})}
        Hint("Recognizes Books, eBooks and E-Books folders and common ebook extensions. PDFs are not classified by their content.")
        OutlinedTextField(folders,{folders=it},Modifier.fillMaxWidth(),label={Text("Folders to skip")},placeholder={Text("Archive, Documents/Old")})
        OutlinedTextField(extensions,{extensions=it},Modifier.fillMaxWidth(),label={Text("Extensions to skip")},placeholder={Text("pdf, .jpg, docx")})
        Hint("Exclusions hide synced items in Excluded items. Local copies are retained. Android local pickers only expose filenames; folder rules need repository or bundle paths.")
        Button(onClick={m.attempt{val r=ImportRules(books,folders,extensions);m.vault.setRules(r);m.rules=r
            m.state.getJSONObject("book").put("revision",m.state.getJSONObject("book").optLong("revision")+1);m.saveState();m.screen="settings"}}){Text("Save")}
    }
}
@Composable private fun Github(m:PocketModel){
    var access by remember{mutableStateOf("")}
    PageColumn{
        Text("Connected repositories",style=MaterialTheme.typography.titleLarge)
        for(repo in Backups.SOURCES){
            val count=m.backups.optJSONArray("rows")?.objects()?.count{it.optString("repo")==repo}?:0
            Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.padding(20.dp)){Text(repo,style=MaterialTheme.typography.titleMedium)
                    Text("nikhilmenghani / main",style=MaterialTheme.typography.bodyMedium)
                    Text(if(m.token().isEmpty())"Not connected" else count.toString()+" files indexed",style=MaterialTheme.typography.bodySmall)}
            }
        }
        if(m.token().isNotBlank())Button(onClick={m.connect(m.token())}){Icon(Icons.Rounded.Refresh,null);Text(" Refresh & apply rules")}
        Text(if(m.token().isBlank())"Connect GitHub" else "Replace token",style=MaterialTheme.typography.titleMedium)
        OutlinedTextField(access,{access=it},Modifier.fillMaxWidth(),label={Text("GitHub token or g_token=value")},visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(autoCorrectEnabled=false),singleLine=true)
        Hint("Use a dedicated fine-grained token for PersonalBackup and CorporateBackup. Contents: Read-only enables browsing. Contents: Read and write enables reviewed sync uploads.")
        Button(onClick={val value=access;m.attempt{Backups.parseToken(value);access="";m.connect(value)}}){Text("Connect and index")}
        if(m.token().isNotBlank())TextButton(onClick={m.attempt{m.disconnect()}}){Text("Disconnect GitHub")}
    }
}
