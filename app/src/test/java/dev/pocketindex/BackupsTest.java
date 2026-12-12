package dev.pocketindex;

import org.junit.Test;
import org.json.*;
import java.util.*;
import java.io.*;
import static org.junit.Assert.*;

public class BackupsTest {
    private static final String ACCESS="github_pat_"+"x".repeat(24);
    @Test public void filter(){
        for(String name:Arrays.asList("Credentials/login.pdf","family/1Password Emergency Kit/item.png",
            "file.yml","private.yaml","foo/.git/config.txt","video.mp4","book.zip","passwords.txt"))
            assertFalse(name,Backups.allowed(name,50));
        assertFalse(Backups.allowed("large.pdf",Crypto.MAX+1));
        assertTrue(Backups.allowed("Passport.PDF",1024));
        assertEquals("Travel",Backups.category("PersonalBackup","Bookings/PNR.pdf"));
        assertEquals("Identity",Backups.category("PersonalBackup","Aadhaar/Card.jpg"));
    }
    private static byte[] listing(String file,boolean truncated)throws Exception{
        JSONObject item=new JSONObject().put("path",file).put("type","blob").put("mode","100644")
                .put("size",6).put("sha","ce013625030ba8dba906f756967f9e9ca394464a");
        JSONObject skip=new JSONObject(item.toString()).put("path","Credentials/test.yml");
        JSONObject link=new JSONObject(item.toString()).put("mode","120000");
        return new JSONObject().put("truncated",truncated).put("tree",new JSONArray().put(item).put(skip).put(link))
                .toString().getBytes("UTF-8");
    }
    @Test public void syncAndDownload()throws Exception{
        ArrayList<String> calls=new ArrayList<>();
        JSONObject index=Backups.sync(ACCESS,(repo,path,key,raw,max)->{
            assertEquals("trees/main?recursive=1",path);assertEquals(ACCESS,key);assertFalse(raw);calls.add(repo);
            return listing(repo.startsWith("Personal")?"Family/Passport.pdf":"Tax/T4.pdf",false);
        });
        assertEquals(Arrays.asList("PersonalBackup","CorporateBackup"),calls);
        JSONArray rows=index.getJSONArray("rows");
        assertEquals(2,rows.length());assertEquals("Passport.pdf",rows.getJSONObject(0).getString("file"));
        JSONObject row=rows.getJSONObject(1);
        byte[] expected="hello\n".getBytes("UTF-8");
        assertArrayEquals(expected,Backups.fetch(row,ACCESS,(repo,path,key,raw,max)->{
            assertEquals("CorporateBackup",repo);assertTrue(raw);assertEquals(6,max);
            assertEquals("blobs/"+row.getString("sha"),path);return expected;
        }));
        assertThrows(Backups.Problem.class,()->Backups.fetch(row,ACCESS,(a,b,c,d,e)->"alter!".getBytes()));
    }
    @Test public void acceptsOneGradleProperty()throws Exception{
        String classic="ghp_"+"X".repeat(36);
        assertEquals(classic,Backups.parseToken(classic));
        assertEquals(ACCESS,Backups.parseToken(" g_token : '"+ACCESS+"' "));
        JSONObject index=Backups.sync("g_token = \""+classic+"\"\n",(repo,path,key,raw,max)->{
            assertEquals(classic,key);
            return listing("test.pdf",false);
        });
        assertEquals(classic,index.getString("access"));
    }
    @Test public void rejectMalformedProperties(){
        for(String bad:Arrays.asList("g_token=","g_token='"+ACCESS,"x_token="+ACCESS,
                "g_token="+ACCESS+"\ng_token="+ACCESS,"# g_token="+ACCESS,ACCESS+" extra")){
            Backups.Problem e=assertThrows(Backups.Problem.class,()->Backups.parseToken(bad));
            assertFalse(e.getMessage().contains(ACCESS));
        }
    }
    @Test public void rejectPartialIndex(){
        assertThrows(Backups.Problem.class,()->Backups.sync(ACCESS,(repo,b,c,d,e)->listing("test.pdf",repo.startsWith("Corporate"))));
        assertThrows(IOException.class,()->Backups.sync(ACCESS,(repo,b,c,d,e)->{throw new IOException();}));
        assertThrows(Backups.Problem.class,()->Backups.sync("",(a,b,c,d,e)->{throw new AssertionError();}));
    }
}
