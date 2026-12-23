package org.openme.app;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class TeamSmoke {
  public static void main(String[] args)throws Exception{
    File folder=Files.createTempDirectory("openme-team").toFile(),a=new File(folder,"a.gguf"),b=new File(folder,"b.gguf");
    try(RandomAccessFile f=new RandomAccessFile(a,"rw")){f.setLength(240_000_000L);}try(RandomAccessFile f=new RandomAccessFile(b,"rw")){f.setLength(600_000_000L);}
    List<TeamCoordinator.Agent> team=Arrays.asList(new TeamCoordinator.Agent("Analyst","explain",a),new TeamCoordinator.Agent("Reviewer","check",b));
    if(TeamCoordinator.parallelism(team,3_000_000_000L,4_000_000_000L,1024)!=1)throw new AssertionError("4 GB device parallel unsafe");
    if(TeamCoordinator.parallelism(team,1_000_000_000L,8_000_000_000L,1024)!=1)throw new AssertionError("Low available RAM parallel unsafe");
    if(TeamCoordinator.parallelism(team,5_000_000_000L,8_000_000_000L,1024)!=2)throw new AssertionError("Parallel mode unavailable");
    CountDownLatch overlap=new CountDownLatch(2);AtomicInteger active=new AtomicInteger(),peak=new AtomicInteger();
    AtomicBoolean cancelled=new AtomicBoolean(false);
    List<TeamCoordinator.Result> results=TeamCoordinator.run(team,"What is 2+2?","",false,2,4,cancelled,(agent,prompt,t)->{
      if(t!=2)throw new AssertionError("Thread budget exceeded");
      active.incrementAndGet();peak.accumulateAndGet(active.get(),Math::max);overlap.countDown();
      if(!overlap.await(3,TimeUnit.SECONDS))throw new AssertionError("No true overlap");active.decrementAndGet();return agent.name+" finds 4";
    },(n,p)->{});
    if(peak.get()!=2||results.size()!=2||results.stream().anyMatch(r->!r.ok()))throw new AssertionError("Consult did not run in parallel");
    String synth=TeamCoordinator.synthesis("What is 2+2?",results,1024,false);if(!synth.contains("Analyst finds 4")||!synth.contains("Reviewer finds 4"))throw new AssertionError("Missing coordinator handoff");
    List<String> prompts=new ArrayList<>();List<TeamCoordinator.Result> relay=TeamCoordinator.run(team,"question","",true,2,3,cancelled,(agent,prompt,t)->{prompts.add(prompt);return agent.name.equals("Analyst")?"first finding":"reviewed finding";},(n,p)->{});
    if(relay.size()!=2||prompts.get(0).contains("first finding")||!prompts.get(1).contains("first finding"))throw new AssertionError("Relay not passing results");
    List<TeamCoordinator.Result> incomplete=TeamCoordinator.run(team,"q","",false,1,3,cancelled,(agent,prompt,t)->"<think>unfinished private draft",(n,p)->{});if(incomplete.stream().anyMatch(TeamCoordinator.Result::ok)||TeamCoordinator.synthesis("q",incomplete,1024,false).contains("unfinished private draft"))throw new AssertionError("Incomplete reasoning leaked into handoff");
    cancelled.set(true);if(!TeamCoordinator.run(team,"q","",false,1,3,cancelled,(agent,prompt,t)->{throw new AssertionError("Cancelled job started");},(n,p)->{}).isEmpty())throw new AssertionError("Cancellation ignored");
    a.delete();b.delete();folder.delete();System.out.println("Memory-aware serial fallback, genuine parallel dispatch, ordered relay, synthesis and cancellation passed.");
  }
}
