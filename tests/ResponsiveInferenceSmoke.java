package org.openme.app;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class ResponsiveInferenceSmoke {
    public static void main(String[] args)throws Exception{
        for(String path:args){
            try(NativeEngine n=new NativeEngine()){
                List<String> phases=Collections.synchronizedList(new ArrayList<>());
                AtomicInteger updates=new AtomicInteger();
                byte[] msg=NativeEngine.utf8("What is 2 plus 2? Give only the number.");
                NativeEngine.Callback cb=new NativeEngine.Callback(){
                    public void onToken(byte[] whole){updates.incrementAndGet();}
                    public void onPhase(String stage){phases.add(stage);}
                };
                long start=System.nanoTime();
                byte[] b=n.generate(NativeEngine.utf8(path),new byte[][]{NativeEngine.utf8("user")},new byte[][]{msg},512,96,2,0.2f,true,cb);
                String answer=new String(b,java.nio.charset.StandardCharsets.UTF_8).trim();
                if(!answer.contains("4"))throw new AssertionError("bad answer: "+answer);
                if(!phases.contains("Loading model")||!phases.contains("Preparing prompt")||phases.stream().noneMatch(x->x.startsWith("Reading prompt"))||!phases.contains("Generating response")||updates.get()==0)throw new AssertionError(phases+" updates "+updates);
                System.out.println("PASS "+path+" answer="+answer+" phases="+phases+" updates="+updates+" elapsed="+(System.nanoTime()-start)/1e9+"s");
                n.reset();CountDownLatch started=new CountDownLatch(1);ExecutorService pool=Executors.newSingleThreadExecutor();
                try{
                    Future<byte[]> generation=pool.submit(()->n.generate(NativeEngine.utf8(path),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("Write a long detailed story about a dog.")},1024,512,2,.3f,true,new NativeEngine.Callback(){
                        public void onToken(byte[] x){}
                        public void onPhase(String stage){if(stage.equals("Generating response"))started.countDown();}
                    }));
                    if(!started.await(60,TimeUnit.SECONDS))throw new AssertionError("no generation phase");
                    n.cancel();generation.get(20,TimeUnit.SECONDS);
                    System.out.println("PASS cancellation during generation");
                }finally{pool.shutdownNow();}
            }
        }
    }
}
