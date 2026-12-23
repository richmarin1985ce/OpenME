package org.openme.app;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;
public class DownloadSmoke {
 public static void main(String[] args)throws Exception{
  File dir=Files.createTempDirectory("localchat-dl-test").toFile();
  Catalog.Weight w=Catalog.weights("LiquidAI/LFM2.5-350M-GGUF").stream().filter(x->x.name.equals("LFM2.5-350M-Q4_K_M.gguf")).findFirst().orElseThrow(AssertionError::new);
  File file=Catalog.download(w,dir,new AtomicBoolean(false),(a,b)->{});
  if(file.length()!=w.size||!Catalog.isGGUF(file))throw new AssertionError("Downloaded model invalid");
  System.out.println("Native app downloader verified "+file.length()+" bytes and SHA256 "+w.sha);
  if(!file.delete()||!dir.delete())throw new AssertionError("Temporary cleanup failed");
 }
}
