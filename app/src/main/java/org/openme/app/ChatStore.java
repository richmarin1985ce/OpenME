package org.openme.app;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Each conversation has its own atomic private file. UI state is separate from the messages. */
final class ChatStore {
    static final class Msg {
        String role,text,state,details;
        Msg(String r,String t){this(r,t,"complete","");}
        Msg(String r,String t,String s,String d){role=r;text=t;state=s;details=d;}
        JSONObject json()throws JSONException{return new JSONObject().put("role",role).put("text",text).put("state",state).put("details",details);}
        static Msg parse(JSONObject o)throws JSONException{return new Msg(o.getString("role"),o.optString("text",""),o.optString("state","complete"),o.optString("details",""));}
    }
    static final class Session {
        final String id,title;final long updated;final ArrayList<Msg> messages;
        Session(String i,String t,long u,ArrayList<Msg> m){id=i;title=t;updated=u;messages=m;}
    }
    private final File dir;
    ChatStore(File d)throws IOException{dir=d;if(!d.isDirectory()&&!d.mkdirs())throw new IOException("Can't create private chats directory");}
    String newId(){return UUID.randomUUID().toString();}
    private File file(String id)throws IOException{if(!id.matches("[a-f0-9-]{36}"))throw new IOException("Invalid conversation");return new File(dir,id+".json");}
    static String title(List<Msg> m){for(Msg v:m)if("user".equals(v.role)&&!v.text.trim().isEmpty()){String s=v.text.trim().replaceAll("\\s+"," ");return s.length()>60?s.substring(0,57)+"…":s;}return "New conversation";}
    synchronized void save(String id,List<Msg> messages)throws Exception{
        File target=file(id);JSONArray a=new JSONArray();for(Msg m:messages)a.put(m.json());
        JSONObject root=new JSONObject().put("id",id).put("title",title(messages)).put("updated",System.currentTimeMillis()).put("messages",a);
        File temp=File.createTempFile(".chat-",".tmp",dir);
        try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(root.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
            try{Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }finally{if(temp.exists())temp.delete();}
    }
    synchronized Session read(String id)throws Exception{
        File f=file(id);String raw=new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);
        JSONObject o=new JSONObject(raw);if(!id.equals(o.getString("id")))throw new IOException("Conversation identity mismatch");
        ArrayList<Msg> out=new ArrayList<>();JSONArray a=o.getJSONArray("messages");
        for(int i=0;i<a.length();i++){Msg m=Msg.parse(a.getJSONObject(i));if(!("user".equals(m.role)||"assistant".equals(m.role)))throw new IOException("Invalid message role");if("running".equals(m.state))m.state="interrupted";out.add(m);}
        return new Session(id,o.optString("title",title(out)),o.optLong("updated",f.lastModified()),out);
    }
    synchronized List<Session> list()throws Exception{
        File[] files=dir.listFiles(f->f.isFile()&&f.getName().endsWith(".json"));List<Session> result=new ArrayList<>();
        if(files!=null)for(File f:files){String id=f.getName().substring(0,f.getName().length()-5);Session metadata=read(id);result.add(new Session(metadata.id,metadata.title,metadata.updated,new ArrayList<>()));}
        result.sort((a,b)->Long.compare(b.updated,a.updated));return result;
    }
}
