package dev.pocketindex;

import org.json.*;
import java.util.*;

/** Ordered, versioned filter rules. Unknown text is reviewable rather than a silent skip. */
final class RuleBook {
    enum Result { INCLUDE, EXCLUDE, REVIEW }
    static final class Decision {
        final Result result;final String reason;
        Decision(Result result,String reason){this.result=result;this.reason=reason;}
    }
    static String key(JSONObject row){
        return row.has("repo")?row.optString("repo")+"/"+row.optString("path")+"@"+row.optString("sha"):
            row.optString("id")+"@"+row.optLong("modified");
    }
    static Decision evaluate(JSONObject row,ImportRules legacy,JSONObject book,JSONObject overrides,String text)throws Exception{
        String path=row.optString("path",row.optString("file",row.optString("title")));
        String override=overrides.optString(book.optLong("revision")+":"+key(row));
        if(override.equals("include"))return new Decision(Result.INCLUDE,"Manual exception");
        if(override.equals("exclude"))return new Decision(Result.EXCLUDE,"Manual exception");
        if(!legacy.allows(path))return new Decision(Result.EXCLUDE,"Import settings");
        JSONArray rules=book.optJSONArray("rules");
        if(rules==null)return new Decision(Result.INCLUDE,"");
        for(int i=0;i<rules.length();i++){
            JSONObject rule=rules.getJSONObject(i);
            if(!rule.optBoolean("enabled",true))continue;
            JSONArray tests=rule.getJSONArray("conditions");
            if(tests.length()==0)continue;
            boolean any=rule.optString("mode").equals("any"),unknown=false,yes=false,no=false;
            for(int j=0;j<tests.length();j++){
                JSONObject c=tests.getJSONObject(j);
                String value;
                switch(c.getString("field")){
                    case "text": value=text;break;
                    case "name":value=row.optString("file",row.optString("title"));break;
                    case "path":value=path;break;
                    case "category":value=row.optString("category");break;
                    case "repository":value=row.optString("repo",row.optString("originRepo"));break;
                    case "extension":int dot=path.lastIndexOf('.');value=dot<0?"":path.substring(dot+1);break;
                    default:throw new IllegalArgumentException("Unsupported rule field");
                }
                if(value==null){unknown=true;continue;}
                String actual=normalize(value),expected=normalize(c.getString("value"));
                boolean match=c.optString("operator").equals("equals")?actual.equals(expected):actual.contains(expected);
                yes|=match;no|=!match;
            }
            if(any&&yes || !any&&!no&&!unknown)
                return new Decision(rule.optString("action").equals("exclude")?Result.EXCLUDE:Result.INCLUDE,rule.getString("name"));
            if(unknown && (any&&!yes || !any&&!no))
                return new Decision(Result.REVIEW,"Text needed for "+rule.getString("name"));
        }
        return new Decision(Result.INCLUDE,"No matching rule");
    }
    static String normalize(String s){
        return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","");
    }
    static void validate(JSONObject rule)throws Exception{
        if(rule.optString("name").trim().isEmpty())throw new IllegalArgumentException("Name the rule");
        if(!Arrays.asList("include","exclude").contains(rule.optString("action")))throw new IllegalArgumentException("Choose include or exclude");
        JSONArray conditions=rule.getJSONArray("conditions");
        if(conditions.length()==0)throw new IllegalArgumentException("Add a condition");
        for(int i=0;i<conditions.length();i++){
            JSONObject c=conditions.getJSONObject(i);
            if(!Arrays.asList("name","path","extension","category","repository","text").contains(c.optString("field"))
                || !Arrays.asList("contains","equals").contains(c.optString("operator")) || c.optString("value").trim().isEmpty())
                throw new IllegalArgumentException("Complete each condition");
        }
    }
}
