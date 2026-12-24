package si.radioplus.tv;

import android.app.*;
import android.content.*;
import android.os.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadata;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.metadata.icy.IcyInfo;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

@UnstableApi
public class PlaybackService extends Service {
    private static final String CHANNEL="radio_plus_tv_audio";
    static final String SELECT="si.radioplus.tv.SELECT", TOGGLE="si.radioplus.tv.TOGGLE", PAUSE="si.radioplus.tv.PAUSE", STOP="si.radioplus.tv.STOP";
    public final class LocalBinder extends Binder { PlaybackService service(){return PlaybackService.this;} }
    private final LocalBinder binder=new LocalBinder();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService resolver=Executors.newFixedThreadPool(2);
    private Future<?> resolveTask;
    private final ExecutorService artWorker=Executors.newFixedThreadPool(2);
    private Future<?> artTask;
    private final ExecutorService metaWorker=Executors.newSingleThreadExecutor();
    private final Map<String,String> artCache=new LinkedHashMap<>();
    private ExoPlayer player;
    private MediaSession mediaSession;
    private String id="",name="",logo="",artist="",title="",cover="",status="Izberi postajo",stream="";
    private List<String> urls=new ArrayList<>();
    private int index=0,attempt=0,generation=0;
    private boolean wanted=false,starting=false,inForeground=false,metaBusy=false,destroyed=false;
    private long startedAt,bufferAt,lastMetadataAt,lastPollAt;
    private volatile String snapshot="{}";

    String snapshot(){return snapshot;}
    @Override public IBinder onBind(Intent intent){return binder;}
    @Override public void onCreate(){
        super.onCreate();
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setUserAgent("RadioPlusTV/2.4").setConnectTimeoutMs(10000).setReadTimeoutMs(15000)
            .setAllowCrossProtocolRedirects(false);
        player=new ExoPlayer.Builder(this)
            .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
            .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(12000,40000,1200,3000).build())
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).build();
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean playing){if(playing){starting=false;bufferAt=0;status="";}else if(wanted&&player.getPlaybackSuppressionReason()!=Player.PLAYBACK_SUPPRESSION_REASON_NONE){status="Čakam na zvok …";}update();}
            @Override public void onPlaybackStateChanged(int state){
                if(!wanted){update();return;}
                if(state==Player.STATE_BUFFERING){if(bufferAt==0)bufferAt=SystemClock.elapsedRealtime();status="Medpomnjenje …";}
                if(state==Player.STATE_READY){starting=false;bufferAt=0;status=player.isPlaying()?"":"Pripravljeno";}
                if(state==Player.STATE_ENDED){int token=attempt;main.post(()->{if(wanted&&attempt==token)next("Prenos se je končal");});}
                update();
            }
            @Override public void onPlayerError(PlaybackException error){
                int token=attempt;main.post(()->{if(wanted&&attempt==token)next(error.getErrorCodeName());});
            }
            @Override public void onPlayWhenReadyChanged(boolean ready,int reason){
                if(!ready&&wanted&&(reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY||reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)){pause();}
                else update();
            }
            @Override public void onMetadata(Metadata metadata){
                if(!wanted||stream.isEmpty())return;
                for(int i=0;i<metadata.length();i++){
                    Metadata.Entry entry=metadata.get(i);
                    if(entry instanceof IcyInfo){
                        String raw=((IcyInfo)entry).title;if(raw==null||raw.trim().isEmpty())continue;
                        lastMetadataAt=SystemClock.elapsedRealtime();
                        accept(RadioNetwork.parse(raw,name));return;
                    }
                }
            }
            @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata m){
                if(!wanted||stream.isEmpty()||m.title==null)return;
                String a=m.artist==null?"":m.artist.toString(),t=m.title.toString();
                if(RadioNetwork.key(t).equals(RadioNetwork.key(name)))return;
                String[] song=RadioNetwork.pair(a,t,name);if(song==null)song=RadioNetwork.parse(t,name);
                if(song!=null){lastMetadataAt=SystemClock.elapsedRealtime();accept(song);}
            }
        });
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Radio+ TV – predvajanje",NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        mediaSession=new MediaSession(this,"RadioPlusTV24");
        mediaSession.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){resume();}
            @Override public void onPause(){pause();}
            @Override public void onStop(){stopRadio();}
        });
        mediaSession.setActive(true);update();main.post(tick);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null)return START_NOT_STICKY;
        String action=intent.getAction();
        // Start foreground before network work, only as a result of a user playback command.
        if(SELECT.equals(action)||TOGGLE.equals(action)){
            try{startForeground(24,notification());inForeground=true;}
            catch(Exception e){status="Predvajanje v ozadju ni dovoljeno";update();stopSelf();return START_NOT_STICKY;}
        }
        if(SELECT.equals(action)){
            try{
                JSONObject s=new JSONObject(intent.getStringExtra("station"));
                if(id.equals(s.optString("id"))){if(wanted)pause();else resume();}
                else choose(s);
            }catch(Exception e){stopRadio();}
        }else if(TOGGLE.equals(action)){if(wanted)pause();else resume();}
        else if(PAUSE.equals(action))pause();
        else if(STOP.equals(action))stopRadio();
        return START_NOT_STICKY;
    }
    private void choose(JSONObject station){
        wanted=false;attempt++;generation++;player.stop();player.clearMediaItems();
        id=station.optString("id");name=station.optString("name");logo=station.optString("logo");
        urls=new ArrayList<>();JSONArray a=station.optJSONArray("urls");
        if(a!=null)for(int i=0;i<a.length()&&i<15;i++){String u=a.optString(i);if(RadioNetwork.url(u)&&!urls.contains(u))urls.add(u);}
        index=0;clearSong();resume();
    }
    private void resume(){
        if(destroyed)return;
        if(urls.isEmpty()){status="Ni povezave";wanted=false;update();leaveForeground();return;}
        if(!inForeground){try{startForeground(24,notification());inForeground=true;}catch(Exception e){status="Začni predvajanje v aplikaciji";update();return;}}
        wanted=true;begin();
    }
    private void begin(){
        if(!wanted||destroyed)return;
        int token=++attempt;generation++;clearSong();
        starting=true;startedAt=SystemClock.elapsedRealtime();bufferAt=0;lastMetadataAt=0;lastPollAt=0;status="Povezujem se …";stream="";
        player.stop();player.clearMediaItems();update();
        if(index>=urls.size()){fail("Vsi viri nedosegljivi");return;}
        final String raw=urls.get(index);
        if(resolveTask!=null)resolveTask.cancel(true);
        resolveTask=resolver.submit(()->{
            try{
                String resolved=RadioNetwork.resolvePlaylist(raw);
                main.post(()->{
                    if(!wanted||attempt!=token||destroyed)return;
                    stream=resolved;startedAt=SystemClock.elapsedRealtime();bufferAt=0;
                    try{
                        MediaItem.Builder item=new MediaItem.Builder().setUri(resolved).setMediaId(id)
                            .setMediaMetadata(new androidx.media3.common.MediaMetadata.Builder().setTitle(name).build());
                        if(resolved.toLowerCase(Locale.ROOT).contains(".m3u8"))item.setMimeType(MimeTypes.APPLICATION_M3U8);
                        player.setMediaItem(item.build());player.prepare();player.play();update();
                    }catch(Exception e){next("Nezdružljiv vir");}
                });
            }catch(Exception e){main.post(()->{if(wanted&&attempt==token&&!destroyed)next("Vir nedosegljiv");});}
        });
    }
    private void next(String why){
        if(!wanted||destroyed)return;
        android.util.Log.w("RadioPlusTV","Vir "+(index+1)+"/"+urls.size()+" · "+name+" · "+why);
        index++;
        if(index>=urls.size()){fail("Vsi viri nedosegljivi");return;}
        begin();
    }
    private void fail(String why){wanted=false;attempt++;generation++;starting=false;if(resolveTask!=null)resolveTask.cancel(true);status=why;player.stop();clearSong();index=0;update();leaveForeground();}
    private void pause(){wanted=false;attempt++;generation++;starting=false;if(resolveTask!=null)resolveTask.cancel(true);if(artTask!=null)artTask.cancel(true);player.stop();status="Pavza";update();leaveForeground();}
    private void stopRadio(){pause();id="";name="";logo="";urls.clear();clearSong();status="Izberi postajo";update();}
    private void leaveForeground(){if(inForeground){stopForeground(true);inForeground=false;}stopSelf();}
    private void clearSong(){if(artTask!=null)artTask.cancel(true);artist="";title="";cover="";}
    private void accept(String[] song){
        if(song==null){if(!title.isEmpty()){generation++;clearSong();update();}return;}
        if(song[0].equals(artist)&&song[1].equals(title))return;
        artist=song[0];title=song[1];cover="";final int token=++generation;
        String a=artist,t=title,k=RadioNetwork.key(a)+"|"+RadioNetwork.key(t);
        if(artCache.containsKey(k)){cover=artCache.get(k);update();return;}
        update();if(artTask!=null)artTask.cancel(true);artTask=artWorker.submit(()->{
            String image=RadioNetwork.artwork(a,t);
            main.post(()->{
                if(destroyed)return;
                if(!image.isEmpty()){if(artCache.size()>150)artCache.remove(artCache.keySet().iterator().next());artCache.put(k,image);}
                if(wanted&&generation==token){cover=image;update();}
            });
        });
    }
    private final Runnable tick=new Runnable(){@Override public void run(){
        if(destroyed)return;
        if(wanted){
            long now=SystemClock.elapsedRealtime();
            if(starting&&now-startedAt>30000)next("Časovna omejitev zagona");
            else if(bufferAt>0&&now-bufferAt>40000)next("Dolgo medpomnjenje");
            else if(!metaBusy&&player.isPlaying()&&!stream.isEmpty()&&(lastMetadataAt==0||now-lastMetadataAt>60000)&&now-lastPollAt>25000){
                lastPollAt=now;metaBusy=true;final int token=attempt;final String raw=stream,station=name;
                final long previous=lastMetadataAt;
                metaWorker.execute(()->{
                    String[] result=RadioNetwork.stationMetadata(raw,station);
                    main.post(()->{metaBusy=false;if(!destroyed&&wanted&&token==attempt&&previous==lastMetadataAt&&result!=null)accept(result);});
                });
            }
        }
        main.postDelayed(this,2500);
    }};
    private void update(){
        if(player==null||destroyed)return;
        boolean playing=player.isPlaying();
        try{snapshot=new JSONObject().put("active",id).put("name",name).put("artist",artist).put("title",title).put("cover",cover)
            .put("logo",logo).put("status",status).put("playing",playing).put("wanted",wanted).put("sourceIndex",index+1).put("sourceCount",urls.size()).toString();}
        catch(JSONException ignored){}
        if(mediaSession!=null){
            int st=playing?PlaybackState.STATE_PLAYING:wanted?PlaybackState.STATE_BUFFERING:PlaybackState.STATE_PAUSED;
            mediaSession.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP).setState(st,PlaybackState.PLAYBACK_POSITION_UNKNOWN,playing?1:0).build());
            mediaSession.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title.isEmpty()?name:title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST,artist).putString(MediaMetadata.METADATA_KEY_ALBUM,name).build());
        }
        if(inForeground&&wanted)getSystemService(NotificationManager.class).notify(24,notification());
    }
    private PendingIntent command(String action,int request){
        return PendingIntent.getService(this,request,new Intent(this,PlaybackService.class).setAction(action),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification(){
        Notification.Builder n=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        n.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(name.isEmpty()?"Radio+ TV 2.4":name)
            .setContentText(title.isEmpty()?"Radio v živo":artist+" – "+title)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"Pavza",command(PAUSE,1)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Ustavi",command(STOP,2)).build());
        if(mediaSession!=null)n.setStyle(new Notification.MediaStyle().setMediaSession(mediaSession.getSessionToken()).setShowActionsInCompactView(0,1));
        return n.build();
    }
    @Override public void onTaskRemoved(Intent rootIntent){stopRadio();super.onTaskRemoved(rootIntent);}
    @Override public void onDestroy(){
        destroyed=true;wanted=false;main.removeCallbacksAndMessages(null);resolver.shutdownNow();artWorker.shutdownNow();metaWorker.shutdownNow();
        if(player!=null)player.release();if(mediaSession!=null){mediaSession.setActive(false);mediaSession.release();}
        if(inForeground)stopForeground(true);super.onDestroy();
    }
}
