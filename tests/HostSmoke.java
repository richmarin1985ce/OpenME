package org.openme.app;
import java.nio.charset.StandardCharsets;
public class HostSmoke {
    public static void main(String[] args){
        NativeEngine n=new NativeEngine();String path=args[0];
        n.reset();byte[] result=n.generate(NativeEngine.utf8(path),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("Write a friendly one-sentence greeting to a new user.")},1024,64,3,0.3f,true,raw->{});
        String answer=new String(result,StandardCharsets.UTF_8);if(answer.trim().length()<3||answer.contains("<think>")&&!answer.contains("</think>"))throw new AssertionError("Empty greeting");System.out.println("LOCAL MODEL ANSWER: "+answer);
        n.reset();n.cancel();byte[] cancelled=n.generate(NativeEngine.utf8(path),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("Do not generate")},1024,64,3,0.3f,true,raw->{});if(cancelled.length!=0)throw new AssertionError("Cancel failed");
        n.reset();byte[] second=n.generate(NativeEngine.utf8(path),new byte[][]{NativeEngine.utf8("user"),NativeEngine.utf8("assistant"),NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8("I have a dog named Maple"),NativeEngine.utf8("Hello Maple!"),NativeEngine.utf8("What is my dog's name?")},1024,48,3,0.3f,true,raw->{});String text=new String(second,StandardCharsets.UTF_8);if(text.trim().isEmpty()||!text.toLowerCase(java.util.Locale.US).contains("maple"))throw new AssertionError("Empty second answer");System.out.println("MULTI-TURN ANSWER: "+text);n.close();
    }
}
