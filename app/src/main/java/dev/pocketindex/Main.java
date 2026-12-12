package dev.pocketindex;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Activity {
    static final int DARK=0xff12353a, GREEN=0xffbff395, WHITE=0xffffffff;
    int BG=0xfff3f6f2, GREY=0xff506767, INK=DARK, SURFACE=WHITE;
    String theme="Follow device";
    boolean darkTheme;
    static final String[] GROUPS={"Identity","Work","Travel","Banking","Cards","Accounts","Other"};
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    Vault vault;
    ImportRules rules=new ImportRules(false,"","");
    LinearLayout root,body,results;
    String query="",filter="All",exportId;
    int request,screen,opened=-1;
    boolean busy;
    int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    GradientDrawable shape(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    LinearLayout box(boolean horizontal){
        LinearLayout l=new LinearLayout(this);l.setOrientation(horizontal?0:1);l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    void add(LinearLayout p,View v,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(p.getOrientation()==0?-2:-1,-2);
        if(p.getOrientation()==0)lp.setMarginEnd(dp(gap));else lp.topMargin=dp(gap);
        p.addView(v,lp);
    }
    TextView text(LinearLayout p,String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif"+(bold?"-medium":""),Typeface.NORMAL));
        v.setSaveEnabled(false);add(p,v,6);return v;
    }
    TextView action(LinearLayout p,String label,int bg,Runnable run){
        TextView v=text(p,label,15,bg==DARK?WHITE:bg==SURFACE?INK:DARK,true);
        v.setGravity(Gravity.CENTER);v.setPadding(dp(16),dp(10),dp(16),dp(10));v.setMinHeight(dp(48));
        v.setBackground(shape(bg,16));v.setOnClickListener(x->run.run());return v;
    }
    void grow(View v){LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams();lp.width=0;lp.weight=1;}
    EditText field(LinearLayout p,String hint,String value,boolean multi){
        EditText e=new EditText(this);e.setHint(hint);e.setTextColor(INK);e.setHintTextColor(GREY);e.setTextSize(16);
        e.setSingleLine(!multi);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|(multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setMaxLines(multi?9:1);e.setMinLines(multi?3:1);e.setBackground(shape(SURFACE,16));
        e.setPadding(dp(16),dp(14),dp(16),dp(14));e.setText(value);add(p,e,8);return e;
    }
    void page(int mode){
        screen=mode;root.removeAllViews();getWindow().getDecorView().clearFocus();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        body=box(false);body.setGravity(Gravity.TOP);body.setPadding(dp(20),dp(20),dp(20),dp(40));
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
    }
    void tell(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    public void onCreate(Bundle b){
        theme=getSharedPreferences("appearance",MODE_PRIVATE).getString("theme","Follow device");
        darkTheme=theme.equals("Dark") || (theme.equals("Follow device") &&
            (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
        if(darkTheme){
            BG=0xff101b20;SURFACE=0xff20323a;INK=0xffe6f2ed;GREY=0xffadbfbb;
            setTheme(android.R.style.Theme_Material_NoActionBar);
        }else setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root=box(false);root.setBackgroundColor(BG);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((v,w)->{
            Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            int side=Math.max(0,(v.getWidth()-dp(680))/2);
            v.setPadding(side+i.left,i.top,side+i.right,i.bottom);return w;
        });
        setContentView(root);getWindow().getInsetsController().setSystemBarsAppearance(darkTheme?0:24,24);
        if(b!=null)exportId=b.getString("export");
        try{
            vault=new Vault(getNoBackupFilesDir());vault.cleanup();rules=vault.readRules();try{setIndex(vault.readBackups());}catch(Exception e){tell("Reconnect GitHub to restore the index.");}home();
        }catch(Exception e){
            page(0);text(body,"Library unavailable",26,INK,true);
            text(body,"Could not open the encrypted library. Restart the app. Your files were left unchanged.",16,GREY,false);
        }
    }
    protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("export",exportId);}
    protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    static String norm(String s){return s.toLowerCase(Locale.ROOT).replace("aadhaar","aadhar").replaceAll("[^\\p{L}\\p{N}]","");}
    void home(){
        opened=-1;limit=24;terms.clear();page(1);
        LinearLayout bar=box(true);add(body,bar,0);
        grow(text(bar,"PocketIndex",28,INK,true));action(bar,"GitHub",SURFACE,this::repositories);
        action(body,"Settings",SURFACE,this::importSettings);
        EditText search=field(body,"Search a name, number or reference",query,false);
        search.setSelection(query.length());
        LinearLayout buttons=box(true);add(body,buttons,10);
        grow(action(buttons,"+  Record",DARK,()->edit(-1)));
        grow(action(buttons,"Import",GREEN,this::imports));
        HorizontalScrollView h=new HorizontalScrollView(this);h.setHorizontalScrollBarEnabled(false);add(body,h,14);
        LinearLayout chips=box(true);h.addView(chips);
        ArrayList<String> groups=new ArrayList<>(Arrays.asList(GROUPS));groups.add(0,"All");
        for(String s:groups){
            TextView chip=action(chips,s,filter.equals(s)?DARK:SURFACE,()->{filter=s;home();});
            if(s.equals(filter))h.post(()->h.scrollTo(Math.max(0,chip.getLeft()-dp(60)),0));
        }
        results=box(false);add(body,results,14);render();
        search.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable s){query=s.toString();limit=24;render();}
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
        });
    }

    JSONObject backups=new JSONObject();
    JSONArray remote=new JSONArray();
    int limit=24;
    final IdentityHashMap<JSONObject,String> terms=new IdentityHashMap<>();
    void setIndex(JSONObject index){
        backups=index;remote=index.optJSONArray("rows");
        if(remote==null)remote=new JSONArray();
        terms.clear();
    }
    void repositories(){
        page(5);
        action(body,"‹  Library",SURFACE,this::home);
        text(body,"GitHub backups",27,INK,true);
        text(body,"nikhilmenghani   /   main   •   Read only",14,GREY,true);
        boolean connected=backups.has("access");
        for(String source:Backups.SOURCES){
            int count=0;
            for(int i=0;i<remote.length();i++)if(source.equals(remote.optJSONObject(i).optString("repo"))&&rules.allows(remote.optJSONObject(i).optString("path")))count++;
            LinearLayout card=box(false);card.setBackground(shape(DARK,18));card.setPadding(dp(18),dp(12),dp(18),dp(18));add(body,card,12);
            text(card,source,19,WHITE,true);
            text(card,connected?count+" documents":"Not connected",14,GREEN,false);
            if(connected)action(card,"Browse",SURFACE,()->{query=source;filter="All";home();});
        }
        if(connected){
            text(body,"Last refresh  ·  "+java.text.DateFormat.getDateTimeInstance().format(new Date(backups.optLong("updated"))),14,GREY,false);
            action(body,"Refresh both repositories",GREEN,()->sync(backups.optString("access")));
        }
        text(body,"Search folder paths and names offline. Tap a result to save an encrypted copy. Use Read text on a copy for content search.",15,GREY,false);
        text(body,"Includes documents up to 24 MB. Credential folders, YAML, hidden files and videos are excluded. Saved copies remain on this device after disconnecting.",14,GREY,false);
        text(body,connected?"Replace access":"Connect both repositories",20,INK,true);
        text(body,"Enter a token or a single g_token=value line. Prefer a fine-grained token with read-only Contents access to both backups. Classic tokens may grant wider access.",15,GREY,false);
        EditText access=field(body,"GitHub token or g_token=value","",false);
        access.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        action(body,connected?"Replace and refresh":"Connect and index",DARK,()->{
            try{
                String value=Backups.parseToken(access.getText().toString());
                access.setText("");
                sync(value);
            }catch(Backups.Problem e){access.setError(e.getMessage());}
        });
        if(connected)action(body,"Disconnect GitHub",0xffffe7e1,()->show(new AlertDialog.Builder(this)
            .setTitle("Disconnect both repositories?")
            .setMessage("Remove the token and folder index from this device. Saved copies stay in your library. This does not revoke the token on GitHub.")
            .setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,w)->{
                try{JSONObject empty=new JSONObject();vault.setBackups(empty);setIndex(empty);query="";filter="All";home();}
                catch(Exception e){tell("Could not disconnect");}
            }).create()));
    }
    int eligibleCount(){
        int count=0;
        for(int i=0;i<remote.length();i++)if(rules.allows(remote.optJSONObject(i).optString("path")))count++;
        return count;
    }
    void importSettings(){
        page(6);
        action(body,"‹  Library",SURFACE,this::home);
        text(body,"Settings",27,INK,true);
        text(body,"Appearance",20,INK,true);
        text(body,"Theme",15,GREY,true);
        Spinner themes=new Spinner(this);themes.setSaveEnabled(false);
        String[] choices={"Follow device","Light","Dark"};
        themes.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices));
        themes.setSelection(Math.max(0,Arrays.asList(choices).indexOf(theme)));
        themes.setMinimumHeight(dp(56));add(body,themes,8);
        text(body,"Import rules",20,INK,true);
        Switch books=new Switch(this);books.setText("Skip books");books.setTextColor(INK);
        books.setChecked(rules.skipBooks);books.setSaveEnabled(false);books.setMinHeight(dp(56));add(body,books,14);
        text(body,"Skip Books, eBooks and E-Books folders, plus EPUB, MOBI, AZW, AZW3 and FB2 files.",14,GREY,false);
        text(body,"Folders to skip",17,INK,true);
        EditText folders=field(body,"e.g. Archive, Temporary, Documents/Old",rules.folders,true);
        text(body,"Separate folders with commas or new lines. Names match entire folders anywhere in the path. You can include a path for a more specific rule.",14,GREY,false);
        text(body,"Extensions to skip",17,INK,true);
        EditText extensions=field(body,"e.g. pdf, .jpg, docx",rules.extensions,true);
        text(body,"Separate extensions with commas, spaces or new lines. Matches ignore case.",14,GREY,false);
        text(body,"Applies to GitHub results and future imports. Saved documents stay in your library. Local file pickers provide file names only, so folder rules work with GitHub paths and folder paths included in PC bundles.",14,GREY,false);
        text(body,"The Skip books switch recognizes folder names and ebook extensions. PDFs without a Books folder cannot be identified as books automatically.",14,GREY,false);
        action(body,"Save settings",DARK,()->{
            try{
                ImportRules next=new ImportRules(books.isChecked(),folders.getText().toString(),extensions.getText().toString());
                vault.setRules(next);rules=next;
                String chosen=(String)themes.getSelectedItem();
                if(!getSharedPreferences("appearance",MODE_PRIVATE).edit().putString("theme",chosen).commit())
                    throw new IOException();
                if(!chosen.equals(theme))recreate();else home();
                tell("Settings saved");
            }catch(IllegalArgumentException e){tell(e.getMessage());}
            catch(Exception e){tell("Could not save import settings");}
        });
    }
    void sync(String access){
        work("Reading both repositories",v->{
            JSONObject fresh=Backups.sync(access);
            v.setBackups(fresh);
            return ()->{setIndex(fresh);query="";filter="All";home();tell(eligibleCount()+" documents available with your import settings");};
        },"Sync failed. Check the connection. Previous index kept.");
    }
    void download(JSONObject row){
        if(!rules.allows(row.optString("path"))){tell("Skipped by import settings");return;}
        String origin=row.optString("repo")+"/"+row.optString("path");
        show(new AlertDialog.Builder(this).setTitle("Save to this device?")
            .setMessage(origin+"\n\n"+Math.max(1,row.optInt("size")/1024)+" KB  ·  Encrypted local copy. You can preview images and PDFs, scan or export the original.")
            .setNegativeButton("Cancel",null).setPositiveButton("Download",(d,w)->work("Getting document",v->{
                byte[] data=Backups.fetch(row,backups.getString("access"));
                JSONArray next=new JSONArray(v.entries.toString());
                boolean added=v.add(next,row.getString("file"),row.getString("category"),origin,data);
                String id=Crypto.hash(data);
                for(int j=0;j<next.length();j++){
                    JSONObject record=next.getJSONObject(j);
                    if(!id.equals(record.optString("id")))continue;
                    record.put("git",row.getString("sha"));
                    v.save(next);
                    int position=j;
                    return ()->{edit(position);if(!added)tell("Opened existing copy");};
                }
                throw new IOException();
            },"Download failed. Check the connection and refresh the repositories.")).create());
    }
    boolean matches(JSONObject r,String[] words,String flat){
        String cat=r.optString("category");
        if(!filter.equals("All")&&!filter.equals(cat))return false;
        if(flat.isEmpty())return true;
        String term=terms.get(r);
        if(term==null){
            term=norm(r.optString("repo")+" "+r.optString("path")+" "+r.optString("title")+" "+cat+" "+r.optString("ref")+" "+r.optString("notes")+" "+r.optString("ocr")+" "+r.optString("file"));
            terms.put(r,term);
        }
        if(term.contains(flat))return true;
        for(String word:words)if(!term.contains(word))return false;
        return true;
    }
    void render(){
        if(vault==null||results==null)return;
        results.removeAllViews();
        if(vault.entries.length()==0&&remote.length()==0){
            LinearLayout c=box(false);c.setBackground(shape(DARK,22));c.setPadding(dp(20),dp(22),dp(20),dp(24));add(results,c,4);
            text(c,"TWO REPOSITORIES",12,GREEN,true);text(c,"Find your documents",23,WHITE,true);
            text(c,"Connect PersonalBackup and CorporateBackup to search both libraries in one place.",16,WHITE,false);
            action(c,"Set up GitHub",GREEN,this::repositories);
            action(results,"Choose a document",SURFACE,()->pick(1));return;
        }
        String flat=norm(query);
        String[] words=query.trim().split("\\s+");
        for(int i=0;i<words.length;i++)words[i]=norm(words[i]);
        int total=0;
        HashMap<String,Integer> saved=new HashMap<>();
        TextView heading=text(results,"",13,GREY,true);
        for(int i=vault.entries.length()-1;i>=0;i--){
            JSONObject r=vault.entries.optJSONObject(i);
            if(r.has("git"))saved.put(r.optString("git"),i);
            if(!matches(r,words,flat))continue;
            if(++total>limit)continue;
            int index=i;
            resultCard(r.optString("title"),r.optString("category")+"   /   DEVICE","",()->edit(index));
        }
        for(int i=0;i<remote.length();i++){
            JSONObject r=remote.optJSONObject(i);
            if(!rules.allows(r.optString("path")))continue;
            Integer local=saved.get(r.optString("sha"));
            if(!matches(r,words,flat))continue;
            if(local!=null&&matches(vault.entries.optJSONObject(local),words,flat))continue;
            if(++total>limit)continue;
            String path=r.optString("path");int slash=path.lastIndexOf('/');
            resultCard(r.optString("file"),r.optString("repo")+(local==null?"   /   GITHUB":"   /   SAVED"),
                    slash<0?"":path.substring(0,slash),()->{if(local==null)download(r);else edit(local);});
        }
        heading.setText(total==0?"No matches. Try another reference or category.":total+" result"+(total==1?"":"s"));
        if(total>limit)action(results,"Show more  ·  "+(total-limit)+" remaining",SURFACE,()->{limit+=24;render();});
    }
    void resultCard(String title,String label,String path,Runnable open){
        LinearLayout c=box(true);c.setPadding(dp(14),dp(12),dp(12),dp(14));c.setBackground(shape(SURFACE,18));add(results,c,9);
        LinearLayout details=box(false);add(c,details,8);grow(details);
        text(details,label.toUpperCase(Locale.ROOT),11,GREY,true);
        text(details,title,18,INK,true).setMaxLines(2);
        if(!path.isEmpty())text(details,path,13,GREY,false).setMaxLines(3);
        text(c,"›",26,INK,false);c.setOnClickListener(v->open.run());
    }

    void show(AlertDialog d){
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();
    }
    void edit(int index){
        opened=index;page(2);
        JSONObject r=index<0?new JSONObject():vault.entries.optJSONObject(index);
        LinearLayout bar=box(true);add(body,bar,0);
        action(bar,"‹  Library",SURFACE,this::home);grow(text(bar,"",10,INK,false));
        text(body,index<0?"New record":"Record details",26,INK,true);
        EditText title=field(body,"Title · e.g. Passport",r.optString("title"),false);
        text(body,"Category",14,GREY,true);
        Spinner group=new Spinner(this);group.setSaveEnabled(false);
        group.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,GROUPS));
        group.setSelection(Math.max(0,Arrays.asList(GROUPS).indexOf(r.optString("category",filter))));
        group.setMinimumHeight(dp(48));add(body,group,6);
        text(body,"Number or booking reference",14,GREY,true);
        EditText ref=field(body,"ID, PNR or last four digits",r.optString("ref"),false);
        ref.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        CheckBox reveal=new CheckBox(this);reveal.setText("Show number");reveal.setTextColor(INK);reveal.setSaveEnabled(false);
        reveal.setOnCheckedChangeListener((v,on)->ref.setTransformationMethod(on?null:android.text.method.PasswordTransformationMethod.getInstance()));add(body,reveal,0);
        EditText notes=field(body,"Notes, dates, aliases or password manager entry",r.optString("notes"),true);
        text(body,"Use only the last four digits for cards. Keep passwords, PINs and security codes in your password manager.",13,GREY,false);
        action(body,"Save record",DARK,()->{
            String name=title.getText().toString().trim(),cat=(String)group.getSelectedItem(),number=ref.getText().toString().trim();
            if(name.isEmpty()){title.setError("Enter a title");return;}
            if(cat.equals("Cards")&&number.replaceAll("\\D","").length()>4){ref.setError("Last four digits only");return;}
            try{
                JSONArray next=new JSONArray(vault.entries.toString());
                JSONObject row=index<0?new JSONObject().put("id",UUID.randomUUID().toString()):next.getJSONObject(index);
                row.put("title",name).put("category",cat).put("ref",number).put("notes",notes.getText().toString());
                if(index<0)next.put(row);
                vault.save(next);query="";filter="All";home();tell("Saved locally");
            }catch(Exception ex){tell("Could not save this record");}
        });
        if(r.has("file")){
            text(body,"ATTACHMENT",12,GREY,true);text(body,r.optString("file"),15,INK,false);
            text(body,"Save changes before opening the file or scanning text.",13,GREY,false);
            LinearLayout actions=box(true);add(body,actions,6);
            grow(action(actions,"Preview",SURFACE,()->preview(index,0)));
            grow(action(actions,"Save copy",GREEN,()->export(r)));
            action(body,"Read text · first 5 pages",SURFACE,()->scan(index));
            if(r.has("ocr")){
                text(body,"Recognized text · check against the original",13,GREY,true);
                text(body,r.optString("ocr"),15,INK,false);
            }
        }
        if(index>=0)action(body,"Remove from library",0xffffe7e1,()->show(new AlertDialog.Builder(this)
            .setTitle("Remove this record?").setMessage("The local entry and its attachment will be deleted. Original files outside PocketIndex stay where they are.")
            .setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->{
                try{vault.remove(index);home();}catch(Exception e){tell("Could not remove");}
            }).create()));
    }
    void imports(){
        show(new AlertDialog.Builder(this).setTitle("Import into PocketIndex")
            .setItems(new String[]{"Documents or scans","Encrypted PC bundle (.pidx)"},(d,i)->pick(i+1))
            .setNegativeButton("Cancel",null).create());
    }
    void pick(int code){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if(code==1)intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(intent,code);
    }
    void export(JSONObject r){
        show(new AlertDialog.Builder(this).setTitle("Save an unencrypted copy?")
            .setMessage("Choose a trusted destination. Other apps or cloud providers may have access to the saved file.")
            .setNegativeButton("Cancel",null).setPositiveButton("Choose location",(d,w)->{
                exportId=r.optString("id");String name=r.optString("file");
                String type=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT));
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(type==null?"application/octet-stream":type).putExtra(Intent.EXTRA_TITLE,name),3);
            }).create());
    }
    protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code<1||code>3||result!=RESULT_OK||data==null||vault==null)return;
        request=code;
        if(code==1&&data.getClipData()!=null){
            ArrayList<Uri> items=new ArrayList<>();
            ClipData clip=data.getClipData();
            for(int i=0;i<clip.getItemCount();i++)items.add(clip.getItemAt(i).getUri());
            importFiles(items,null);
        }else if(data.getData()!=null)receive(data.getData());
    }
    void receive(Uri uri){
        if(request==2){
            LinearLayout c=box(false);c.setPadding(dp(20),dp(10),dp(20),0);c.setBackgroundColor(BG);
            EditText pass=field(c,"Transfer passphrase","",false);
            pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
            show(new AlertDialog.Builder(this).setTitle("Open encrypted bundle").setView(c)
                .setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->{
                    char[] pwd=pass.getText().toString().toCharArray();pass.setText("");importFiles(Collections.singletonList(uri),pwd);
                }).create());
        }else if(request==1)importFiles(Collections.singletonList(uri),null);
        else{
            String id=exportId;exportId=null;
            work("Saving copy",v->{
                for(int i=0;i<v.entries.length();i++){
                    JSONObject r=v.entries.getJSONObject(i);
                    if(r.getString("id").equals(id)){
                        byte[] b=v.get(r);
                        try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){out.write(b);}
                        return ()->{home();tell("Copy saved outside PocketIndex");};
                    }
                }
                throw new IOException();
            },"Could not save the file. Check the destination.");
        }
    }
    interface Job {Runnable run(Vault v)throws Exception;}
    void work(String title,Job job,String error){
        if(busy)return;busy=true;page(4);text(body,title,24,INK,true);add(body,new ProgressBar(this),22);
        Vault current=vault;
        worker.execute(()->{
            Runnable done;
            try{done=job.run(current);}catch(Backups.Problem e){done=()->{home();tell(e.getMessage());};}
            catch(Exception e){done=()->{home();tell(error);};}
            Runnable result=done;
            runOnUiThread(()->{busy=false;if(vault==current&&!isDestroyed()){result.run();}});
        });
    }
    void importFiles(List<Uri> items,char[] pwd){
        ImportRules selected=rules;
        work("Importing securely",v->{
            JSONArray next=new JSONArray(v.entries.toString());int before=next.length();int[] skipped={0};
            try{
              for(Uri uri:items)try(InputStream stream=getContentResolver().openInputStream(uri)){
                if(pwd!=null)Crypto.unpack(stream,pwd,(name,cat,notes,data)->{
                    String parent=notes.substring(notes.lastIndexOf('\n')+1).trim();
                    if(!selected.allows(parent+"/"+name)){skipped[0]++;return;}
                    v.add(next,name,Arrays.asList(GROUPS).contains(cat)?cat:"Other",notes,data);
                });
                else{
                    String name="Document";
                    try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                        if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
                    }
                    if(!selected.allows(name)){skipped[0]++;continue;}
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    byte[] chunk=new byte[32768];int n;
                    while((n=stream.read(chunk))!=-1){if(out.size()+n>Crypto.MAX)throw new IOException();out.write(chunk,0,n);}
                    if(out.size()==0)throw new IOException();
                    v.add(next,name.replace('/','_').replace('\\','_'),"Other","",out.toByteArray());
                }
              }
              v.save(next);
            }finally{v.cleanup();}
            int added=next.length()-before;
            return ()->{filter="All";query="";if(added==1)edit(before);else home();tell(added+" imported · "+skipped[0]+" skipped by settings · duplicates skipped");};
        },pwd==null?"Could not import. Choose a file up to 24 MB.":"Check the passphrase and file. No records were imported.");
    }
    void scan(int index){
        work("Reading on this device",v->{
            JSONArray next=new JSONArray(v.entries.toString());JSONObject r=next.getJSONObject(index);
            try(Reader doc=new Reader(v.get(r))){
                String s=doc.scan();if(s.isEmpty())throw new IOException();r.put("ocr",s);v.save(next);
            }
            return ()->{edit(index);tell("Text indexed. Verify numbers against the original.");};
        },"Could not read text. Try a clearer image or unlocked PDF.");
    }
    void preview(int index,int pos){
        work("Opening document",v->{
            try(Reader doc=new Reader(v.get(v.entries.getJSONObject(index)))){
                Bitmap image=doc.page(pos);int pages=doc.count();
                return ()->{
                    page(3);LinearLayout bar=box(true);add(body,bar,0);
                    action(bar,"‹  Details",SURFACE,()->edit(index));
                    grow(text(bar,(pos+1)+" / "+pages,14,INK,true));
                    if(pos>0)action(bar,"‹",SURFACE,()->preview(index,pos-1));
                    if(pos+1<pages)action(bar,"›",GREEN,()->preview(index,pos+1));
                    ImageView iv=new ImageView(this);iv.setAdjustViewBounds(true);iv.setImageBitmap(image);add(body,iv,14);
                };
            }
        },"Preview supports images and unlocked PDFs. Use Save copy for other files.");
    }
    public void onBackPressed(){
        if(screen==3)edit(opened);
        else if(screen==2||screen==5||screen==6)home();
        else if(screen==4)moveTaskToBack(true);
        else finish();
    }
}
