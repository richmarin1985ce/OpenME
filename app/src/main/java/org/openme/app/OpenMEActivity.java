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
    private TextView modelLabel,status;
    private ScrollView scroll;
    private EditText input;
    private Button send,stop,models,fresh,settings,attach,export;
    private File directory, selected;
    private boolean busy=false,generating=false;
    private NativeEngine engine;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancel=new AtomicBoolean();
    private final ArrayList<Msg> history=new ArrayList<>();
    private SharedPreferences prefs;
    private int context=1024,limit=192,threads=3;
    private float temperature=0.4f; private boolean fast=true;
    private static final int MODEL_PICK=12,TEXT_PICK=13,EXPORT_PICK=14;
    static class Msg {String role, text;Msg(String r,String t){role=r;text=t;}}
    int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+0.5f);}
    TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    Button button(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(INK);b.setTextSize(13);b.setPadding(dp(8),0,dp(8),0);b.setMinWidth(0);b.setMinimumWidth(0);return b;}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void state(String s){status.setText(s);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("local_chat",MODE_PRIVATE);
        directory=new File(getFilesDir(),"models");directory.mkdirs();
        context=prefs.getInt("context",1024);limit=prefs.getInt("limit",192);threads=prefs.getInt("threads",3);
        temperature=prefs.getFloat("temperature",0.4f);fast=prefs.getBoolean("fast",true);
        String saved=prefs.getString("model","");if(!saved.isEmpty()){File f=new File(directory,new File(saved).getName());if(f.isFile())selected=f;}
        try{engine=new NativeEngine();}catch(Throwable ex){engine=null;}
        loadHistory();makeUi();
        if(engine==null)state("Native engine could not load on this device. This build requires arm64 Android.");
        else state(selected==null?"Choose a model to begin. No network needed after download.":"Ready · conversations stay on this device");
    }
    private void makeUi(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setPadding(dp(14),dp(8),dp(14),dp(8));root.setFitsSystemWindows(true);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets sys=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(dp(14)+sys.left,dp(8)+sys.top,dp(14)+sys.right,dp(8)+sys.bottom);return WindowInsets.CONSUMED;});}
        setContentView(root);
        LinearLayout titleRow=new LinearLayout(this);titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("OpenME",27,INK);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);titleRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView pill=label("  LOCAL  ",12,ACCENT);pill.setBackground(bg(Color.rgb(35,66,62),14));pill.setPadding(dp(6),dp(4),dp(6),dp(4));titleRow.addView(pill);root.addView(titleRow);
        modelLabel=label("No model selected",14,DIM);modelLabel.setPadding(0,dp(6),0,dp(3));root.addView(modelLabel);updateModel();
        LinearLayout actions=new LinearLayout(this);models=button("Models");fresh=button("New chat");settings=button("Settings");
        actions.addView(models,new LinearLayout.LayoutParams(0,dp(46),1));actions.addView(fresh,new LinearLayout.LayoutParams(0,dp(46),1));actions.addView(settings,new LinearLayout.LayoutParams(0,dp(46),1));root.addView(actions);
        scroll=new ScrollView(this);scroll.setFillViewport(true);transcript=new LinearLayout(this);transcript.setOrientation(LinearLayout.VERTICAL);transcript.setPadding(0,dp(6),0,dp(6));scroll.addView(transcript);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        redraw();
        status=label("",12,DIM);status.setPadding(dp(3),dp(5),dp(3),dp(4));root.addView(status);
        LinearLayout comp=new LinearLayout(this);comp.setGravity(Gravity.BOTTOM);input=new EditText(this);
        input.setTextColor(INK);input.setHintTextColor(DIM);input.setHint("Ask anything…");input.setTextSize(16);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);input.setMinLines(1);input.setMaxLines(4);input.setPadding(dp(13),dp(11),dp(13),dp(11));input.setBackground(bg(PANEL,16));
        comp.addView(input,new LinearLayout.LayoutParams(0,-2,1));send=button("Send");send.setTextColor(ACCENT);send.setTextSize(15);comp.addView(send,new LinearLayout.LayoutParams(dp(72),dp(54)));root.addView(comp);
        LinearLayout extra=new LinearLayout(this);attach=button("Attach text");export=button("Save chat");stop=button("Stop");stop.setEnabled(false);extra.addView(attach,new LinearLayout.LayoutParams(0,dp(43),1));extra.addView(export,new LinearLayout.LayoutParams(0,dp(43),1));extra.addView(stop,new LinearLayout.LayoutParams(0,dp(43),1));root.addView(extra);
        models.setOnClickListener(v->modelMenu());fresh.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Start a new chat?").setMessage("Clears only this conversation. Downloaded models stay on your device.").setNegativeButton("Keep chat",null).setPositiveButton("New chat",(d,i)->{history.clear();saveHistory();redraw();}).show());
        settings.setOnClickListener(v->settingsMenu());send.setOnClickListener(v->send());stop.setOnClickListener(v->{cancel.set(true);if(generating&&engine!=null)engine.cancel();state("Stopping…");});
        export.setOnClickListener(v->{if(history.isEmpty()){toast("Nothing to save yet.");return;} Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("text/plain");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"Local-Chat.txt");startActivityForResult(i,EXPORT_PICK);});
        attach.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("text/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,TEXT_PICK);});
    }
    void updateModel(){if(modelLabel!=null)modelLabel.setText(selected==null?"No model selected":shortName(selected.getName())+" · "+Catalog.human(selected.length()));}
    String shortName(String s){return s.length()>90?s.substring(0,87)+"…":s;}
    private TextView bubble(Msg m){
        boolean user="user".equals(m.role);LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(LinearLayout.VERTICAL);wrap.setPadding(dp(10),dp(8),dp(10),dp(8));
        wrap.setBackground(bg(user?Color.rgb(31,62,61):PANEL,14));TextView who=label(user?"YOU":"LOCAL AI",11,user?ACCENT:DIM);who.setTypeface(Typeface.DEFAULT,Typeface.BOLD);wrap.addView(who);
        TextView body=label(m.text,16,INK);body.setPadding(0,dp(5),0,0);body.setTextIsSelectable(true);wrap.addView(body);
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
    private void loadHistory(){try{JSONArray a=new JSONArray(prefs.getString("history","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);String role=o.getString("role");if(role.equals("user")||role.equals("assistant"))history.add(new Msg(role,o.getString("text")));}while(!history.isEmpty()&&history.size()%2!=0)history.remove(history.size()-1);}catch(Exception e){history.clear();}}
    private void saveHistory(){try{JSONArray a=new JSONArray();int start=Math.max(0,history.size()-30);if(start%2!=0)start++;for(int i=start;i<history.size();i++){Msg m=history.get(i);a.put(new JSONObject().put("role",m.role).put("text",m.text));}prefs.edit().putString("history",a.toString()).apply();}catch(Exception ignored){}}
    void controls(boolean isBusy,boolean gen){busy=isBusy;generating=gen;models.setEnabled(!busy);fresh.setEnabled(!busy);settings.setEnabled(!busy);send.setEnabled(!busy);attach.setEnabled(!busy);export.setEnabled(!busy);stop.setEnabled(busy);}
    void end(String s){controls(false,false);state(s);}
    void send(){
        String q=input.getText().toString().trim();if(q.isEmpty())return;
        if(selected==null){modelMenu();return;}if(engine==null){toast("Native engine not available");return;}
        if(q.length()>16000){toast("Please shorten this prompt to 16,000 characters.");return;}
        cancel.set(false);engine.reset();controls(true,true);state("Loading model / generating locally…");
        File model=selected;input.setText("");history.add(new Msg("user",q));if(history.size()==1)transcript.removeAllViews();
        bubble(history.get(history.size()-1));Msg reply=new Msg("assistant","");TextView live=bubble(reply);bottom();
        int start=Math.max(0,history.size()-15);if(start%2==1)start++;
        int count=history.size()-start;byte[][] roles=new byte[count][];byte[][] texts=new byte[count][];
        for(int i=0;i<count;i++){roles[i]=NativeEngine.utf8(history.get(start+i).role);texts[i]=NativeEngine.utf8(history.get(start+i).text);}
        worker.execute(()->{
            long began=SystemClock.elapsedRealtime();
            try {
                byte[] output=engine.generate(NativeEngine.utf8(model.getAbsolutePath()),roles,texts,context,limit,threads,temperature,fast,raw->{String partial=new String(raw,StandardCharsets.UTF_8);runOnUiThread(()->{live.setText(partial);bottom();});});
                String answer=new String(output,StandardCharsets.UTF_8).trim();runOnUiThread(()->{
                    if(answer.isEmpty()){history.remove(history.size()-1);input.setText(q);redraw();end(cancel.get()?"Cancelled.":"No response. Try a smaller model or shorter prompt.");}
                    else{reply.text=answer;history.add(reply);saveHistory();live.setText(answer);bottom();boolean stillThinking=answer.contains("<think>")&&!answer.contains("</think>");end((cancel.get()?"Stopped · partial response":stillThinking?"Response stopped during reasoning; increase max tokens":"Done (token cap applies)")+" · "+((SystemClock.elapsedRealtime()-began)/1000)+" s · local");}
                });
            }catch(Throwable ex){runOnUiThread(()->{if(history.size()%2!=0)history.remove(history.size()-1);input.setText(q);redraw();end(cancel.get()?"Cancelled.":"Error: "+Objects.toString(ex.getMessage(),"model failed"));});}
        });
    }
    void modelMenu(){
        String[] options={"Choose downloaded model","Browse latest / search models","Recommended models","Import .gguf from phone","Remove a downloaded model"};
        new AlertDialog.Builder(this).setTitle("Local models").setItems(options,(d,i)->{if(i==0)installed(false);else if(i==1)searchDialog();else if(i==2)recommend();else if(i==3){Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.setType("*/*");pick.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,MODEL_PICK);}else installed(true);}).setNegativeButton("Close",null).show();
    }
    File[] modelFiles(){File[] fs=directory.listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.US).endsWith(".gguf"));if(fs==null)return new File[0];Arrays.sort(fs,Comparator.comparing(File::getName));return fs;}
    void installed(boolean delete){
        File[] fs=modelFiles();if(fs.length==0){toast("No downloaded models yet.");return;}String[] labels=new String[fs.length];for(int i=0;i<fs.length;i++)labels[i]=shortName(fs[i].getName())+" · "+Catalog.human(fs[i].length());
        new AlertDialog.Builder(this).setTitle(delete?"Remove local model":"Choose model").setItems(labels,(d,i)->{
            File f=fs[i];if(delete)new AlertDialog.Builder(this).setTitle("Delete this downloaded copy?").setMessage(f.getName()).setNegativeButton("Cancel",null).setPositiveButton("Delete",(a,j)->{controls(true,false);worker.execute(()->{if(engine!=null)engine.close();boolean ok=f.delete();runOnUiThread(()->{if(ok&&f.equals(selected)){selected=null;prefs.edit().remove("model").apply();updateModel();}end(ok?"Model removed.":"Could not delete.");});});}).show();else select(f);
        }).setNegativeButton("Close",null).show();
    }
    void select(File f){selected=f;prefs.edit().putString("model",f.getName()).apply();updateModel();state("Ready · older messages may be omitted to fit context.");}
    void recommend(){
        String[] ids={"LiquidAI/LFM3-1.7B-GGUF","LiquidAI/LFM2.5-350M-GGUF","LiquidAI/LFM2.5-1.2B-Instruct-GGUF","Qwen/Qwen2.5-0.5B-Instruct-GGUF","bartowski/Qwen_Qwen3.5-0.8B-GGUF"};
        String[] names={"LFM3 1.7B · newer chat model (updated Nov 2026; ~1.1 GB, test RAM)","LFM2.5 350M · ultra-light fallback","LFM2.5 1.2B Instruct · balanced","Qwen2.5 0.5B · proven small baseline","Qwen3.5 0.8B · compact general-purpose"};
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
        }else if(request==EXPORT_PICK){StringBuilder transcriptText=new StringBuilder("OpenME\n\n");for(Msg m:history)transcriptText.append(m.role.equals("user")?"You: ":"Local AI: ").append(m.text).append("\n\n");String plain=transcriptText.toString();controls(true,false);state("Saving chat to chosen location…");worker.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Cannot open file");out.write(plain.getBytes(StandardCharsets.UTF_8));runOnUiThread(()->end("Chat saved."));}catch(Exception ex){runOnUiThread(()->end("Export failed: "+ex.getMessage()));}});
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
        TextView note=label("A16 defaults: 1,024 context, 192 response tokens, 3 CPU threads. Keep one model active. No paid API or cloud inference. New model architecture support depends on the bundled engine.",13,DIM);note.setPadding(0,dp(13),0,dp(8));box.addView(note);
        new AlertDialog.Builder(this).setTitle("Local inference settings").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{context=Integer.parseInt(c.getSelectedItem().toString());limit=Integer.parseInt(l.getSelectedItem().toString());threads=Integer.parseInt(th.getSelectedItem().toString());fast=fastBox.isChecked();prefs.edit().putBoolean("fast",fast).putInt("context",context).putInt("limit",limit).putInt("threads",threads).apply();state("Settings saved.");}).show();
    }
    Spinner spinner(String[] vals){Spinner s=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,vals);s.setAdapter(adapter);return s;}
    @Override protected void onDestroy(){cancel.set(true);if(engine!=null){engine.cancel();worker.execute(()->engine.close());}worker.shutdown();super.onDestroy();}
}
