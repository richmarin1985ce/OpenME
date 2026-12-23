package org.openme.app;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class NativeTeamSmoke {
    public static void main(String[] args)throws Exception{
        List<TeamCoordinator.Agent> agents=Arrays.asList(new TeamCoordinator.Agent("Small","answer arithmetic",new File(args[0])),new TeamCoordinator.Agent("Newer","independently check arithmetic",new File(args[1])));
        AtomicBoolean stop=new AtomicBoolean();CountDownLatch started=new CountDownLatch(2);
        TeamCoordinator.Work worker=(a,prompt,threads)->{
            try(NativeEngine n=new NativeEngine()){n.reset();started.countDown();if(!started.await(5,TimeUnit.SECONDS))throw new AssertionError("Native tasks did not overlap");
                byte[] bytes=n.generate(NativeEngine.utf8(a.model.getAbsolutePath()),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8(prompt)},1024,256,threads,0.25f,true,x->{});
                return new String(bytes,StandardCharsets.UTF_8).trim();
            }
        };
        List<TeamCoordinator.Result> r=TeamCoordinator.run(agents,"What is 2+2? Reply with only the integer.","",false,2,4,stop,worker,(name,phase)->System.out.println(name+" "+phase));
        if(r.size()!=2||r.stream().anyMatch(x->!x.ok()||!x.answer.contains("4")))throw new AssertionError("Actual multi-model failure: "+TeamCoordinator.notes(r));
        System.out.println(TeamCoordinator.notes(r));try(NativeEngine coordinator=new NativeEngine()){
            coordinator.reset();byte[] result=coordinator.generate(NativeEngine.utf8(args[1]),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8(TeamCoordinator.synthesis("What is 2+2?",r,1024,false))},1024,96,3,0.25f,true,x->{});
            String answer=new String(result,StandardCharsets.UTF_8);if(!answer.contains("4")&&!answer.toLowerCase().contains("four"))throw new AssertionError("Unexpected synthesis "+answer);System.out.println("Coordinator answer: "+answer);
        }
        // Cancellation belongs to an individual engine, never global state.
        try(NativeEngine one=new NativeEngine();NativeEngine two=new NativeEngine()){
            one.reset();two.reset();one.cancel();
            byte[] nothing=one.generate(NativeEngine.utf8(args[0]),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("Never generate")},1024,32,2,0.3f,true,x->{});
            byte[] other=two.generate(NativeEngine.utf8(args[0]),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("Say hello")},1024,32,2,0.3f,true,x->{});
            if(nothing.length!=0||other.length==0)throw new AssertionError("Cancellation leaked into other native engine");
        }
        System.out.println("Actual separate native contexts, handoff and independent cancellation passed.");
    }
}
