package org.openme.app;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class ChatStoreSmoke{
 public static void main(String[] args)throws Exception{
    File folder=Files.createTempDirectory("openme-chats").toFile();ChatStore store=new ChatStore(folder);String first=store.newId(),second=store.newId();
    List<ChatStore.Msg> one=Arrays.asList(new ChatStore.Msg("user","First chat"),new ChatStore.Msg("assistant","First answer","complete","Researcher: finding"));
    store.save(first,one);
    List<ChatStore.Msg> two=Arrays.asList(new ChatStore.Msg("user","Second chat"),new ChatStore.Msg("assistant","partial","running",""));
    store.save(second,two);ChatStore restarted=new ChatStore(folder);
    if(restarted.list().size()!=2||!restarted.read(first).messages.get(1).text.equals("First answer")||!restarted.read(first).messages.get(1).details.contains("Researcher")||!restarted.read(second).messages.get(1).state.equals("interrupted"))throw new AssertionError("Conversation persistence or interruption status failed");
    two.get(1).text="final";two.get(1).state="complete";restarted.save(second,two);
    if(!store.read(second).messages.get(1).text.equals("final")||!store.read(first).messages.get(0).text.equals("First chat"))throw new AssertionError("Autosave replaced another conversation");
    AgentStore.Profile p=new AgentStore.Profile("id","Researcher","Find evidence","small.gguf",true);
    List<AgentStore.Profile> profiles=AgentStore.read(AgentStore.encode(Arrays.asList(p)));if(!profiles.get(0).model.equals("small.gguf")||!profiles.get(0).enabled)throw new AssertionError("Agent profile persistence");
    for(File f:folder.listFiles())f.delete();folder.delete();System.out.println("Multiple conversations, auto-save replacement, partial recovery, team notes and agent preferences passed.");
 }
}
