package org.openme.app;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
public class CatalogSmoke{
 public static void main(String[] args)throws Exception{
  List<Catalog.Repo> list=Catalog.search("1.7B");
  if(list.isEmpty())throw new AssertionError("No live results");
  System.out.println("Live latest search returned "+list.size()+" results; first: "+list.get(0));
  List<Catalog.Weight> weights=Catalog.weights("LiquidAI/LFM3-1.7B-GGUF");
  Catalog.Weight w=weights.stream().filter(x->x.name.equals("LFM3-1.7B-Q4_K_M.gguf")).findFirst().orElseThrow(AssertionError::new);
  if(w.size!=1099627808L || w.sha.length()!=64)throw new AssertionError("Incorrect model metadata");
  System.out.println("Publisher model: "+w.display()+"; "+w.revision+"; SHA256 "+w.sha);
  File dir=Files.createTempDirectory("localchat-fixture").toFile();
  byte[] sample=new byte[]{'G','G','U','F',1,2,3,4}; AtomicBoolean stop=new AtomicBoolean();
  File f=Catalog.importModel(new ByteArrayInputStream(sample),"fixture.gguf",sample.length,dir,stop,(a,b)->{});
  if(!f.isFile()||!Catalog.isGGUF(f))throw new AssertionError("Valid import check failed");
  try{Catalog.importModel(new ByteArrayInputStream(new byte[]{1,2}),"bad.gguf",2,dir,stop,(a,b)->{});throw new AssertionError("Bad file accepted");}catch(IOException expected){}
  stop.set(true);
  try{Catalog.importModel(new ByteArrayInputStream(sample),"stopped.gguf",sample.length,dir,stop,(a,b)->{});throw new AssertionError("Cancelled import accepted");}catch(InterruptedIOException expected){}
  if(dir.listFiles().length!=1)throw new AssertionError("Partial model files persisted");
  f.delete();dir.delete();System.out.println("Import, bad-header rejection, cancellation and cleanup passed.");
 }
}
