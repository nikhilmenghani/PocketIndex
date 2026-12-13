package dev.pocketindex;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuleBookTest {
    JSONObject row()throws Exception{return new JSONObject().put("repo","PersonalBackup").put("path","Books/Passport.pdf").put("sha","one").put("file","Passport.pdf").put("category","Identity");}
    JSONObject condition(String field,String value)throws Exception{return new JSONObject().put("field",field).put("operator","contains").put("value",value);}
    JSONObject rule(String name,String action,String mode,JSONObject... cs)throws Exception{
        return new JSONObject().put("id",name).put("name",name).put("action",action).put("mode",mode).put("conditions",new JSONArray(cs));
    }
    JSONObject book(JSONObject... rules)throws Exception{return new JSONObject().put("revision",1).put("rules",new JSONArray(rules));}
    RuleBook.Decision decision(JSONObject b,JSONObject r,String text)throws Exception{
        return RuleBook.evaluate(r,new ImportRules(false,"",""),b,new JSONObject(),text);
    }
    @Test public void firstMatchAndDisabledRules()throws Exception{
        JSONObject a=rule("identity","include","all",condition("category","identity"));
        JSONObject b=rule("pdfs","exclude","all",condition("extension","PDF"));
        assertEquals(RuleBook.Result.INCLUDE,decision(book(a,b),row(),null).result);
        a.put("enabled",false);
        assertEquals(RuleBook.Result.EXCLUDE,decision(book(a,b),row(),null).result);
    }
    @Test public void missingTextBlocksLowerPriorityUntilResolved()throws Exception{
        JSONObject a=rule("tax text","exclude","all",condition("text","Tax"));
        JSONObject b=rule("identity","include","all",condition("category","Identity"));
        assertEquals(RuleBook.Result.REVIEW,decision(book(a,b),row(),null).result);
        assertEquals(RuleBook.Result.EXCLUDE,decision(book(a,b),row(),"TAX document").result);
        assertEquals(RuleBook.Result.INCLUDE,decision(book(a,b),row(),"Passport details").result);
    }
    @Test public void allAndAnyResolveKnownConditions()throws Exception{
        JSONObject a=rule("all","exclude","all",condition("name","NOT MATCHING"),condition("text","tax"));
        assertEquals(RuleBook.Result.INCLUDE,decision(book(a),row(),null).result);
        a.put("mode","any");
        assertEquals(RuleBook.Result.REVIEW,decision(book(a),row(),null).result);
        a.getJSONArray("conditions").put(0,condition("name","Passport"));
        assertEquals(RuleBook.Result.EXCLUDE,decision(book(a),row(),null).result);
    }
    @Test public void overridesExpireWithRevisionOrVersion()throws Exception{
        JSONObject b=book(rule("pdf","exclude","all",condition("extension","pdf"))),r=row();
        JSONObject overrides=new JSONObject().put("1:"+RuleBook.key(r),"include");
        ImportRules legacy=new ImportRules(true,"","");
        assertEquals(RuleBook.Result.INCLUDE,RuleBook.evaluate(r,legacy,b,overrides,null).result);
        b.put("revision",2);
        assertEquals(RuleBook.Result.EXCLUDE,RuleBook.evaluate(r,legacy,b,overrides,null).result);
        b.put("revision",1);r.put("sha","two");
        assertEquals(RuleBook.Result.EXCLUDE,RuleBook.evaluate(r,legacy,b,overrides,null).result);
    }
    @Test public void validateAndNormalize()throws Exception{
        assertEquals("resume",RuleBook.normalize("RÉSUMÉ"));
        assertThrows(IllegalArgumentException.class,()->RuleBook.validate(rule("bad","erase","all",condition("path","x"))));
        assertThrows(IllegalArgumentException.class,()->RuleBook.validate(rule("bad","exclude","all",condition("unknown","x"))));
    }
}
