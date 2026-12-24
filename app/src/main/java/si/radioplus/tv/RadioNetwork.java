package si.radioplus.tv;

import android.net.Uri;
import android.text.Html;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class RadioNetwork {
    static boolean url(String s) {
        try {
            URL u=new URL(s);
            return ("http".equals(u.getProtocol())||"https".equals(u.getProtocol()))
                &&u.getHost()!=null&&!u.getHost().isEmpty()&&u.getUserInfo()==null;
        }catch(Exception e){return false;}
    }
    static String read(String address,int max,boolean httpsOnly) throws Exception {
        for(int redirect=0;redirect<4;redirect++){
            if(!url(address)||(httpsOnly&&!address.startsWith("https://")))throw new IOException("Neveljaven naslov");
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent","RadioPlusTV/2.4");
            try{
                int code=c.getResponseCode();
                if(code>=300&&code<400){String loc=c.getHeaderField("Location");if(loc==null)throw new IOException("Preusmeritev");
                    address=new URL(new URL(address),loc).toString();continue;}
                if(code!=200)throw new IOException("HTTP "+code);
                String ct=c.getContentType();if(ct!=null&&ct.matches("(?i)^(audio/(mpeg|aac|ogg|flac|mp4)|video/).*"))throw new IOException("Pričakovan besedilni odgovor");
                if(c.getContentLength()>max)throw new IOException("Prevelik odgovor");
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("Prevelik odgovor");out.write(b,0,n);}
                    return new String(out.toByteArray(),StandardCharsets.UTF_8);
                }
            }finally{c.disconnect();}
        }
        throw new IOException("Preveč preusmeritev");
    }
    static JSONArray directory(String code)throws Exception{
        if(!Arrays.asList("HR","AT","DE","IT","GB","US","ALL").contains(code))throw new IOException("Država");
        Exception last=null;
        for(String host:Arrays.asList("de1.api.radio-browser.info","nl1.api.radio-browser.info","at1.api.radio-browser.info")){
            try {
                String q=code.equals("ALL")?"/json/stations/topclick/300?hidebroken=true":
                    "/json/stations/bycountrycodeexact/"+code+"?hidebroken=true&order=clickcount&reverse=true&limit=300";
                JSONArray raw=new JSONArray(read("https://"+host+q,2_000_000,true)),out=new JSONArray();
                for(int i=0;i<raw.length()&&i<300;i++){
                    JSONObject r=raw.optJSONObject(i);if(r==null||r.optInt("lastcheckok",1)!=1)continue;
                    JSONObject x=new JSONObject();
                    for(String k:Arrays.asList("stationuuid","name","countrycode","url","url_resolved","favicon","clickcount"))x.put(k,r.opt(k));
                    out.put(x);
                }
                return out;
            }catch(Exception e){last=e;}
        }
        throw last==null?new IOException("Imenik ni dosegljiv"):last;
    }
    static String resolvePlaylist(String address)throws Exception{
        String path=new URL(address).getPath().toLowerCase(Locale.ROOT);
        if(!path.endsWith(".pls")&&!path.endsWith(".m3u"))return address;
        String raw=read(address,65536,false);
        if(raw.contains("#EXT-X-"))return address;
        for(String line:raw.split("\\r?\\n")){
            line=line.replace("\uFEFF","").trim();if(line.isEmpty()||line.startsWith("#"))continue;
            if(path.endsWith(".pls")){if(!line.matches("(?i)^file[0-9]+=.*"))continue;line=line.substring(line.indexOf('=')+1).trim();}
            String candidate=new URL(new URL(address),line).toString();if(url(candidate))return candidate;
        }
        throw new IOException("Prazna lista predvajanja");
    }
    static String clean(String s){
        if(s==null)return "";
        String t=Html.fromHtml(s.replace("\u0000","")).toString();
        return t.replaceAll("(?i)\\.(mp3|aac|wav)$","").replaceAll("(?i)\\s*\\(MMS\\s+\\d{4}\\)","")
            .replaceAll("\\s+"," ").replaceAll("^[\\s–—-]+|[\\s–—-]+$","").trim();
    }
    static String key(String s){
        return Normalizer.normalize(clean(s),Normalizer.Form.NFD).replaceAll("\\p{M}","")
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static boolean excluded(String s){
        String k=key(s);
        return k.isEmpty()||k.equals("zz")||k.equals("unknown")||k.equals("unknown artist")||
            k.matches(".*\\b(oglasi|reklame|oglas|novice|promet|govorna vsebina|news|commercials|advertisement|jingle)\\b.*");
    }
    static String[] parse(String raw,String station){
        String t=clean(raw);
        if(excluded(t)||key(t).equals(key(station)))return null;
        String[] parts=t.split("\\s+[-–—]\\s+",2);
        if(parts.length<2||excluded(parts[0])||excluded(parts[1]))return null;
        return new String[]{clean(parts[0]),clean(parts[1])};
    }
    static String[] pair(String artist,String title,String station){
        artist=clean(artist);title=clean(title);
        if(excluded(artist)||excluded(title)||key(title).equals(key(station)))return null;
        return new String[]{artist,title};
    }
    static String[] stationMetadata(String stream,String station){
        if(!url(stream))return null;
        try{
            URL u=new URL(stream);String base=u.getProtocol()+"://"+u.getAuthority();
            Matcher az=Pattern.compile("^/listen/([a-zA-Z0-9_-]+)/").matcher(u.getPath());
            if(az.find()){
                try{
                    JSONObject now=new JSONObject(read(base+"/api/nowplaying/"+az.group(1),160000,false));
                    JSONObject song=now.optJSONObject("now_playing");if(song!=null)song=song.optJSONObject("song");
                    if(song!=null){String[] p=pair(song.optString("artist"),song.optString("title"),station);if(p!=null)return p;}
                }catch(Exception ignored){}
            }
            JSONObject root=new JSONObject(read(base+"/status-json.xsl",160000,false)).optJSONObject("icestats");
            if(root==null)return null;Object source=root.opt("source");
            JSONArray list=source instanceof JSONArray?(JSONArray)source:new JSONArray().put(source);
            for(int i=0;i<list.length();i++){
                JSONObject src=list.optJSONObject(i);if(src==null)continue;
                String listen=src.optString("listenurl");
                if(!url(listen))continue;
                URL other=new URL(listen);
                if(!u.getPath().equals(other.getPath())||!u.getHost().equalsIgnoreCase(other.getHost())||effectivePort(u)!=effectivePort(other))continue;
                String[] p=pair(src.optString("artist"),src.optString("title"),station);
                if(p==null)p=parse(src.optString("title"),station);if(p!=null)return p;
            }
        }catch(Exception ignored){}
        return null;
    }
    static int effectivePort(URL u){return u.getPort()<0?u.getDefaultPort():u.getPort();}
    static String artwork(String artist,String title){
        if(excluded(artist)||excluded(title))return "";
        try{
            String term=URLEncoder.encode(artist+" "+title,"UTF-8");
            JSONArray results=new JSONObject(read("https://itunes.apple.com/search?term="+term+"&entity=song&limit=12&country=SI",500000,true)).optJSONArray("results");
            if(results==null)return "";
            for(int i=0;i<results.length();i++){
                JSONObject row=results.optJSONObject(i);if(row==null)continue;
                if(!key(row.optString("artistName")).equals(key(artist))||!key(row.optString("trackName")).equals(key(title)))continue;
                String cover=row.optString("artworkUrl100");
                if(cover.startsWith("https://"))return cover.replaceAll("/[0-9]+x[0-9]+bb","/600x600bb");
            }
        }catch(Exception ignored){}
        return "";
    }
}
