package dev.pocketindex;

import org.json.*;
import java.util.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

/** Only reads tree listings and immutable, verified blobs from two fixed origins. */
final class Backups {
    static final List<String> SOURCES=Arrays.asList("PersonalBackup","CorporateBackup");
    static final String OWNER="nikhilmenghani";
    static final class Problem extends IOException {
        Problem(String message){super(message);}
    }
    static boolean allowed(String name,long size){
        if(size<1 || size>Crypto.MAX)return false;
        String path=name.toLowerCase(Locale.ROOT);
        for(String part:path.split("/")){
            if(part.startsWith(".")||part.contains("credential")||part.contains("password")
                    ||part.contains("emergency kit")||part.contains("recovery code"))return false;
        }
        return path.endsWith(".pocketindex.json") || path.matches(".*\\.(pdf|png|jpe?g|webp|heic|docx?|xlsx?|pptx?|rtf|txt|csv)$");
    }
    static String category(String source,String name){
        String p=name.toLowerCase(Locale.ROOT);
        if(p.matches(".*(passport|aadh?aar|aadhar|birth certificate|pr card|driver.?s? licen|pan card|sin copy).*"))return "Identity";
        if(p.matches(".*(visa|travel|boarding|ticket|itinerary|flight|booking).*"))return "Travel";
        if(p.contains("credit card"))return "Cards";
        if(p.contains("bank"))return "Banking";
        if(source.equals("CorporateBackup")||p.matches(".*(employment|salary|pay.?stub|pay.?slip|t4|tax).*"))return "Work";
        return "Other";
    }
    interface Transport { byte[] get(String repo,String endpoint,String access,boolean raw,int limit)throws Exception; }
    private static byte[] request(String repo,String endpoint,String access,boolean raw,int limit)throws Exception{
        if(!SOURCES.contains(repo))throw new IOException();
        URL url=new URL("https://api.github.com/repos/"+OWNER+"/"+repo+"/git/"+endpoint);
        HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(45000);
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        c.setRequestProperty("User-Agent","PocketIndex-Android");
        c.setRequestProperty("Accept",raw?"application/vnd.github.raw+json":"application/vnd.github+json");
        c.setRequestProperty("Authorization","Bearer "+access);
        try{
            int code=c.getResponseCode();
            if(code==401)throw new Problem("GitHub rejected the token. Check its expiry and replace it.");
            if(code==403||code==429)throw new Problem("GitHub denied access or limited requests. Check Contents: Read-only or retry later.");
            if(code==404)throw new Problem("Check read access to "+repo+" and its main branch, then refresh.");
            if(code!=200)throw new Problem("GitHub could not serve "+repo+" (HTTP "+code+").");
            try(InputStream in=c.getInputStream()){
                if(raw){
                    byte[] data=Crypto.read(in,limit);
                    if(in.read()!=-1)throw new IOException();
                    return data;
                }
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[16384];
                int n;while((n=in.read(buf))!=-1){
                    if(out.size()+n>limit)throw new Problem("Repository listing too large. Previous index kept.");
                    out.write(buf,0,n);
                }
                return out.toByteArray();
            }
        }finally{c.disconnect();}
    }
    static String parseToken(String input)throws Problem{
        String value=input==null?"":input.trim();
        if(value.indexOf('\n')>=0||value.indexOf('\r')>=0)
            throw new Problem("Enter only one token or g_token property.");
        value=value.replaceFirst("^g_token[ \\t]*[=:][ \\t]*","");
        if(value.length()>=2 && (value.charAt(0)=='"' || value.charAt(0)=='\'')
                && value.charAt(0)==value.charAt(value.length()-1)){
            value=value.substring(1,value.length()-1).trim();
        }
        if(!value.matches("(?:github_pat_|ghp_)[A-Za-z0-9_]{20,255}"))
            throw new Problem("Enter a GitHub personal access token or g_token=value.");
        return value;
    }
    static JSONObject sync(String access)throws Exception{
        return sync(access,Backups::request);
    }
    static JSONObject sync(String access,Transport api)throws Exception{
        access=parseToken(access);
        JSONObject result=new JSONObject().put("access",access);
        JSONArray rows=new JSONArray();
        for(String repo:SOURCES){
            byte[] response=api.get(repo,"trees/main?recursive=1",access,false,8*1024*1024);
            JSONObject tree=new JSONObject(new String(response,StandardCharsets.UTF_8));
            if(tree.getBoolean("truncated"))throw new Problem("Incomplete tree for "+repo+". Previous index kept.");
            JSONArray files=tree.getJSONArray("tree");
            for(int i=0;i<files.length();i++){
                JSONObject f=files.getJSONObject(i);
                if(!"blob".equals(f.optString("type"))||!"100644".equals(f.optString("mode"))&&!"100755".equals(f.optString("mode")))continue;
                String path=f.getString("path");
                if(!allowed(path,f.optLong("size",-1)))continue;
                rows.put(new JSONObject().put("repo",repo).put("path",path)
                    .put("file",path.substring(path.lastIndexOf('/')+1)).put("sha",f.getString("sha"))
                    .put("category",category(repo,path)).put("size",f.getInt("size")));
            }
        }
        return result.put("rows",rows).put("updated",System.currentTimeMillis());
    }
    static void verify(byte[] data,String sha)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-1");
        digest.update(("blob "+data.length+"\0").getBytes(StandardCharsets.US_ASCII));
        StringBuilder hex=new StringBuilder();
        for(byte b:digest.digest(data))hex.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!hex.toString().equals(sha))throw new Problem("File verification failed. Refresh the repositories.");
        if(data.length<1024&&new String(data,StandardCharsets.UTF_8).startsWith("version https://git-lfs.github.com/"))
            throw new Problem("Git LFS documents require a local import.");
    }
    static byte[] fetch(JSONObject row,String access)throws Exception{
        return fetch(row,access,Backups::request);
    }
    static byte[] fetch(JSONObject row,String access,Transport api)throws Exception{
        String sha=row.getString("sha");
        int size=row.getInt("size");
        if(!sha.matches("[a-f0-9]{40}")||!allowed(row.getString("path"),size))throw new IOException();
        byte[] data=api.get(row.getString("repo"),"blobs/"+sha,access,true,size);
        verify(data,sha);
        return data;
    }
}
