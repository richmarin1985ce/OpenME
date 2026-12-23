package org.openme.app;

import java.util.*;
import java.util.concurrent.*;
import org.openme.app.ChatStore.Msg;

/** Serialize durable chat writes off the Android main thread. */
final class ChatSaveQueue implements AutoCloseable {
    interface Writer { void write(String id, List<Msg> messages) throws Exception; }
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(r,"OpenME-chat-io"));
    private final Writer writer;
    ChatSaveQueue(Writer writer){this.writer=writer;}
    Future<?> save(String id,List<Msg> messages){
        ArrayList<Msg> snapshot=new ArrayList<>(messages.size());
        for(Msg m:messages)snapshot.add(new Msg(m.role,m.text,m.state,m.details));
        return io.submit(()->{writer.write(id,snapshot);return null;});
    }
    @Override public void close(){io.shutdown();}
}
