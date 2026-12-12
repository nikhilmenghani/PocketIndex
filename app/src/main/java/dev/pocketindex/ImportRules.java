package dev.pocketindex;

import java.util.*;
import org.json.*;

/** Case-insensitive exclusions shared by every import entry point. */
final class ImportRules {
    final boolean skipBooks;
    final String folders,extensions;
    private final List<String> paths=new ArrayList<>();
    private final Set<String> suffixes=new HashSet<>();
    ImportRules(boolean skipBooks,String folders,String extensions){
        this.skipBooks=skipBooks;this.folders=folders;this.extensions=extensions;
        for(String s:folders.split("[,;\\r\\n]+")){
            String path=cleanPath(s);
            if(path.isEmpty())continue;
            for(String segment:path.split("/"))if(segment.equals(".")||segment.equals("..")||segment.contains("*"))
                throw new IllegalArgumentException("Use folder names or paths without wildcards or ..");
            paths.add("/"+path+"/");
        }
        for(String s:extensions.split("[,;\\s]+")){
            String ext=s.trim().toLowerCase(Locale.ROOT).replaceFirst("^\\*?\\.","");
            if(ext.isEmpty())continue;
            if(!ext.matches("[a-z0-9]+(?:\\.[a-z0-9]+)*"))
                throw new IllegalArgumentException("Enter extensions such as pdf, .jpg or *.docx.");
            suffixes.add("."+ext);
        }
    }
    static String cleanPath(String path){
        return path.trim().replace('\\','/').replaceAll("/+","/").replaceAll("^/|/$","").toLowerCase(Locale.ROOT);
    }
    boolean allows(String path){
        String name=cleanPath(path);
        int slash=name.lastIndexOf('/');
        String folder=slash<0?"/":"/"+name.substring(0,slash)+"/";
        if(skipBooks){
            if(folder.contains("/books/")||folder.contains("/ebooks/")||folder.contains("/e-books/"))return false;
            for(String ext:Arrays.asList(".epub",".mobi",".azw",".azw3",".fb2"))if(name.endsWith(ext))return false;
        }
        for(String blocked:paths)if(folder.contains(blocked))return false;
        for(String ext:suffixes)if(name.endsWith(ext))return false;
        return true;
    }
    JSONObject json()throws JSONException{
        return new JSONObject().put("books",skipBooks).put("folders",folders).put("extensions",extensions);
    }
    static ImportRules from(JSONObject value){
        return new ImportRules(value.optBoolean("books"),value.optString("folders"),value.optString("extensions"));
    }
}
