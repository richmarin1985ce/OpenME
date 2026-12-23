package org.openme.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import org.openme.app.ChatStore.Msg;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class OpenMEActivity extends Activity {
    private final int BG=Color.rgb(16,21,29), PANEL=Color.rgb(26,35,45), INK=Color.rgb(235,243,242), DIM=Color.rgb(164,181,190), ACCENT=Color.rgb(117,223,194);
    private LinearLayout root, transcript;
    private TextView modelLabel,status,modeLabel;
    private ScrollView scroll;
    private EditText input;
    private Button send,stop,models,fresh,settings,attach,export,agentsButton;
    private File directory, selected;
    private boolean busy=false,generating=false;
    private NativeEngine engine;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancel=new AtomicBoolean();
    private final ArrayList<Msg> history=new ArrayList<>();
    private SharedPreferences prefs;
    private ChatStore chatStore; private ChatSaveQueue chatSaves; private Future<?> partialSave; private String sessionId,saveProblem="",agentProblem="";
    private ArrayList<AgentStore.Profile> profiles=new ArrayList<>();
    private int mode=0; private long lastSave;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long workStarted; private String workPhase="";
    private final Runnable heartbeat=new Runnable(){public void run(){
        if(!generating||destroyed)return;
        state(workPhase+" · "+((SystemClock.elapsedRealtime()-workStarted)/1000)+" s");
        ui.postDelayed(this,1000);
    }};
    void phase(String text){if(!generating||cancel.get())return;workPhase=text;state(text+" · "+((SystemClock.elapsedRealtime()-workStarted)/1000)+" s");}
    private void beginHeartbeat(String text){workStarted=SystemClock.elapsedRealtime();workPhase=text;ui.removeCallbacks(heartbeat);ui.post(heartbeat);}
    private NativeEngine.Callback progressCallback(java.util.function.Consumer<byte[]> tokens,String prefix){
        return new NativeEngine.Callback(){
            public void onToken(byte[] whole){tokens.accept(whole);}
            public void onPhase(String stage){runOnUiThread(()->{if(!destroyed)phase(prefix+stage);});}
        };
    }
    private volatile boolean destroyed=false;
    private final Set<NativeEngine> activeEngines=ConcurrentHashMap.newKeySet();
    private int context=512,limit=96,threads=2;
    private float temperature=0.4f; private boolean fast=true;
    private static final int MODEL_PICK=12,TEXT_PICK=13,EXPORT_PICK=14;
    int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+0.5f);}
    TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    Button button(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(INK);b.setTextSize(13);b.setPadding(dp(8),0,dp(8),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x5075dfc2),bg(PANEL,20),null));b.setStateListAnimator(null);return b;}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void state(String s){status.setText(s);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("local_chat",MODE_PRIVATE);
        directory=new File(getFilesDir(),"models");directory.mkdirs();
        context=prefs.getInt("context",512);limit=prefs.getInt("limit",96);threads=prefs.getInt("threads",2);
        temperature=prefs.getFloat("temperature",0.4f);fast=prefs.getBoolean("fast",true);
        String saved=prefs.getString("model","");if(!saved.isEmpty()){File f=new File(directory,new File(saved).getName());if(f.isFile())selected=f;}
        try{engine=new NativeEngine();}catch(Throwable ex){engine=null;}
        mode=Math.max(0,Math.min(2,prefs.getInt("team_mode",0)));loadAgents();loadHistory();makeUi();
        if(engine==null)state("Native engine could not load on this device. This build requires arm64 Android.");
        else state(!saveProblem.isEmpty()?saveProblem:selected==null?"Choose a model to begin. No network needed after download.":"Ready · conversations stay on this device");
    }
    private void makeUi(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setPadding(dp(14),dp(8),dp(14),dp(8));root.setFitsSystemWindows(true);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets sys=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(dp(14)+sys.left,dp(8)+sys.top,dp(14)+sys.right,dp(8)+sys.bottom);return WindowInsets.CONSUMED;});}
        setContentView(root);
        LinearLayout titleRow=new LinearLayout(this);titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("OpenME",27,INK);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);titleRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView pill=label("  LOCAL  ",12,ACCENT);pill.setBackground(bg(Color.rgb(35,66,62),14));pill.setPadding(dp(6),dp(4),dp(6),dp(4));titleRow.addView(pill);root.addView(titleRow);
        modelLabel=label("No model selected",14,DIM);modelLabel.setPadding(0,dp(6),0,dp(3));root.addView(modelLabel);modeLabel=label("",13,ACCENT);modeLabel.setPadding(dp(10),dp(5),dp(10),dp(6));modeLabel.setBackground(bg(Color.rgb(35,66,62),18));modeLabel.setOnClickListener(v->{if(!busy)modeMenu();});root.addView(modeLabel);updateModel();
        LinearLayout actions=new LinearLayout(this);models=button("Models");agentsButton=button("Agents");fresh=button("Chats");settings=button("Settings");
        for(Button b:new Button[]{models,agentsButton,fresh,settings}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.setMargins(dp(5),dp(8),dp(5),dp(7));actions.addView(b,lp);}root.addView(actions);
        scroll=new ScrollView(this);scroll.setFillViewport(true);transcript=new LinearLayout(this);transcript.setOrientation(LinearLayout.VERTICAL);transcript.setPadding(0,dp(6),0,dp(6));scroll.addView(transcript);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        redraw();
        status=label("",12,DIM);status.setPadding(dp(3),dp(5),dp(3),dp(4));root.addView(status);
        LinearLayout comp=new LinearLayout(this);comp.setGravity(Gravity.BOTTOM);input=new EditText(this);
        input.setTextColor(INK);input.setHintTextColor(DIM);input.setHint("Ask anything…");input.setTextSize(16);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);input.setMinLines(1);input.setMaxLines(4);input.setPadding(dp(13),dp(11),dp(13),dp(11));input.setBackground(bg(PANEL,24));
        comp.addView(input,new LinearLayout.LayoutParams(0,-2,1));send=button("Send");send.setTextColor(ACCENT);send.setTextSize(15);LinearLayout.LayoutParams sendLp=new LinearLayout.LayoutParams(dp(64),dp(48));sendLp.setMargins(dp(8),0,0,0);comp.addView(send,sendLp);root.addView(comp);
        LinearLayout extra=new LinearLayout(this);attach=button("Attach text");export=button("Export");stop=button("Stop");stop.setEnabled(false);for(Button b:new Button[]{attach,export,stop}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.setMargins(dp(5),dp(8),dp(5),dp(3));extra.addView(b,lp);}root.addView(extra);
        models.setOnClickListener(v->modelMenu());agentsButton.setOnClickListener(v->agentsMenu());fresh.setOnClickListener(v->chatsMenu());
        settings.setOnClickListener(v->settingsMenu());send.setOnClickListener(v->send());stop.setOnClickListener(v->stopWork());
        export.setOnClickListener(v->{if(history.isEmpty()){toast("Nothing to save yet.");return;} Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("text/plain");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"OpenME-Chat.txt");startActivityForResult(i,EXPORT_PICK);});
        attach.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("text/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,TEXT_PICK);});
    }
    void updateModel(){if(modelLabel!=null)modelLabel.setText(selected==null?"No model selected":"Selected: "+shortName(selected.getName())+" · "+Catalog.human(selected.length()));if(modeLabel!=null){long enabled=profiles.stream().filter(a->a.enabled).count();modeLabel.setText((mode==0?"Solo":mode==1?"Consult":"Relay")+" · "+enabled+" agents enabled · tap to change");}}
    String shortName(String s){return s.length()>90?s.substring(0,87)+"…":s;}
    private TextView bubble(Msg m){
        boolean user="user".equals(m.role);LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(LinearLayout.VERTICAL);wrap.setPadding(dp(10),dp(8),dp(10),dp(8));
        wrap.setBackground(bg(user?Color.rgb(31,62,61):PANEL,22));TextView who=label(user?"YOU":(!m.details.isEmpty()?"TEAM / COORDINATOR":"LOCAL AI")+("interrupted".equals(m.state)?" · INTERRUPTED":""),11,user?ACCENT:DIM);who.setTypeface(Typeface.DEFAULT,Typeface.BOLD);wrap.addView(who);
        String display=m.text.isEmpty()&&"assistant".equals(m.role)?("running".equals(m.state)?"Working…":"[Response interrupted]"):m.text;TextView body=label(display,16,INK);body.setPadding(0,dp(5),0,0);body.setTextIsSelectable(true);wrap.addView(body);
        if(!m.details.isEmpty()){Button reveal=button("Show agent handoffs");TextView detail=label(m.details,13,DIM);detail.setVisibility(View.GONE);detail.setTextIsSelectable(true);reveal.setOnClickListener(v->{boolean open=detail.getVisibility()==View.GONE;detail.setVisibility(open?View.VISIBLE:View.GONE);reveal.setText(open?"Hide agent handoffs":"Show agent handoffs");});wrap.addView(reveal);wrap.addView(detail);}
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(user?dp(25):0,dp(5),user?0:dp(19),dp(5));transcript.addView(wrap,lp);
        body.setOnLongClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("OpenME",body.getText()));toast("Copied");return true;});return body;
    }
    private void redraw(){
        transcript.removeAllViews();
        if(history.isEmpty()){
            TextView welcome=label("Your AI, on your phone.\n\nDownload a compact model or import a GGUF in Models, then chat offline. Try a small model first on the Galaxy A16.",17,DIM);
            welcome.setPadding(dp(12),dp(25),dp(12),dp(10));transcript.addView(welcome);
        }else for(Msg m:history)bubble(m);
        bottom();
    }
    private void bottom(){scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));}
    private void loadHistory(){
        try{
            chatStore=new ChatStore(new File(getFilesDir(),"conversations"));chatSaves=new ChatSaveQueue((id,msgs)->chatStore.save(id,msgs));sessionId=prefs.getString("session_id","");
            if(!sessionId.isEmpty()){ChatStore.Session s=chatStore.read(sessionId);history.addAll(s.messages);return;}
            List<ChatStore.Session> existing=chatStore.list();
            if(!existing.isEmpty()){sessionId=existing.get(0).id;history.addAll(chatStore.read(sessionId).messages);prefs.edit().putString("session_id",sessionId).apply();return;}
            sessionId=chatStore.newId();
            JSONArray legacy=new JSONArray(prefs.getString("history","[]"));
            for(int i=0;i<legacy.length();i++)history.add(Msg.parse(legacy.getJSONObject(i)));
            if(!history.isEmpty()&&"user".equals(history.get(history.size()-1).role))history.add(new Msg("assistant","","interrupted",""));
            saveHistory();
        }catch(Exception e){chatStore=null;if(chatSaves!=null){chatSaves.close();chatSaves=null;}saveProblem="Unable to open saved chats: "+e.getMessage();toast(saveProblem);}
    }
    private Future<?> enqueueHistory(){
        if(chatSaves==null||sessionId==null)throw new IllegalStateException("Chat storage unavailable");
        prefs.edit().putString("session_id",sessionId).apply();
        return chatSaves.save(sessionId,history);
    }
    private boolean saveHistory(){
        try{
            Future<?> pending=enqueueHistory();
            // Observe failures on the background worker, never block Android's UI.
            worker.execute(()->{try{pending.get();}catch(Exception e){runOnUiThread(()->saveError(e));}});
            return true;
        }catch(Exception e){saveError(e);return false;}
    }
    private void saveError(Exception e){
        if(destroyed)return;
        saveProblem="Chat was not saved: "+Objects.toString(e.getCause()!=null?e.getCause().getMessage():e.getMessage(),"storage error");
        state(saveProblem);
    }
    private void savePartial(){
        if(partialSave!=null&&!partialSave.isDone())return;
        try{if(partialSave!=null)partialSave.get();partialSave=enqueueHistory();}
        catch(Exception e){saveError(e);partialSave=null;}
    }
    private void finishSaved(String statusText){
        state("Saving conversation…");
        try{
            Future<?> saved=enqueueHistory();
            worker.execute(()->{try{saved.get();runOnUiThread(()->{if(!destroyed){saveProblem="";end(statusText);}});}
                catch(Exception e){runOnUiThread(()->{if(!destroyed){saveError(e);end(statusText);}});}});
        }catch(Exception e){saveError(e);end(statusText);}
    }
    private void startNewChat(){
        if(!saveHistory())return;
        history.clear();sessionId=chatStore.newId();input.setText("");saveHistory();redraw();state("New conversation · previous chat saved.");
    }
    private void chatsMenu(){
        if(chatStore==null){toast(saveProblem);return;}
        try{List<ChatStore.Session> rows=chatStore.list();
            String[] names=new String[rows.size()];for(int i=0;i<rows.size();i++){ChatStore.Session s=rows.get(i);names[i]=(s.id.equals(sessionId)?"● ":"")+s.title+"\n"+android.text.format.DateUtils.getRelativeTimeSpanString(s.updated);}
            new AlertDialog.Builder(this).setTitle("Saved conversations").setItems(names,(d,i)->{
                if(rows.get(i).id.equals(sessionId))return;if(!saveHistory())return;
                try{ChatStore.Session s=chatStore.read(rows.get(i).id);history.clear();history.addAll(s.messages);sessionId=s.id;input.setText("");prefs.edit().putString("session_id",sessionId).apply();redraw();state("Conversation restored.");}catch(Exception e){toast("Could not open chat: "+e.getMessage());}
            }).setPositiveButton("New chat",(d,i)->startNewChat()).setNegativeButton("Close",null).show();
        }catch(Exception e){toast("Could not list all chats: "+e.getMessage());}
    }
    void controls(boolean isBusy,boolean gen){busy=isBusy;generating=gen;models.setEnabled(!busy);agentsButton.setEnabled(!busy);fresh.setEnabled(!busy);settings.setEnabled(!busy);send.setEnabled(!busy);attach.setEnabled(!busy);export.setEnabled(!busy);stop.setEnabled(busy);}
    void end(String s){ui.removeCallbacks(heartbeat);controls(false,false);state(saveProblem.isEmpty()?s:saveProblem);updateModel();}
    private void stopWork(){cancel.set(true);if(engine!=null)engine.cancel();for(NativeEngine e:activeEngines)e.cancel();workPhase="Stopping…";state("Stopping…");}
    private ArrayList<Msg> contextMessages(String q){
        ArrayList<Msg> out=new ArrayList<>();
        for(int i=0;i+1<history.size();i++){Msg a=history.get(i),b=history.get(i+1);if("user".equals(a.role)&&"assistant".equals(b.role)&&"complete".equals(b.state)&&!b.text.isEmpty()){out.add(a);out.add(b);i++;}}
        while(out.size()>14){out.remove(0);out.remove(0);}out.add(new Msg("user",q));return out;
    }
    private String recentContext(List<Msg> msgs){StringBuilder s=new StringBuilder();for(int i=Math.max(0,msgs.size()-5);i+1<msgs.size();i++)s.append(msgs.get(i).role).append(": ").append(TeamCoordinator.clip(msgs.get(i).text,180)).append("\n");return s.toString();}
    private byte[][] roles(List<Msg> messages){byte[][] bytes=new byte[messages.size()][];for(int i=0;i<bytes.length;i++)bytes[i]=NativeEngine.utf8(messages.get(i).role);return bytes;}
    private byte[][] texts(List<Msg> messages){byte[][] bytes=new byte[messages.size()][];for(int i=0;i<bytes.length;i++)bytes[i]=NativeEngine.utf8(messages.get(i).text);return bytes;}
    private List<TeamCoordinator.Agent> activeTeam()throws IOException{
        List<TeamCoordinator.Agent> out=new ArrayList<>();
        for(AgentStore.Profile p:profiles)if(p.enabled){
            File f=new File(directory,new File(p.model).getName());
            if(!f.isFile())throw new IOException(p.name+" has a missing model. Edit or disable this agent.");
            out.add(new TeamCoordinator.Agent(p.name,p.role,f));
        }
        if(out.size()>TeamCoordinator.MAX_ACTIVE)throw new IOException("Enable up to four agents.");
        return out;
    }
    void send(){
        String q=input.getText().toString().trim();if(q.isEmpty()||busy)return;
        if(selected==null){modelMenu();return;}if(engine==null){toast("Native engine not available");return;}
        if(chatStore==null){toast(saveProblem);return;}
        final boolean team=mode!=0,relay=mode==2;
        List<TeamCoordinator.Agent> members;
        try{members=team?activeTeam():Collections.emptyList();}catch(Exception e){toast(e.getMessage());agentsMenu();return;}
        if(team&&members.isEmpty()){toast("Enable at least one agent for team mode.");agentsMenu();return;}
        if(q.length()>(team?Math.min(1800,context*2):16000)){toast("Please shorten this request for the current context.");return;}
        int slots=1;if(team&&!relay){ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);slots=mem.lowMemory?1:TeamCoordinator.parallelism(members,mem.availMem,mem.totalMem,context);}
        ActivityManager.MemoryInfo memNow=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memNow);
        if(memNow.lowMemory && selected.length()>memNow.availMem){state("Android reports low memory. Close other apps or choose a smaller model (350M–500M).");return;}
        final int parallel=slots,ctx=context,outputLimit=limit,cpu=threads;final float temp=temperature;final boolean fastReplies=fast;
        ArrayList<Msg> request=contextMessages(q);File model=selected;
        cancel.set(false);engine.reset();controls(true,true);lastSave=0;partialSave=null;saveProblem="";
        beginHeartbeat(team?(relay?"Relay · one agent at a time":parallel>1?"Consult · up to two agents in parallel":"Consult · RAM-safe serial handoffs"):"Saving request…");
        input.setText("");Msg question=new Msg("user",q);Msg reply=new Msg("assistant","","running","");
        if(history.isEmpty())transcript.removeAllViews();history.add(question);history.add(reply);
        final Future<?> initialSave;try{initialSave=enqueueHistory();}catch(Exception e){saveError(e);history.remove(reply);history.remove(question);input.setText(q);redraw();end("Could not auto-save; request retained in composer.");return;}
        bubble(question);TextView live=bubble(reply);bottom();
        worker.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT+1);
            long began=SystemClock.elapsedRealtime();
            String details="";boolean teamSucceeded=false;
            try{
                try{initialSave.get();}catch(Exception error){runOnUiThread(()->{if(!destroyed){history.remove(reply);history.remove(question);input.setText(q);redraw();saveError(error);end("Could not auto-save; request retained in composer.");}});return;}
                if(cancel.get())throw new InterruptedException("Cancelled");
                List<Msg> finalRequest=request;
                if(team){
                    engine.unload();String recent=recentContext(request);
                    List<TeamCoordinator.Result> results=TeamCoordinator.run(members,q,recent,relay,parallel,cpu,cancel,(a,p,t)->{
                        if(cancel.get())throw new InterruptedException("Cancelled");
                        try(NativeEngine session=new NativeEngine()){
                            session.reset();activeEngines.add(session);
                            try{if(cancel.get())session.cancel();byte[] raw=session.generate(NativeEngine.utf8(a.model.getAbsolutePath()),new byte[][]{NativeEngine.utf8("user")},new byte[][]{NativeEngine.utf8(p)},ctx,Math.min(outputLimit,256),t,temp,fastReplies,progressCallback(x->{},a.name+" · "));return new String(raw,StandardCharsets.UTF_8).trim();}
                            finally{activeEngines.remove(session);}
                        }
                    },(name,phase)->runOnUiThread(()->{if(!destroyed)phase(name+" · "+phase+" · "+(parallel>1?"parallel consult":"handoff"));}));
                    details=TeamCoordinator.notes(results);teamSucceeded=results.stream().anyMatch(TeamCoordinator.Result::ok);
                    final String handoffs=details;runOnUiThread(()->{if(!destroyed){reply.details=handoffs;savePartial();}});
                    if(cancel.get())throw new InterruptedException("Cancelled");
                    finalRequest=new ArrayList<>();finalRequest.add(new Msg("user",TeamCoordinator.synthesis(q,results,ctx,relay)));
                    runOnUiThread(()->{if(!destroyed)phase("Coordinator · synthesizing agent findings…");});
                    engine.reset();if(cancel.get())engine.cancel();
                }
                byte[] output=engine.generate(NativeEngine.utf8(model.getAbsolutePath()),roles(finalRequest),texts(finalRequest),ctx,outputLimit,cpu,temp,fastReplies,progressCallback(raw->{
                    String partial=new String(raw,StandardCharsets.UTF_8);runOnUiThread(()->{if(destroyed)return;reply.text=partial;live.setText(partial);bottom();long now=SystemClock.elapsedRealtime();if(now-lastSave>=1500){lastSave=now;savePartial();}});
                },team?"Coordinator · ":""));
                final String answer=new String(output,StandardCharsets.UTF_8).trim(),notes=details;final boolean contributors=teamSucceeded;
                runOnUiThread(()->{if(destroyed)return;reply.text=answer;reply.details=notes;reply.state=cancel.get()||answer.isEmpty()?"interrupted":"complete";ui.removeCallbacks(heartbeat);redraw();
                    String tail=team?(contributors?" · team findings saved":" · no usable agent findings"):"";
                    finishSaved((cancel.get()?"Stopped · autosaved":answer.isEmpty()?"No response; chat retained":answer.contains("<think>")&&!answer.contains("</think>")?"Response stopped during reasoning":"Done · autosaved")+tail+" · "+((SystemClock.elapsedRealtime()-began)/1000)+" s");
                });
            }catch(Throwable ex){
                final String notes=details,error=Objects.toString(ex.getMessage(),"inference failed");runOnUiThread(()->{if(destroyed)return;reply.details=notes;reply.state="interrupted";ui.removeCallbacks(heartbeat);redraw();finishSaved(cancel.get()?"Stopped · conversation kept":"Error: "+error+" · conversation kept");});
            }
        });
    }
    void loadAgents(){try{profiles=AgentStore.read(prefs.getString("agents","[]"));}catch(Exception e){profiles=new ArrayList<>();agentProblem="Agent preferences could not be opened.";}}
    boolean saveAgents(){try{if(!prefs.edit().putString("agents",AgentStore.encode(profiles)).commit())throw new IOException("Preferences not saved");updateModel();return true;}catch(Exception e){toast("Could not save agents: "+e.getMessage());return false;}}
    void modeMenu(){
        String[] names={"Solo · selected model only","Consult · teammates then coordinator","Relay · pass each result to the next agent"};
        new AlertDialog.Builder(this).setTitle("Conversation mode").setSingleChoiceItems(names,mode,(d,i)->{mode=i;prefs.edit().putInt("team_mode",mode).apply();updateModel();d.dismiss();}).setNegativeButton("Close",null).show();
    }
    void agentsMenu(){
        if(!agentProblem.isEmpty()){toast(agentProblem);return;}
        String[] names=new String[profiles.size()];for(int i=0;i<profiles.size();i++){AgentStore.Profile p=profiles.get(i);File f=new File(directory,new File(p.model).getName());names[i]=(p.enabled?"● ":"○ ")+p.name+" · "+(p.enabled?"enabled":"paused")+"\n"+shortName(p.model)+(f.isFile()?"":" · missing");}
        new AlertDialog.Builder(this).setTitle("Agents · "+profiles.stream().filter(p->p.enabled).count()+" enabled").setItems(names,(d,i)->editAgent(i)).setPositiveButton("Add agent",(d,i)->editAgent(-1)).setNeutralButton("Mode",(d,i)->modeMenu()).setNegativeButton("Close",null).show();
    }
    void editAgent(int index){
        File[] files=modelFiles();if(files.length==0){toast("Download or import a model first.");modelMenu();return;}
        AgentStore.Profile old=index<0?null:profiles.get(index);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(12),dp(20),dp(6));
        EditText name=new EditText(this);name.setSingleLine(true);name.setHint("Agent name");if(old!=null)name.setText(old.name);box.addView(name);
        EditText role=new EditText(this);role.setHint("Responsibility, e.g. check assumptions");role.setMinLines(2);role.setMaxLines(4);if(old!=null)role.setText(old.role);box.addView(role);
        box.addView(label("Model",14,DIM));String[] names=Arrays.stream(files).map(f->shortName(f.getName())).toArray(String[]::new);Spinner model=spinner(names);box.addView(model);
        if(old!=null)for(int i=0;i<files.length;i++)if(files[i].getName().equals(old.model))model.setSelection(i);
        CheckBox enabled=new CheckBox(this);enabled.setText("Enabled in team");enabled.setChecked(old==null||old.enabled);box.addView(enabled);
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(old==null?"Create agent":"Edit agent").setView(box).setPositiveButton("Save",(d,i)->{
            String n=name.getText().toString().trim(),r=role.getText().toString().trim();if(n.isEmpty()||n.length()>60||r.isEmpty()||r.length()>250){toast("Name 1–60 characters and responsibility 1–250 required.");return;}
            long others=profiles.stream().filter(p->p.enabled&&(old==null||!p.id.equals(old.id))).count();if(enabled.isChecked()&&others>=TeamCoordinator.MAX_ACTIVE){toast("Enable at most four agents per request.");return;}
            AgentStore.Profile p=new AgentStore.Profile(old==null?UUID.randomUUID().toString():old.id,n,r,files[model.getSelectedItemPosition()].getName(),enabled.isChecked());
            if(index<0)profiles.add(p);else profiles.set(index,p);if(!saveAgents()){if(index<0)profiles.remove(profiles.size()-1);else profiles.set(index,old);}agentsMenu();
        }).setNegativeButton("Cancel",null);
        if(old!=null)b.setNeutralButton("Remove",(d,i)->new AlertDialog.Builder(this).setTitle("Remove agent?").setMessage(old.name+" will be removed; the downloaded model stays.").setNegativeButton("Cancel",null).setPositiveButton("Remove",(di,j)->{profiles.remove(index);if(!saveAgents())profiles.add(index,old);agentsMenu();}).show());
        b.show();
    }
    void modelMenu(){
        String[] options={"Choose downloaded model","Browse latest / search models","Recommended models","Import .gguf from phone","Remove a downloaded model"};
        new AlertDialog.Builder(this).setTitle("Models on device · "+modelFiles().length).setItems(options,(d,i)->{if(i==0)installed(false);else if(i==1)searchDialog();else if(i==2)recommend();else if(i==3){Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.setType("*/*");pick.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,MODEL_PICK);}else installed(true);}).setNegativeButton("Close",null).show();
    }
    File[] modelFiles(){File[] fs=directory.listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.US).endsWith(".gguf"));if(fs==null)return new File[0];Arrays.sort(fs,Comparator.comparing(File::getName));return fs;}
    void installed(boolean delete){
        File[] fs=modelFiles();if(fs.length==0){toast("No downloaded models yet.");return;}String[] labels=new String[fs.length];for(int i=0;i<fs.length;i++)labels[i]=(fs[i].equals(selected)?"● ":"")+shortName(fs[i].getName())+" · "+Catalog.human(fs[i].length());
        new AlertDialog.Builder(this).setTitle(delete?"Remove local model":"Choose model").setItems(labels,(d,i)->{
            File f=fs[i];if(delete)new AlertDialog.Builder(this).setTitle("Delete this downloaded copy?").setMessage(f.getName()).setNegativeButton("Cancel",null).setPositiveButton("Delete",(a,j)->{controls(true,false);worker.execute(()->{if(engine!=null)engine.unload();boolean ok=f.delete();runOnUiThread(()->{if(ok&&f.equals(selected)){selected=null;prefs.edit().remove("model").apply();updateModel();}end(ok?"Model removed.":"Could not delete.");});});}).show();else select(f);
        }).setNegativeButton("Close",null).show();
    }
    void select(File f){selected=f;prefs.edit().putString("model",f.getName()).apply();updateModel();state("Selected model · loads when you send a message.");worker.execute(()->{if(engine!=null)engine.unload();});}
    void recommend(){
        String[] ids={"LiquidAI/LFM2.5-350M-GGUF","LiquidAI/LFM3-1.7B-GGUF","LiquidAI/LFM2.5-1.2B-Instruct-GGUF","Qwen/Qwen2.5-0.5B-Instruct-GGUF","bartowski/Qwen_Qwen3.5-0.8B-GGUF"};
        String[] names={"LFM2.5 350M · start here on A16 (~229 MB)","LFM3 1.7B · newer chat model (updated Nov 2026; ~1.1 GB, slower)","LFM2.5 1.2B Instruct · balanced","Qwen2.5 0.5B · proven small baseline","Qwen3.5 0.8B · compact general-purpose"};
        new AlertDialog.Builder(this).setTitle("Starter picks — file list fetched live").setItems(names,(d,i)->loadRepo(ids[i])).setNegativeButton("Close",null).show();
    }
    void searchDialog(){
        EditText q=new EditText(this);q.setSingleLine(true);q.setText("1.7B");q.setHint("Search 350M, 0.8B, or author:LiquidAI");q.setPadding(dp(14),dp(8),dp(14),dp(8));
        new AlertDialog.Builder(this).setTitle("Live Hugging Face model catalog").setMessage("Sorted by repository update date, not model training date. Search compact models (350M–2B), author:LiquidAI, or enter owner/repository. Only compatible single-file GGUFs under 1.8 GB appear after choosing a repo.").setView(q)
          .setPositiveButton("Search",(d,i)->{String s=q.getText().toString().trim();if(Catalog.validRepo(s))loadRepo(s);else search(s);})
          .setNeutralButton("Newest updates",(d,i)->search("")).setNegativeButton("Cancel",null).show();
    }
    void search(String query){
        cancel.set(false);controls(true,false);state("Fetching live model catalog…");
        worker.execute(()->{try{List<Catalog.Repo> rows=Catalog.search(query);runOnUiThread(()->{end("Live catalog updated.");if(cancel.get())return;if(rows.isEmpty()){toast("No results. Try a different search.");return;}String[] labels=rows.stream().map(Catalog.Repo::toString).toArray(String[]::new);new AlertDialog.Builder(this).setTitle("Recently updated repos").setItems(labels,(d,i)->loadRepo(rows.get(i).id)).setNegativeButton("Close",null).show();});}catch(Exception ex){runOnUiThread(()->end("Catalog unavailable: "+ex.getMessage()+". Imported/downloaded models still work."));}});
    }
    void loadRepo(String id){
        cancel.set(false);controls(true,false);state("Checking model files and sizes…");
        worker.execute(()->{try{List<Catalog.Weight> ws=Catalog.weights(id);runOnUiThread(()->{end("Model files checked.");if(cancel.get())return;if(ws.isEmpty()){toast("No verified single GGUF below 1.8 GB. Try a smaller chat model.");return;}
          String[] labels=ws.stream().map(Catalog.Weight::display).toArray(String[]::new);new AlertDialog.Builder(this).setTitle(id).setItems(labels,(d,i)->confirmDownload(ws.get(i))).setNeutralButton("Model card",(d,i)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Catalog.HUB+"/"+id)))).setNegativeButton("Close",null).show();
        });}catch(Exception ex){runOnUiThread(()->end("Could not list files: "+ex.getMessage()));}});
    }
    void confirmDownload(Catalog.Weight w){
        new AlertDialog.Builder(this).setTitle("Download model?").setMessage(w.repo+"\n"+w.name+" · "+Catalog.human(w.size)+"\nLicense: "+w.license+"\n\nUse Wi-Fi. File size is not total RAM use. Large or newly released models may not load; no paid API is used.").setNegativeButton("Cancel",null).setNeutralButton("License / card",(d,i)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Catalog.HUB+"/"+w.repo)))).setPositiveButton("Download",(d,i)->download(w)).show();
    }
    void progress(long done,long total){runOnUiThread(()->state("Model transfer · "+Catalog.human(done)+(total>0?" / "+Catalog.human(total):"")));}
    void download(Catalog.Weight w){
        cancel.set(false);controls(true,false);state("Downloading model directly from Hugging Face…");
        worker.execute(()->{try{File f=Catalog.download(w,directory,cancel,this::progress);runOnUiThread(()->{end("Checksum verified. Model ready.");select(f);});}catch(Exception ex){runOnUiThread(()->end(cancel.get()?"Download cancelled.":"Download failed: "+ex.getMessage()));}});
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==MODEL_PICK){
            String name="imported.gguf";long size=-1;try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()){if(!c.isNull(0))name=c.getString(0);if(!c.isNull(1))size=c.getLong(1);}}catch(Exception ignored){}
            final String n=name;final long bytes=size;cancel.set(false);controls(true,false);state("Copying model into private app storage…");worker.execute(()->{try{InputStream in=getContentResolver().openInputStream(uri);if(in==null)throw new IOException("Cannot read selected file.");File f=Catalog.importModel(in,n,bytes,directory,cancel,this::progress);runOnUiThread(()->{end("Model copied.");select(f);});}catch(Exception ex){runOnUiThread(()->end("Import failed: "+ex.getMessage()));}});
        }else if(request==EXPORT_PICK){StringBuilder transcriptText=new StringBuilder("OpenME\n\n");for(Msg m:history)transcriptText.append(m.role.equals("user")?"You: ":"Local AI: ").append(m.text).append(m.details.isEmpty()?"":"\nAgent handoffs:\n"+m.details).append("\n\n");String plain=transcriptText.toString();controls(true,false);state("Exporting chat to chosen location…");worker.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Cannot open file");out.write(plain.getBytes(StandardCharsets.UTF_8));runOnUiThread(()->end("Chat exported."));}catch(Exception ex){runOnUiThread(()->end("Export failed: "+ex.getMessage()));}});
        }else if(request==TEXT_PICK){
            controls(true,false);state("Reading selected text locally…");worker.execute(()->{try(InputStream in=getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException("Cannot open file.");byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>48000)throw new IOException("Text file too large; attach a smaller excerpt.");out.write(buf,0,n);}String t=new String(out.toByteArray(),StandardCharsets.UTF_8);runOnUiThread(()->{input.append("\n\nAttached text:\n"+t);end("Text attached. Shorten the prompt to fit context.");});}catch(Exception ex){runOnUiThread(()->end("Attachment failed: "+ex.getMessage()));}});
        }
    }
    void settingsMenu(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(12),dp(20),dp(8));
        box.addView(label("Context size (smaller uses less RAM)",14,INK));Spinner c=spinner(new String[]{"512","1024","2048","4096"});c.setSelection(context==512?0:context==2048?2:context==4096?3:1);box.addView(c);
        box.addView(label("Max response tokens",14,INK));Spinner l=spinner(new String[]{"96","192","256","512"});l.setSelection(limit==96?0:limit==256?2:limit==512?3:1);box.addView(l);
        box.addView(label("CPU threads",14,INK));Spinner th=spinner(new String[]{"1","2","3","4"});th.setSelection(Math.max(0,Math.min(3,threads-1)));box.addView(th);
        CheckBox fastBox=new CheckBox(this);fastBox.setText("Fast answer mode (LFM3)");fastBox.setChecked(fast);box.addView(fastBox);
        TextView note=label("A16 responsive defaults: 512 context, 96 response tokens, 2 CPU threads. Increase these after checking speed and RAM. Consult uses two models only with sufficient available RAM; otherwise agents run serially. No paid API or cloud inference. New model architecture support depends on the bundled engine.",13,DIM);note.setPadding(0,dp(13),0,dp(8));box.addView(note);
        new AlertDialog.Builder(this).setTitle("Local inference settings").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{context=Integer.parseInt(c.getSelectedItem().toString());limit=Integer.parseInt(l.getSelectedItem().toString());threads=Integer.parseInt(th.getSelectedItem().toString());fast=fastBox.isChecked();prefs.edit().putBoolean("fast",fast).putInt("context",context).putInt("limit",limit).putInt("threads",threads).apply();state("Settings saved.");}).show();
    }
    Spinner spinner(String[] vals){Spinner s=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,vals);s.setAdapter(adapter);return s;}
    @Override protected void onPause(){if(chatStore!=null&&!history.isEmpty())saveHistory();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;ui.removeCallbacks(heartbeat);cancel.set(true);for(NativeEngine e:activeEngines)e.cancel();if(engine!=null){engine.cancel();worker.execute(()->engine.close());}worker.shutdown();if(chatSaves!=null)chatSaves.close();super.onDestroy();}
}
