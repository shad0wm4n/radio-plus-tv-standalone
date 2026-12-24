package si.radioplus.tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.JavascriptInterface;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.widget.Toast;
import android.content.Intent;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Build;
import android.webkit.WebResourceResponse;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.ByteArrayInputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.net.Uri;

@androidx.media3.common.util.UnstableApi
public class MainActivity extends Activity {
    private static final String ASSET_HOST="appassets.androidplatform.net";
    private static final String RADIO_URL="https://"+ASSET_HOST+"/assets/index.html";
    private volatile PlaybackService playback;
    private boolean bound=false;
    private volatile boolean destroyed=false;
    private final ExecutorService directories=Executors.newSingleThreadExecutor();
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName n,IBinder b){playback=((PlaybackService.LocalBinder)b).service();}
        @Override public void onServiceDisconnected(ComponentName n){playback=null;}
    };
    private void command(String action,String station){
        Intent i=new Intent(this,PlaybackService.class).setAction(action);
        if(station!=null)i.putExtra("station",station);
        try{
            if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);
        }catch(Exception e){Toast.makeText(this,"Predvajalnika ni mogoče zagnati",Toast.LENGTH_SHORT).show();}
    }
    public final class NativeBridge {
        @JavascriptInterface public String snapshot(){PlaybackService s=playback;return s==null?"{}":s.snapshot();}
        @JavascriptInterface public void select(String s){if(s!=null&&s.length()<24000)runOnUiThread(()->command(PlaybackService.SELECT,s));}
        @JavascriptInterface public void toggle(){runOnUiThread(()->command(PlaybackService.TOGGLE,null));}
        @JavascriptInterface public void loadDirectory(String code,int req){
            if(destroyed)return;
            directories.execute(()->{
                JSONArray data=null;String error="";
                try{data=RadioNetwork.directory(code);}catch(Exception e){error="Imenik trenutno ni dosegljiv";}
                final String js="window.RadioDirectoryResult&&RadioDirectoryResult("+req+","+(data==null?"[]":data.toString())+","+JSONObject.quote(error)+")";
                runOnUiThread(()->{if(!destroyed)runJs(js);});
            });
        }
    }
    private WebResourceResponse asset(Uri u){
        String path=u.getPath();
        try{
            if(path==null||!path.startsWith("/assets/")||path.contains(".."))throw new Exception();
            String file=path.substring(8);
            if(!file.matches("(index\\.html|catalog\\.js|local-radio\\.js|tv-simple\\.js|logos/[a-zA-Z0-9._-]+)"))throw new Exception();
            String mime=file.endsWith(".html")?"text/html":file.endsWith(".js")?"application/javascript":file.endsWith(".png")?"image/png":file.endsWith(".webp")?"image/webp":"image/jpeg";
            return new WebResourceResponse(mime,file.endsWith(".html")||file.endsWith(".js")?"UTF-8":null,getAssets().open(file));
        }catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",404,"Not found",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    }
    private WebView web;
    private boolean exitArmed=false;
    private long okDown=0;
    private boolean okLong=false;
    
    private boolean foreground=false;
    private boolean backPending=false;
    private void screen(boolean active,int percent){
        if(!foreground){getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);return;}
        if(active)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        // The TV view dims its own pixels, independent of hardware backlight support.
        if(attrs.screenBrightness!=-1f){attrs.screenBrightness=-1f;getWindow().setAttributes(attrs);}
    }
    public final class ScreenBridge {
        @JavascriptInterface public void update(boolean active,int percent){
            runOnUiThread(()->{
                if(web==null||web.getUrl()==null)return;
                Uri uri=Uri.parse(web.getUrl());
                if("https".equals(uri.getScheme())&&ASSET_HOST.equals(uri.getHost()))screen(active,percent);
            });
        }
    }

    private void runJs(String js){if(web!=null)web.evaluateJavascript(js,null);}

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        foreground=true;
        getWindow().getDecorView().setSystemUiVisibility(
          View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        
        web=new WebView(this);
        web.setBackgroundColor(0xFF171C25);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new ScreenBridge(),"RadioTvScreen");
        web.addJavascriptInterface(new NativeBridge(),"RadioNative");
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri u=req.getUrl();
                if("https".equals(u.getScheme())&&ASSET_HOST.equals(u.getHost()))return asset(u);
                // Only HTTPS artwork/logos can leave the local asset origin; CSP blocks all scripts/frames/network JS.
                if(!req.isForMainFrame()&&"https".equals(u.getScheme()))return null;
                return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                return !RADIO_URL.equals(req.getUrl().toString());
            }
        });
        setContentView(web);
        web.loadUrl(RADIO_URL);
        web.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int key=e.getKeyCode();
        String dir=null;
        if(key==KeyEvent.KEYCODE_DPAD_LEFT)dir="left";
        else if(key==KeyEvent.KEYCODE_DPAD_RIGHT)dir="right";
        else if(key==KeyEvent.KEYCODE_DPAD_UP)dir="up";
        else if(key==KeyEvent.KEYCODE_DPAD_DOWN)dir="down";
        if(dir!=null){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
                exitArmed=false;
                runJs("window.RadioTvNav&&RadioTvNav.move('"+dir+"')");
            }
            return true; // Never let WebView trap focus in an HTML volume slider.
        }
        if(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){exitArmed=false;runJs("window.RadioTvNav&&RadioTvNav.page("+(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1)+")");}
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER){
            if(e.getAction()==KeyEvent.ACTION_DOWN){
                if(e.getRepeatCount()==0){okDown=e.getEventTime();okLong=false;exitArmed=false;}
                else if(!okLong&&e.getEventTime()-okDown>=650){okLong=true;runJs("window.RadioTvNav&&RadioTvNav.favorite()");}
            }else if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled()&&!okLong){
                runJs(e.getEventTime()-okDown>=650?"window.RadioTvNav&&RadioTvNav.favorite()":"window.RadioTvNav&&RadioTvNav.select()");
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY||key==KeyEvent.KEYCODE_MEDIA_PAUSE){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
                PlaybackService svc=playback;
                if(svc!=null){
                    try{
                        boolean active=new JSONObject(svc.snapshot()).optBoolean("wanted");
                        if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||(key==KeyEvent.KEYCODE_MEDIA_PLAY&&!active)||(key==KeyEvent.KEYCODE_MEDIA_PAUSE&&active))command(PlaybackService.TOGGLE,null);
                    }catch(Exception ignored){}
                }
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_MENU){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)
                runJs("window.RadioTvNav&&RadioTvNav.favorite()");
            return true;
        }
        if(key==KeyEvent.KEYCODE_BACK){
            if(e.getAction()==KeyEvent.ACTION_UP&&!backPending){
                if(exitArmed){startService(new Intent(this,PlaybackService.class).setAction(PlaybackService.STOP));finish();exitArmed=false;}
                else if(web!=null){
                    backPending=true;
                    web.evaluateJavascript("!!(window.RadioTvNav&&RadioTvNav.back())",result->{
                        backPending=false;
                        if("true".equals(result)){exitArmed=false;return;}
                        exitArmed=true;
                        Toast.makeText(this,"Nazaj še enkrat za ustavitev in izhod",Toast.LENGTH_SHORT).show();
                    });
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(e); // Hardware volume keys work as normal.
    }
    @Override protected void onStart(){
        super.onStart();
        bound=bindService(new Intent(this,PlaybackService.class),connection,Context.BIND_AUTO_CREATE);
    }
    @Override protected void onStop(){
        if(bound){unbindService(connection);bound=false;}playback=null;
        super.onStop();
    }
    @Override public void onBackPressed(){runJs("window.RadioTvNav&&RadioTvNav.back()");}
    @Override protected void onPause(){foreground=false;exitArmed=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);WindowManager.LayoutParams a=getWindow().getAttributes();a.screenBrightness=-1f;getWindow().setAttributes(a);runJs("window.RadioTvNav&&RadioTvNav.foreground(false)");super.onPause();}
    @Override protected void onResume(){super.onResume();foreground=true;runJs("window.RadioTvNav&&RadioTvNav.foreground(true)");}
    @Override protected void onDestroy(){
        destroyed=true;directories.shutdownNow();
        if(web!=null){web.removeJavascriptInterface("RadioNative");web.removeJavascriptInterface("RadioTvScreen");web.destroy();web=null;}
        super.onDestroy();
    }
}
