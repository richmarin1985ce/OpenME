package org.openme.app;
import java.util.*;
import java.util.concurrent.*;
import org.openme.app.ChatStore.Msg;

/** A deliberately slow disk must not block Send, streaming updates or Stop. */
public class ChatSaveQueueSmoke {
    public static void main(String[] args)throws Exception{
        CountDownLatch writeEntered=new CountDownLatch(1),releaseDisk=new CountDownLatch(1);
        List<String> written=Collections.synchronizedList(new ArrayList<>());
        try(ChatSaveQueue q=new ChatSaveQueue((id,m)->{
            writeEntered.countDown();
            if(!releaseDisk.await(5,TimeUnit.SECONDS))throw new AssertionError("disk gate timed out");
            written.add(id+":"+m.get(0).text+":"+m.get(0).state);
        })){
            ArrayList<Msg> history=new ArrayList<>();history.add(new Msg("assistant","first","running",""));
            String id="chat-1";
            long start=System.nanoTime();Future<?> initial=q.save(id,history);
            if(!writeEntered.await(2,TimeUnit.SECONDS))throw new AssertionError("worker never started");
            if(initial.isDone())throw new AssertionError("slow storage unexpectedly complete");
            history.get(0).text="later";history.get(0).state="complete";
            Future<?> complete=q.save(id,history);
            history.clear();history.add(new Msg("user","new chat"));
            Future<?> second=q.save("chat-2",history);
            if(System.nanoTime()-start>TimeUnit.SECONDS.toNanos(2))throw new AssertionError("caller blocked on storage");
            releaseDisk.countDown();initial.get(3,TimeUnit.SECONDS);complete.get(3,TimeUnit.SECONDS);second.get(3,TimeUnit.SECONDS);
            if(!written.equals(Arrays.asList("chat-1:first:running","chat-1:later:complete","chat-2:new chat:complete")))throw new AssertionError(written.toString());
        }
        System.out.println("PASS slow-storage nonblocking caller, immutable snapshots, ordered final commits");
        try(ChatSaveQueue broken=new ChatSaveQueue((id,h)->{throw new java.io.IOException("disk full");})){
            try{broken.save("chat-3",Collections.emptyList()).get(3,TimeUnit.SECONDS);throw new AssertionError("lost storage failure");}
            catch(ExecutionException e){if(!e.getCause().getMessage().equals("disk full"))throw e;}
        }
        System.out.println("PASS storage failure reaches caller");
    }
}
