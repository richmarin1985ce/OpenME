package org.openme.app;
import org.json.*;
import java.util.*;

final class AgentStore {
    static final class Profile {
        final String id,name,role,model;final boolean enabled;
        Profile(String i,String n,String r,String m,boolean e){id=i;name=n;role=r;model=m;enabled=e;}
        JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("name",name).put("role",role).put("model",model).put("enabled",enabled);}
    }
    static ArrayList<Profile> read(String raw)throws JSONException{
        JSONArray a=new JSONArray(raw);ArrayList<Profile> out=new ArrayList<>();HashSet<String> ids=new HashSet<>();
        for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);String id=o.getString("id");if(!ids.add(id))throw new JSONException("Duplicate agent");
            out.add(new Profile(id,o.getString("name"),o.getString("role"),o.getString("model"),o.optBoolean("enabled",true)));}
        return out;
    }
    static String encode(List<Profile> profiles)throws JSONException{JSONArray a=new JSONArray();for(Profile p:profiles)a.put(p.json());return a.toString();}
}
