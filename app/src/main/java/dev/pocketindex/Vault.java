package dev.pocketindex;

import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;

final class Vault {
    private final File dir;
    private final SecretKey key;
    JSONArray entries;
    private AtomicFile path(String name){return new AtomicFile(new File(dir,name));}
    private void write(String name,byte[] data)throws Exception{
        AtomicFile f=path(name);
        FileOutputStream out=f.startWrite();
        try{out.write(data);f.finishWrite(out);}
        catch(Exception e){f.failWrite(out);throw e;}
    }
    Vault(File dir)throws Exception{
        this.dir=dir;
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        String alias="pi.private.1";
        if(!ks.containsAlias(alias)){
            if(path("master").getBaseFile().exists()||path("records").getBaseFile().exists())throw new GeneralSecurityException();
            KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                 .build());
            gen.generateKey();
        }
        SecretKey wrapper=(SecretKey)ks.getKey(alias,null);
        if(!path("master").getBaseFile().exists()){
            if(path("records").getBaseFile().exists())throw new GeneralSecurityException();
            byte[] raw=new byte[32];new SecureRandom().nextBytes(raw);
            write("master",Crypto.seal(wrapper,raw,"master"));
            Arrays.fill(raw,(byte)0);
        }
        byte[] raw=Crypto.open(wrapper,path("master").readFully(),"master");
        key=new SecretKeySpec(raw,"AES");Arrays.fill(raw,(byte)0);
        entries=path("records").getBaseFile().exists()?new JSONArray(new String(Crypto.open(key,path("records").readFully(),"records"),"UTF-8")):new JSONArray();
    }
    ImportRules readRules()throws Exception{
        if(!path("import-rules").getBaseFile().exists())return new ImportRules(false,"","");
        return ImportRules.from(new JSONObject(new String(Crypto.open(key,path("import-rules").readFully(),"import-rules"),"UTF-8")));
    }
    void setRules(ImportRules value)throws Exception{
        write("import-rules",Crypto.seal(key,value.json().toString().getBytes("UTF-8"),"import-rules"));
    }
    JSONObject readBackups()throws Exception{
        if(!path("github").getBaseFile().exists())return new JSONObject();
        return new JSONObject(new String(Crypto.open(key,path("github").readFully(),"github"),"UTF-8"));
    }
    void setBackups(JSONObject value)throws Exception{
        write("github",Crypto.seal(key,value.toString().getBytes("UTF-8"),"github"));
    }
    void save(JSONArray next)throws Exception{
        write("records",Crypto.seal(key,next.toString().getBytes("UTF-8"),"records"));
        entries=next;
    }
    JSONObject state(String name)throws Exception{
        if(!name.matches("[a-z-]+"))throw new IllegalArgumentException();
        if(!path(name).getBaseFile().exists())return new JSONObject();
        return new JSONObject(new String(Crypto.open(key,path(name).readFully(),name),"UTF-8"));
    }
    void state(String name,JSONObject value)throws Exception{
        if(!name.matches("[a-z-]+"))throw new IllegalArgumentException();
        write(name,Crypto.seal(key,value.toString().getBytes("UTF-8"),name));
    }
    byte[] get(JSONObject row)throws Exception{
        String id=row.getString("id");
        return Crypto.open(key,path(id).readFully(),id);
    }
    boolean add(JSONArray next,String name,String category,String notes,byte[] data)throws Exception{
        String id=Crypto.hash(data);
        for(int i=0;i<next.length();i++)if(next.getJSONObject(i).optString("id").equals(id))return false;
        write(id,Crypto.seal(key,data,id));
        next.put(new JSONObject().put("id",id).put("file",name).put("title",name)
            .put("category",category).put("notes",notes).put("created",System.currentTimeMillis()));
        return true;
    }
    void remove(int i)throws Exception{
        JSONArray next=new JSONArray(entries.toString());
        JSONObject old=(JSONObject)next.remove(i);
        save(next);
        if(old.has("file"))path(old.getString("id")).delete();
    }
    void cleanup(){
        Set<String> used=new HashSet<>();
        for(int i=0;i<entries.length();i++)used.add(entries.optJSONObject(i).optString("id"));
        File[] files=dir.listFiles();
        if(files!=null)for(File f:files)if(f.getName().matches("[a-f0-9]{64}")&&!used.contains(f.getName()))f.delete();
    }
}
