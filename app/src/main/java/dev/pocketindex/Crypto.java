package dev.pocketindex;

import java.io.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.util.*;

final class Crypto {
    static final int MAX=24*1024*1024;
    static byte[] seal(SecretKey k,byte[] data,String tag) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,k);
        c.updateAAD(tag.getBytes("UTF-8"));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(c.getIV()); out.write(c.doFinal(data)); return out.toByteArray();
    }
    static byte[] open(SecretKey k,byte[] data,String tag) throws Exception {
        if(data.length<28) throw new IOException();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,k,new GCMParameterSpec(128,data,0,12));
        c.updateAAD(tag.getBytes("UTF-8"));
        return c.doFinal(data,12,data.length-12);
    }
    static byte[] read(InputStream in,int size) throws IOException {
        byte[] data=new byte[size];new DataInputStream(in).readFully(data);return data;
    }
    static String hash(byte[] data) throws Exception {
        StringBuilder s=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(data))
            s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }
    interface Receiver { void add(String name,String category,String notes,byte[] data) throws Exception; }
    static void unpack(InputStream source,char[] password,Receiver receiver) throws Exception {
        DataInputStream in=new DataInputStream(new BufferedInputStream(source));
        if(in.readInt()!=0x50495831) throw new IOException();
        PBEKeySpec spec=new PBEKeySpec(password,read(in,16),600000,256);
        Arrays.fill(password,'\0');
        SecretKey key=new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");
        spec.clearPassword();
        int count=in.readInt();
        if(count<1||count>500)throw new IOException();
        long total=0;
        for(int i=0;i<count;i++){
            int n=in.readInt();
            if(n<28||n>MAX+65536||(total+=n)>512L*1024*1024)throw new IOException();
            byte[] plain=open(key,read(in,n),"PIX1:"+count+":"+i);
            DataInputStream part=new DataInputStream(new ByteArrayInputStream(plain));
            String name=field(part),category=field(part),notes=field(part);
            if(name.contains("/")||name.contains("\\")||name.length()>255||name.isEmpty()||part.available()>MAX)throw new IOException();
            receiver.add(name,category,notes,read(part,part.available()));
        }
        if(in.read()!=-1)throw new IOException();
    }
    static String field(DataInputStream in)throws IOException{
        return new String(read(in,in.readUnsignedShort()),"UTF-8");
    }
}
