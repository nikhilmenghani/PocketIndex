package dev.pocketindex;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

/** A reviewed upload uses one non-forced Git commit. No remote deletion API exists here. */
final class GitUploads {
    interface Api { JSONObject call(String repo,String method,String path,JSONObject body)throws Exception; }
    interface Bytes { byte[] get(JSONObject record)throws Exception; }
    static final class Http implements Api {
        private final String token;
        Http(String token){this.token=token;}
        public JSONObject call(String repo,String method,String path,JSONObject body)throws Exception{
            if(!Backups.SOURCES.contains(repo)||path.contains(".."))throw new IOException();
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.github.com/repos/"+Backups.OWNER+"/"+repo+"/"+path).openConnection();
            c.setConnectTimeout(15000);c.setReadTimeout(60000);c.setUseCaches(false);c.setInstanceFollowRedirects(false);
            c.setRequestMethod(method);c.setRequestProperty("User-Agent","PocketIndex");
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/vnd.github+json");
            try{
                if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                    try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
                int code=c.getResponseCode();
                if(code==403)throw new Backups.Problem("Upload needs Contents: Read and write on the chosen repository.");
                if(code==401)throw new Backups.Problem("GitHub token expired or was rejected.");
                if(code==409||code==422)throw new Backups.Problem("Repository changed or rejected the upload. Refresh the preview.");
                if(code<200||code>=300)throw new Backups.Problem("GitHub could not complete the upload (HTTP "+code+").");
                try(InputStream in=c.getInputStream()){
                    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[16384];int n;
                    while((n=in.read(buf))!=-1){if(out.size()+n>12*1024*1024)throw new IOException();out.write(buf,0,n);}
                    return new JSONObject(out.toString("UTF-8"));
                }
            }finally{c.disconnect();}
        }
    }
    static String folder(String folder){
        String value=folder.trim().replace('\\','/').replaceAll("^/+|/+$","");
        if(value.length()>180)throw new IllegalArgumentException("Folder path is too long");
        for(String part:value.split("/"))
            if(!value.isEmpty()&&(part.isEmpty()||part.equals(".")||part.equals("..")||part.equalsIgnoreCase(".git")||part.matches(".*[\\p{Cntrl}].*")))
                throw new IllegalArgumentException("Use a relative folder path without . or ..");
        return value;
    }
    static String filename(String name){
        String value=name.replaceAll("[/\\\\\\p{Cntrl}:*?\"<>|]","_").trim();
        if(value.isEmpty()||value.equals(".")||value.equals(".."))value="Document";
        return value.length()>140?value.substring(0,140):value;
    }
    static byte[] record(JSONObject row,String attachment,String attachmentSha,int size)throws Exception{
        JSONObject clean=new JSONObject().put("schema","pocketindex.record.v1").put("uuid",row.getString("id"));
        for(String field:Arrays.asList("title","category","ref","notes"))clean.put(field,row.optString(field));
        if(row.has("ocr"))clean.put("ocr",row.getString("ocr"));
        if(attachment!=null)clean.put("attachment",attachment).put("attachmentSha",attachmentSha).put("attachmentSize",size);
        return clean.toString(2).getBytes(StandardCharsets.UTF_8);
    }
    static String blobHash(byte[] data)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-1");
        md.update(("blob "+data.length+"\0").getBytes(StandardCharsets.US_ASCII));
        StringBuilder out=new StringBuilder();
        for(byte b:md.digest(data))out.append(String.format(Locale.ROOT,"%02x",b&255));
        return out.toString();
    }
    static JSONObject plan(String repo,String directory,JSONArray selected,JSONObject links,Api api,Bytes bytes)throws Exception{
        if(!Backups.SOURCES.contains(repo))throw new IllegalArgumentException("Choose a connected repository");
        if(selected.length()==0||selected.length()>50)throw new IllegalArgumentException("Select between 1 and 50 records");
        String prefix=folder(directory);if(!prefix.isEmpty())prefix+="/";
        String commit=api.call(repo,"GET","git/ref/heads/main",null).getJSONObject("object").getString("sha");
        String tree=api.call(repo,"GET","git/commits/"+commit,null).getJSONObject("tree").getString("sha");
        JSONObject listing=api.call(repo,"GET","git/trees/"+tree+"?recursive=1",null);
        if(listing.optBoolean("truncated"))throw new Backups.Problem("Repository listing incomplete. Upload preview stopped.");
        JSONObject existing=new JSONObject(),sizes=new JSONObject();
        JSONArray files=listing.getJSONArray("tree");
        Set<String> directories=new HashSet<>();
        for(int i=0;i<files.length();i++){
            JSONObject file=files.getJSONObject(i);existing.put(file.getString("path"),file.optString("sha"));
            sizes.put(file.getString("path"),file.optInt("size"));
            if(file.optString("type").equals("tree"))directories.add(file.getString("path"));
        }
        Set<String> planned=new HashSet<>();JSONArray rows=new JSONArray();
        long total=0;
        for(int i=0;i<selected.length();i++){
            JSONObject item=selected.getJSONObject(i);String id=item.getString("id");
            byte[] data=item.has("file")?bytes.get(item):record(item,null,null,0);
            if(data.length>Crypto.MAX||(total+=data.length)>48L*1024*1024)throw new IllegalArgumentException("Choose a batch up to 48 MB, with each file up to 24 MB");
            String path=prefix+filename(item.optString("file",item.optString("title")+".pocketindex.json"));
            if(!planned.add(path))throw new IllegalArgumentException("Two selected records have the same destination filename. Sync them separately.");
            String sha=blobHash(data),remote=existing.optString(path);
            if(directories.contains(path))throw new IllegalArgumentException("A folder has the destination filename. Choose another folder.");
            String baseline=links.optString(id+"@"+repo+"/"+path);
            String status=remote.isEmpty()?"new":remote.equals(sha)?"same":remote.equals(baseline)?"update":"conflict";
            String metadata=item.has("file")?path+".pocketindex.json":"";
            if(!metadata.isEmpty()&&!planned.add(metadata))throw new IllegalArgumentException("Metadata destination overlaps another selected record");
            byte[] meta=item.has("file")?record(item,path,sha,data.length):new byte[0];
            String metadataRemote=metadata.isEmpty()?"":existing.optString(metadata);
            if(!metadataRemote.isEmpty()&&!metadataRemote.equals(blobHash(meta))&&!metadataRemote.equals(links.optString(id+"@"+repo+"/"+metadata)))status="conflict";
            rows.put(new JSONObject().put("id",id).put("title",item.optString("title")).put("path",path)
                .put("sha",sha).put("remote",remote).put("size",data.length).put("status",status).put("choice",status.equals("conflict")?"":"local")
                .put("metadata",metadata).put("metadataRemote",metadataRemote)
                .put("remoteSize",sizes.optInt(path)).put("metadataSize",sizes.optInt(metadata))
                .put("payload",Base64.getEncoder().encodeToString(data)).put("metaPayload",Base64.getEncoder().encodeToString(meta)));
        }
        return new JSONObject().put("repo",repo).put("folder",directory).put("parent",commit).put("tree",tree).put("rows",rows);
    }
    static JSONObject execute(JSONObject plan,Api api)throws Exception{
        String repo=plan.getString("repo"),parent=plan.getString("parent");
        if(!parent.equals(api.call(repo,"GET","git/ref/heads/main",null).getJSONObject("object").getString("sha")))
            throw new Backups.Problem("Repository changed since preview. Refresh and choose again.");
        JSONArray entries=new JSONArray(),results=new JSONArray();Set<String> destinations=new HashSet<>();
        JSONArray rows=plan.getJSONArray("rows");
        for(int i=0;i<rows.length();i++)if(!Arrays.asList("local","remote","both","skip").contains(rows.getJSONObject(i).optString("choice")))
            throw new IllegalArgumentException("Resolve every conflict before syncing");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String choice=row.optString("choice"),path=row.getString("path");
            if(!Arrays.asList("local","remote","both","skip").contains(choice))throw new IllegalArgumentException("Resolve every conflict before syncing");
            if(choice.equals("skip")||choice.equals("remote")){
                results.put(new JSONObject().put("id",row.getString("id")).put("path",path)
                    .put("sha",row.optString("remote")).put("size",row.optInt("remoteSize")).put("choice",choice)
                    .put("metadata",row.optString("metadata")).put("metadataRemote",row.optString("metadataRemote"))
                    .put("metadataSize",row.optInt("metadataSize")));
                continue;
            }
            if(choice.equals("both")){
                String suffix=" (PocketIndex "+row.getString("id").substring(0,8)+")";
                int dot=path.lastIndexOf('.');int slash=path.lastIndexOf('/');
                path=dot>slash?path.substring(0,dot)+suffix+path.substring(dot):path+suffix;
                // Do not overwrite a previous Keep both copy.
                JSONObject latest=api.call(repo,"GET","git/trees/"+plan.getString("tree")+"?recursive=1",null);
                JSONArray items=latest.getJSONArray("tree");
                for(int j=0;j<items.length();j++)if(items.getJSONObject(j).getString("path").equals(path))
                    throw new Backups.Problem("The Keep both filename already exists. Choose a different destination folder.");
                for(int j=0;j<items.length();j++)if(items.getJSONObject(j).getString("path").equals(path+".pocketindex.json"))
                    throw new Backups.Problem("Keep both metadata already exists. Choose a different folder.");
            }
            if(!destinations.add(path))throw new IllegalArgumentException("Duplicate destination");
            byte[] data=Base64.getDecoder().decode(row.getString("payload"));
            if(!blobHash(data).equals(row.getString("sha")))throw new IOException();
            if(!row.optString("remote").equals(row.getString("sha"))||choice.equals("both"))
                addBlob(api,repo,entries,path,data);
            String metadata=row.optString("metadata");String metaSha="";
            if(!metadata.isEmpty()){
                metadata=path+".pocketindex.json";
                JSONObject meta=new JSONObject(new String(Base64.getDecoder().decode(row.getString("metaPayload")),StandardCharsets.UTF_8)).put("attachment",path);
                byte[] bytes=meta.toString(2).getBytes(StandardCharsets.UTF_8);metaSha=blobHash(bytes);
                if(!row.optString("metadataRemote").equals(metaSha)||choice.equals("both"))
                    addBlob(api,repo,entries,metadata,bytes);
            }
            results.put(new JSONObject().put("id",row.getString("id")).put("path",path).put("sha",row.getString("sha"))
                .put("choice",choice).put("metadata",metadata).put("metaSha",metaSha));
        }
        if(entries.length()==0)return new JSONObject().put("results",results).put("repo",repo).put("commit",parent);
        String tree=api.call(repo,"POST","git/trees",new JSONObject().put("base_tree",plan.getString("tree")).put("tree",entries)).getString("sha");
        String commit=api.call(repo,"POST","git/commits",new JSONObject().put("message","PocketIndex: sync reviewed documents")
            .put("tree",tree).put("parents",new JSONArray().put(parent))).getString("sha");
        api.call(repo,"PATCH","git/refs/heads/main",new JSONObject().put("sha",commit).put("force",false));
        return new JSONObject().put("results",results).put("repo",repo).put("commit",commit);
    }
    static void addBlob(Api api,String repo,JSONArray tree,String path,byte[] data)throws Exception{
        JSONObject blob=api.call(repo,"POST","git/blobs",new JSONObject().put("encoding","base64").put("content",Base64.getEncoder().encodeToString(data)));
        if(!blob.getString("sha").equals(blobHash(data)))throw new IOException();
        tree.put(new JSONObject().put("path",path).put("mode","100644").put("type","blob").put("sha",blob.getString("sha")));
    }
}
