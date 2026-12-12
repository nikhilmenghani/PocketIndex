package dev.pocketindex;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

public class TransferCheck {
    static int run(byte[] input,String pwd,byte[] expected)throws Exception{
        Set<String> found=new HashSet<>();
        Crypto.unpack(new ByteArrayInputStream(input),pwd.toCharArray(),(name,cat,tag,data)->{
            if(!cat.equals("Travel")||!tag.contains("DEMO4312")||!Arrays.equals(expected,data))throw new AssertionError();
            found.add(Crypto.hash(data));
        });
        return found.size();
    }
    public static void main(String[] args)throws Exception{
        byte[] input=Files.readAllBytes(Paths.get("Demo.pidx")), pdf=Files.readAllBytes(Paths.get("Demo.pdf"));
        String pwd="sampletemporary123";
        if(run(input,pwd,pdf)!=1)throw new AssertionError();
        try{run(input,"wrong",pdf);throw new AssertionError();}catch(GeneralSecurityException expected){}
        input[input.length-1]^=1;
        try{run(input,pwd,pdf);throw new AssertionError();}catch(GeneralSecurityException expected){}
        System.out.println("Round trip, duplicate hash, wrong password and tampering checks passed");
    }
}
