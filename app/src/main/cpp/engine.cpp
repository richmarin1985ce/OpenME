#include <jni.h>
#ifdef __ANDROID__
#include <android/log.h>
#else
#include <cstdio>
#endif
#include "llama.h"
#include <atomic>
#include <algorithm>
#include <stdexcept>
#include <memory>
#include <vector>
#include <string>
#include <utility>
#include <mutex>
#include <chrono>

namespace {
struct State {
    std::atomic<bool> stopped{false};
    llama_model* model = nullptr;
    std::string loaded_path;
};
std::once_flag initialized;
std::mutex model_lifecycle;
State& state(jlong h){if(!h)throw std::runtime_error("Native session unavailable.");return *reinterpret_cast<State*>(h);}
std::string bytes(JNIEnv* e,jbyteArray a) {
    if(!a) throw std::runtime_error("Missing input");
    const auto n=e->GetArrayLength(a); std::string s(n,'\0');
    if(n) e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(s.data()));
    return s;
}
jbyteArray as_bytes(JNIEnv* e,const std::string& s) {
    auto arr=e->NewByteArray(static_cast<jsize>(s.size()));
    if(arr && !s.empty()) e->SetByteArrayRegion(arr,0,static_cast<jsize>(s.size()),reinterpret_cast<const jbyte*>(s.data()));
    return arr;
}
void release_model_unlocked(State& s){if(s.model)llama_model_free(s.model);s.model=nullptr;s.loaded_path.clear();}
void release_model(State& s){std::lock_guard<std::mutex> guard(model_lifecycle);release_model_unlocked(s);}
void ensure_model(State& s,const std::string& path){
    if(s.model && s.loaded_path==path)return;
    std::lock_guard<std::mutex> guard(model_lifecycle);
    release_model_unlocked(s);
    if(s.stopped.load())throw std::runtime_error("Cancelled.");
    std::call_once(initialized,[]{llama_log_set([](ggml_log_level level,const char* message,void*){if(level>=GGML_LOG_LEVEL_ERROR){
#ifdef __ANDROID__
 __android_log_write(ANDROID_LOG_ERROR,"OpenME",message);
#else
 std::fputs(message,stderr);
#endif
}},nullptr);llama_backend_init();});
    auto p=llama_model_default_params(); p.n_gpu_layers=0;p.load_mode=LLAMA_LOAD_MODE_MMAP;p.progress_callback=[](float,void* data){return !static_cast<State*>(data)->stopped.load();};p.progress_callback_user_data=&s;
    s.model=llama_model_load_from_file(path.c_str(),p);
    if(!s.model)throw std::runtime_error("Model could not load. Check GGUF architecture, file integrity, and available RAM.");
    s.loaded_path=path;
}
std::string format(const char* tmpl,const std::vector<std::pair<std::string,std::string>>& msgs,size_t start,bool fast_lfm3){
    std::vector<llama_chat_message> chat;
    for(size_t i=start;i<msgs.size();++i)chat.push_back({msgs[i].first.c_str(),msgs[i].second.c_str()});
    int n=llama_chat_apply_template(tmpl,chat.data(),chat.size(),true,nullptr,0);
    if(n<0||n>1<<20)throw std::runtime_error("Chat template unsupported or conversation too long.");
    std::vector<char> buf(n+1);
    int result=llama_chat_apply_template(tmpl,chat.data(),chat.size(),true,buf.data(),buf.size());
    if(result<0||result>n)throw std::runtime_error("Chat template failed.");
    std::string rendered(buf.data(),result);
    // LFM3 publisher documents an empty thinking block for fast answers.
    // Apply only to the known architecture and only at the assistant prefill.
    if(fast_lfm3){
        const std::string marker="<|im_start|>assistant";
        auto at=rendered.rfind(marker);
        if(at!=std::string::npos){
            auto tail=rendered.substr(at+marker.size());
            if(tail=="\n"||tail=="\r\n"||tail=="") rendered+="<think></think>";
            else if(tail=="\n<think>"||tail=="<think>")rendered+="</think>";
        }
    }
    return rendered;
}
std::vector<llama_token> tokenize(const llama_vocab* vocab,const std::string& text){
    int need=llama_tokenize(vocab,text.data(),text.size(),nullptr,0,true,true);
    if(need>=0)throw std::runtime_error("Model tokenizer returned no prompt.");
    std::vector<llama_token> toks(-need);
    int n=llama_tokenize(vocab,text.data(),text.size(),toks.data(),toks.size(),true,true);
    if(n<=0)throw std::runtime_error("Could not tokenize prompt.");
    toks.resize(n);return toks;
}
void eval(State& s,llama_context* ctx,llama_batch_ext* batch,const llama_token* toks,int n,int pos,bool logits){
    llama_batch_ext_clear(batch);
    for(int i=0;i<n;i++){int ix=llama_batch_ext_add_token(batch,0,toks[i]);if(ix<0)throw std::runtime_error("Prompt batch overflow.");llama_pos p=pos+i;if(!llama_batch_ext_set_pos(batch,ix,&p))throw std::runtime_error("Token position rejected.");}
    if(logits)llama_batch_ext_set_output_logits(batch,n-1,true);
    if(llama_process(ctx,LLAMA_PROCESS_TYPE_DECODE,batch)!=0 && !s.stopped.load())throw std::runtime_error("Inference failed; try a smaller model or context.");
}
std::string piece(const llama_vocab* vocab,llama_token token){
    char initial[256];int n=llama_token_to_piece(vocab,token,initial,sizeof(initial),0,false);
    if(n>=0)return std::string(initial,n);if(n < -65536)throw std::runtime_error("Invalid token output.");
    std::vector<char> v(-n);n=llama_token_to_piece(vocab,token,v.data(),v.size(),0,false);if(n<0)throw std::runtime_error("Token decode failed.");return std::string(v.data(),n);
}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_openme_app_NativeEngine_generateNative(JNIEnv* e,jclass,jlong handle,jbyteArray path,jobjectArray roles,jobjectArray texts,jint context,jint limit,jint threads,jfloat temperature,jboolean fast,jobject cb){
    try{
        State& s=state(handle);auto& stopped=s.stopped;
        if(stopped.load())return as_bytes(e,"");
        auto count=e->GetArrayLength(roles);if(count!=e->GetArrayLength(texts)||count<1||count>32)throw std::runtime_error("Invalid chat.");
        std::vector<std::pair<std::string,std::string>> msgs;
        for(int i=0;i<count;i++){auto r=(jbyteArray)e->GetObjectArrayElement(roles,i);auto t=(jbyteArray)e->GetObjectArrayElement(texts,i);msgs.emplace_back(bytes(e,r),bytes(e,t));e->DeleteLocalRef(r);e->DeleteLocalRef(t);}
        jclass cl=e->GetObjectClass(cb);auto method=e->GetMethodID(cl,"onToken","([B)V");
        auto phase_method=e->GetMethodID(cl,"onPhase","(Ljava/lang/String;)V");
        if(e->ExceptionCheck())return nullptr;
        auto phase=[&](const std::string& text){auto str=e->NewStringUTF(text.c_str());e->CallVoidMethod(cb,phase_method,str);e->DeleteLocalRef(str);};
        phase("Loading model");ensure_model(s,bytes(e,path));
        if(stopped.load())return as_bytes(e,"");
        phase("Preparing prompt");
        auto* model=s.model;
        const char* tmpl=llama_model_chat_template(model,nullptr);if(!tmpl)throw std::runtime_error("This GGUF has no chat template. Import an instruct/chat version.");
        const auto* vocab=llama_model_get_vocab(model);
        char architecture[64]={0};llama_model_meta_val_str(model,"general.architecture",architecture,sizeof(architecture));
        const bool fast_lfm3=fast && std::string(architecture)=="lfm3";
        context=std::clamp(context,512,4096);limit=std::clamp(limit,32,512);threads=std::clamp(threads,1,4);
        const int reserve=std::min(limit,context/2)+8;
        size_t offset=0;auto toks=tokenize(vocab,format(tmpl,msgs,offset,fast_lfm3));
        while(toks.size()+reserve>(size_t)context && offset+2<msgs.size()){offset+=2;toks=tokenize(vocab,format(tmpl,msgs,offset,fast_lfm3));}
        if(toks.size()+reserve>(size_t)context)throw std::runtime_error("Prompt too long for this context; shorten it or raise context under Settings.");
        auto cp=llama_context_default_params();cp.n_ctx=context;cp.n_batch=std::min(32,context);cp.n_ubatch=cp.n_batch;cp.n_threads=threads;cp.n_threads_batch=threads;
        std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model,cp),llama_free);
        if(!ctx)throw std::runtime_error("Insufficient memory for context; try a smaller context.");
        llama_set_abort_callback(ctx.get(),[](void* data) {return static_cast<State*>(data)->stopped.load();},&s);
        std::unique_ptr<llama_batch_ext,decltype(&llama_batch_ext_free)> batch(llama_batch_ext_init(ctx.get()),llama_batch_ext_free);
        if(!batch)throw std::runtime_error("Unable to allocate prompt buffer.");
        std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.9f,1));llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(std::clamp((float)temperature,0.05f,1.f)));llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        int pos=0;while(pos<(int)toks.size()&&!stopped){
            phase("Reading prompt "+std::to_string(pos)+"/"+std::to_string(toks.size())+" tokens");
            int n=std::min(32,(int)toks.size()-pos);eval(s,ctx.get(),batch.get(),toks.data()+pos,n,pos,pos+n==(int)toks.size());pos+=n;
        }
        if(stopped.load())return as_bytes(e,"");
        phase("Generating response");
        std::string answer;
        auto last_update=std::chrono::steady_clock::now()-std::chrono::seconds(1);
        for(int i=0;i<limit&&pos<context&&!stopped;++i){auto tok=llama_sampler_sample(sampler.get(),ctx.get(),-1);if(llama_vocab_is_eog(vocab,tok))break;answer+=piece(vocab,tok);auto now=std::chrono::steady_clock::now();if(now-last_update>=std::chrono::milliseconds(250)||i==limit-1){last_update=now;auto a=as_bytes(e,answer);e->CallVoidMethod(cb,method,a);e->DeleteLocalRef(a);if(e->ExceptionCheck())return nullptr;}eval(s,ctx.get(),batch.get(),&tok,1,pos++,true);}
        return as_bytes(e,answer);
    }catch(const std::exception& ex){jclass cls=e->FindClass("java/lang/IllegalStateException");e->ThrowNew(cls,ex.what());return nullptr;}
}
extern "C" JNIEXPORT jlong JNICALL Java_org_openme_app_NativeEngine_createNative(JNIEnv* e,jclass){
    try{return reinterpret_cast<jlong>(new State());}catch(...){e->ThrowNew(e->FindClass("java/lang/OutOfMemoryError"),"Unable to create native model session");return 0;}
}
extern "C" JNIEXPORT void JNICALL Java_org_openme_app_NativeEngine_resetNative(JNIEnv*,jclass,jlong h){if(h)state(h).stopped=false;}
extern "C" JNIEXPORT void JNICALL Java_org_openme_app_NativeEngine_cancelNative(JNIEnv*,jclass,jlong h){if(h)state(h).stopped=true;}
extern "C" JNIEXPORT void JNICALL Java_org_openme_app_NativeEngine_unloadNative(JNIEnv*,jclass,jlong h){if(h)release_model(state(h));}
extern "C" JNIEXPORT void JNICALL Java_org_openme_app_NativeEngine_destroyNative(JNIEnv*,jclass,jlong h){if(h){auto* p=reinterpret_cast<State*>(h);release_model(*p);delete p;}}
