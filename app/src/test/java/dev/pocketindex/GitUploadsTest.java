package dev.pocketindex;
import org.json.*;
import org.junit.Test;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class GitUploadsTest {
    static class Fake implements GitUploads.Api {
        String head="parent";int writes=0,patches=0;boolean race=false;
        JSONObject files=new JSONObject(),createdTree;
        Map<String,byte[]> blobs=new HashMap<>();
        final List<String> methods=new ArrayList<>();
        void file(String name,String text)throws Exception{
            byte[] bytes=text.getBytes(StandardCharsets.UTF_8);String sha=GitUploads.blobHash(bytes);
            blobs.put(sha,bytes);files.put(name,new JSONObject().put("path",name).put("sha",sha).put("type","blob").put("size",bytes.length));
        }
        public JSONObject call(String repo,String method,String path,JSONObject body)throws Exception{
            methods.add(method+" "+path);
            if(method.equals("GET")){
                if(path.equals("git/ref/heads/main"))return new JSONObject().put("object",new JSONObject().put("sha",head));
                if(path.startsWith("git/commits/"))return new JSONObject().put("tree",new JSONObject().put("sha","tree"));
                if(path.startsWith("git/trees/")){
                    JSONArray rows=new JSONArray();Iterator<String> keys=files.keys();
                    while(keys.hasNext())rows.put(files.getJSONObject(keys.next()));
                    return new JSONObject().put("truncated",false).put("tree",rows);
                }
            }
            writes++;
            if(path.equals("git/blobs")){
                byte[] data=Base64.getDecoder().decode(body.getString("content"));String sha=GitUploads.blobHash(data);
                blobs.put(sha,data);return new JSONObject().put("sha",sha);
            }
            if(path.equals("git/trees")){createdTree=body;return new JSONObject().put("sha","newtree");}
            if(path.equals("git/commits")){
                assertEquals("parent",body.getJSONArray("parents").getString(0));
                if(race)head="someone-else";
                return new JSONObject().put("sha","commit");
            }
            if(path.equals("git/refs/heads/main")){
                assertFalse(body.getBoolean("force"));if(!head.equals("parent"))throw new Backups.Problem("Remote changed");
                patches++;head=body.getString("sha");
                JSONArray changed=createdTree.getJSONArray("tree");
                for(int i=0;i<changed.length();i++){
                    JSONObject f=changed.getJSONObject(i);
                    assertNotNull(f.getString("sha"));files.put(f.getString("path"),f);
                }
                return new JSONObject().put("object",new JSONObject().put("sha",head));
            }
            throw new AssertionError(method+" "+path);
        }
    }
    JSONObject doc(String name)throws Exception{return new JSONObject().put("id","synthetic-id-1234").put("file",name).put("title","Synthetic passport").put("ref","DEMO-42").put("notes","Test only").put("category","Identity");}
    byte[] bytes="synthetic bytes".getBytes(StandardCharsets.UTF_8);
    JSONObject plan(Fake api,JSONObject doc)throws Exception{return GitUploads.plan("PersonalBackup","PocketIndex/Tests",new JSONArray().put(doc),new JSONObject(),api,row->bytes);}
    @Test public void atomicBatchPreservesOtherPathsAndUploadsMetadata()throws Exception{
        Fake api=new Fake();api.file("Existing/unrelated.pdf","keep");
        JSONObject doc=doc("demo.pdf");JSONObject record=new JSONObject(doc.toString());record.remove("file");record.put("id","standalone");
        JSONObject plan=GitUploads.plan("PersonalBackup","PocketIndex/Tests",new JSONArray().put(doc).put(record),new JSONObject(),api,row->bytes);
        assertEquals(0,api.writes);
        JSONObject result=GitUploads.execute(plan,api);
        assertEquals(1,api.patches);assertEquals("commit",result.getString("commit"));
        assertTrue(api.files.has("Existing/unrelated.pdf"));
        assertTrue(api.files.has("PocketIndex/Tests/demo.pdf"));
        String metadata="PocketIndex/Tests/demo.pdf.pocketindex.json";
        assertTrue(api.files.has(metadata));
        JSONObject meta=new JSONObject(new String(api.blobs.get(api.files.getJSONObject(metadata).getString("sha")),StandardCharsets.UTF_8));
        assertEquals("DEMO-42",meta.getString("ref"));
        assertEquals("PocketIndex/Tests/demo.pdf",meta.getString("attachment"));
        assertTrue(api.methods.stream().noneMatch(s->s.startsWith("DELETE")));
    }
    @Test public void conflictRequiresChoiceBeforeWrites()throws Exception{
        Fake api=new Fake();api.file("PocketIndex/Tests/demo.pdf","different");
        JSONObject p=plan(api,doc("demo.pdf"));
        assertEquals("conflict",p.getJSONArray("rows").getJSONObject(0).getString("status"));
        assertThrows(IllegalArgumentException.class,()->GitUploads.execute(p,api));
        assertEquals(0,api.writes);
        p.getJSONArray("rows").getJSONObject(0).put("choice","remote");
        JSONObject result=GitUploads.execute(p,api);
        assertEquals(0,api.writes);assertEquals(9,result.getJSONArray("results").getJSONObject(0).getInt("size"));
    }
    @Test public void keepBothAndSkip()throws Exception{
        Fake api=new Fake();api.file("PocketIndex/Tests/demo.pdf","different");
        JSONObject p=plan(api,doc("demo.pdf"));
        p.getJSONArray("rows").getJSONObject(0).put("choice","both");
        GitUploads.execute(p,api);
        assertTrue(api.files.has("PocketIndex/Tests/demo (PocketIndex syntheti).pdf"));
        assertEquals("different",new String(api.blobs.get(api.files.getJSONObject("PocketIndex/Tests/demo.pdf").getString("sha")),StandardCharsets.UTF_8));
        Fake skipped=new Fake();JSONObject skip=plan(skipped,doc("demo.pdf"));
        skip.getJSONArray("rows").getJSONObject(0).put("choice","skip");
        GitUploads.execute(skip,skipped);assertEquals(0,skipped.writes);
    }
    @Test public void changedHeadAndRaceNeverForce()throws Exception{
        Fake api=new Fake();JSONObject p=plan(api,doc("demo.pdf"));api.head="other";
        assertThrows(Backups.Problem.class,()->GitUploads.execute(p,api));assertEquals(0,api.writes);
        Fake racing=new Fake();JSONObject race=plan(racing,doc("demo.pdf"));racing.race=true;
        assertThrows(Backups.Problem.class,()->GitUploads.execute(race,racing));assertEquals(0,racing.patches);
    }
    @Test public void pathAndDuplicateValidation()throws Exception{
        assertThrows(IllegalArgumentException.class,()->GitUploads.folder("../escape"));
        assertThrows(IllegalArgumentException.class,()->GitUploads.folder(".git/objects"));
        assertThrows(IllegalArgumentException.class,()->GitUploads.plan("Other","",new JSONArray().put(doc("demo")),new JSONObject(),new Fake(),row->bytes));
        assertThrows(IllegalArgumentException.class,()->GitUploads.plan("PersonalBackup","",new JSONArray().put(doc("same.pdf")).put(doc("same.pdf")),new JSONObject(),new Fake(),row->bytes));
    }
}
