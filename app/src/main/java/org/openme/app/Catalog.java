package org.openme.app;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Catalog {
    static final String HUB="https://huggingface.co";
    static final long MAX_BYTES=1_800_000_000L;
    private static final int MAX_JSON=4*1024*1024;
    static final class Repo {
        final String id, updated; final long downloads, likes;
        Repo(String id,String updated,long downloads,long likes){this.id=id;this.updated=updated;this.downloads=downloads;this.likes=likes;}
        @Override public String toString(){return id+"\nUpdated "+updated+" · "+downloads+" downloads · "+likes+" likes";}
    }
    static final class Weight {
        final String repo, revision, name, sha, license;final long size;
        Weight(String r,String v,String n,String h,String l,long s){repo=r;revision=v;name=n;sha=h;license=l;size=s;}
        String display(){return name+"\n"+human(size)+(size>1_000_000_000L?" · larger; test cautiously":"");}
    }
    interface Progress {void progress(long bytes,long total);}
    static String human(long n){return n>=1_000_000_000L?String.format(Locale.US,"%.2f GB",n/1e9):String.format(Locale.US,"%.0f MB",n/1e6);}
    static String encode(String s)throws Exception{return URLEncoder.encode(s,"UTF-8");}
    static boolean validRepo(String id){return id.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,95}/[A-Za-z0-9][A-Za-z0-9_.-]{0,95}")&&!id.contains("..");}
    static HttpURLConnection connect(String address)throws IOException{
        URL url=new URL(address);
        if(!"https".equals(url.getProtocol())||!"huggingface.co".equals(url.getHost()))throw new IOException("Only Hugging Face HTTPS catalog requests are supported.");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(45000);c.setInstanceFollowRedirects(true);c.setRequestProperty("User-Agent","OpenME/0.1 Android");
        int status=c.getResponseCode();if(status!=200){c.disconnect();throw new IOException("Catalog/download HTTP "+status);}
        if(!"https".equals(c.getURL().getProtocol())){c.disconnect();throw new IOException("Insecure redirect rejected.");}
        return c;
    }
    static String request(String path)throws Exception{
        HttpURLConnection c=connect(HUB+path);
        try(InputStream in=c.getInputStream(); ByteArrayOutputStream b=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];int n;while((n=in.read(buf))!=-1){if(b.size()+n>MAX_JSON)throw new IOException("Catalog response too large.");b.write(buf,0,n);}
            return new String(b.toByteArray(),StandardCharsets.UTF_8);
        }finally{c.disconnect();}
    }
    static List<Repo> search(String query)throws Exception{
        String q=query.trim();if(q.length()>100)throw new IOException("Search is too long.");
        // No app release needed to discover a new repository.
        String path="/api/models?filter=gguf&sort=lastModified&direction=-1&limit=45";
        if(q.startsWith("author:")) {String a=q.substring(7).trim();if(!a.matches("[A-Za-z0-9_.-]{1,96}"))throw new IOException("Invalid publisher name.");path+="&author="+encode(a);} else if(!q.isEmpty())path+="&search="+encode(q);
        JSONArray a=new JSONArray(request(path));List<Repo> out=new ArrayList<>();
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null||o.optBoolean("private",false))continue;String id=o.optString("id",o.optString("modelId",""));String date=o.optString("lastModified","unknown");if(date.length()>10)date=date.substring(0,10);if(validRepo(id))out.add(new Repo(id,date,o.optLong("downloads",0),o.optLong("likes",0)));}
        return out;
    }
    static List<Weight> weights(String id)throws Exception{
        if(!validRepo(id))throw new IOException("Use a public owner/repository name.");
        JSONObject o=new JSONObject(request("/api/models/"+id+"?blobs=true"));String rev=o.optString("sha");
        if(!rev.matches("[a-fA-F0-9]{40,64}"))throw new IOException("No immutable model revision returned.");
        if(o.optBoolean("private")||(!"false".equals(o.optString("gated","false"))&&!"null".equals(o.optString("gated","false"))))throw new IOException("This repository requires access approval; use a public GGUF or import a file.");
        JSONObject card=o.optJSONObject("cardData");String license=card==null?"See model card":card.optString("license","See model card");
        JSONArray a=o.optJSONArray("siblings");List<Weight> out=new ArrayList<>();
        if(a==null)return out;
        for(int i=0;i<a.length();i++){JSONObject f=a.optJSONObject(i);if(f==null)continue;String n=f.optString("rfilename");String low=n.toLowerCase(Locale.US);
            if(!n.matches("[A-Za-z0-9_.-]{1,160}")||!low.endsWith(".gguf")||low.contains("mmproj")||low.contains("dflash")||low.contains("dspark")||low.contains("draft")||low.matches(".*-[0-9]{5}-of-[0-9]{5}.*"))continue;
            JSONObject lfs=f.optJSONObject("lfs");if(lfs==null)continue;long size=lfs.optLong("size",f.optLong("size",0));String hash=lfs.optString("sha256","");
            if(size<=0||size>MAX_BYTES||!hash.matches("[a-fA-F0-9]{64}"))continue;
            out.add(new Weight(id,rev,n,hash,license,size));
        }
        out.sort((a1,b)->{int c=Integer.compare(rank(a1.name),rank(b.name));return c!=0?c:Long.compare(a1.size,b.size);});return out;
    }
    static int rank(String n){String u=n.toUpperCase(Locale.US);if(u.contains("Q4_K_M"))return 0;if(u.contains("Q4_0"))return 1;if(u.contains("Q4")||u.contains("IQ4"))return 2;if(u.contains("Q3"))return 3;if(u.contains("Q5"))return 4;return 5;}
    static boolean isGGUF(File f)throws IOException{try(InputStream in=new FileInputStream(f)){return in.read()=='G'&&in.read()=='G'&&in.read()=='U'&&in.read()=='F';}}
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
    static File download(Weight w,File directory,AtomicBoolean stop,Progress listener)throws Exception{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot create model folder.");
        if(directory.getUsableSpace()<w.size+100_000_000L)throw new IOException("Not enough free storage.");
        String stem=w.repo.replace('/','_')+"_"+w.sha.substring(0,8)+"_"+w.name;
        File target=new File(directory,stem);if(target.exists()&&target.length()==w.size&&isGGUF(target)){try(InputStream in=new FileInputStream(target)){MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[1024*1024];int n;while((n=in.read(buf))!=-1){if(stop.get())throw new InterruptedIOException("Cancelled");digest.update(buf,0,n);}if(hex(digest.digest()).equalsIgnoreCase(w.sha))return target;}throw new IOException("An existing model has a different checksum. Remove it from Models first.");}
        if(target.exists())throw new IOException("Model name already exists.");
        File part=File.createTempFile(".download-",".part",directory);
        HttpURLConnection c=null;
        try{
            c=connect(HUB+"/"+w.repo+"/resolve/"+w.revision+"/"+encode(w.name));
            long done=0;MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream input=new BufferedInputStream(c.getInputStream());FileOutputStream out=new FileOutputStream(part)){
                byte[] chunk=new byte[256*1024];int n;long next=0;
                while((n=input.read(chunk))!=-1){if(stop.get())throw new InterruptedIOException("Cancelled");done+=n;if(done>w.size)throw new IOException("Unexpected download size.");md.update(chunk,0,n);out.write(chunk,0,n);if(done>=next){listener.progress(done,w.size);next=done+4_000_000L;}}
                out.getFD().sync();
            }
            if(stop.get())throw new InterruptedIOException("Cancelled");
            if(done!=w.size||!hex(md.digest()).equalsIgnoreCase(w.sha)||!isGGUF(part))throw new IOException("Model failed size, SHA-256 or GGUF verification.");
            if(!part.renameTo(target))throw new IOException("Could not commit downloaded model.");
            return target;
        }finally{if(c!=null)c.disconnect();if(part.exists())part.delete();}
    }
    static File importModel(InputStream input,String name,long expected,File directory,AtomicBoolean stop,Progress listener)throws Exception{
        if(expected>MAX_BYTES)throw new IOException("This preview limits models to 1.8 GB for phone memory.");
        if(expected>0&&directory.getUsableSpace()<expected+100_000_000L)throw new IOException("Not enough free storage.");
        String safe=name.replaceAll("[^A-Za-z0-9_.-]","_");if(!safe.toLowerCase(Locale.US).endsWith(".gguf"))safe+=".gguf";if(safe.length()>140)safe=safe.substring(0,135)+".gguf";
        File target=new File(directory,safe);if(target.exists())throw new IOException("This model already exists; rename or remove the old copy.");
        File part=File.createTempFile(".import-",".part",directory);
        try{
            long done=0;try(InputStream in=input;FileOutputStream out=new FileOutputStream(part)){byte[] buf=new byte[256*1024];int n;long next=0;while((n=in.read(buf))!=-1){if(stop.get())throw new InterruptedIOException("Cancelled");done+=n;if(done>MAX_BYTES)throw new IOException("Model exceeds 1.8 GB preview limit.");out.write(buf,0,n);if(done>=next){listener.progress(done,expected);next=done+4_000_000L;}}out.getFD().sync();}
            if(stop.get())throw new InterruptedIOException("Cancelled");
            if(expected>0&&done!=expected||!isGGUF(part))throw new IOException("Model is truncated or not GGUF.");
            if(!part.renameTo(target))throw new IOException("Cannot save imported model.");return target;
        }finally{if(part.exists())part.delete();}
    }
}
