package studio.astra.orbit;
import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import java.util.Locale;
public class Track extends Service {
 static Track live;
 static String state="尚未启动", info="";
 static Route.P current;
 static Route.Geoid geoid;
 LocationManager lm;
 Route route;
 Handler handler=new Handler(Looper.getMainLooper());
 Route.Motion motion;
 PowerManager.WakeLock wake;
 long renew;
 boolean added,paused;
 String stage;
 int repairs;
 static final String SELECT="请在开发者选项 → 选择模拟位置信息应用中重新选择「星轨定位」";
 static String error(String stage,Exception e){
  String msg=e.getMessage();
  return stage+"失败 · "+e.getClass().getSimpleName()+(msg==null?"":"\n"+msg.substring(0,Math.min(220,msg.length())))+
   "\nAndroid "+Build.VERSION.RELEASE+" · "+Build.MANUFACTURER+" "+Build.MODEL;
 }
 boolean authorized(){
  return getSystemService(AppOpsManager.class).checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION,
   android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;
 }
 void register(boolean legacy){
  stage="注册 GPS 测试源";
  if(!legacy&&Build.VERSION.SDK_INT>=31){
   lm.addTestProvider("gps",new android.location.provider.ProviderProperties.Builder()
    .setHasSatelliteRequirement(true).setHasAltitudeSupport(true).setHasSpeedSupport(true)
    .setHasBearingSupport(true).setPowerUsage(Criteria.POWER_HIGH).setAccuracy(Criteria.ACCURACY_FINE).build());
  }else lm.addTestProvider("gps",false,true,false,false,true,true,true,Criteria.POWER_HIGH,Criteria.ACCURACY_FINE);
  added=true;stage="启用 GPS 测试源";lm.setTestProviderEnabled("gps",true);
 }
 void resetProvider(){
  if(!authorized())throw new SecurityException(SELECT);
  stage="重置 GPS 测试源";
  try{lm.removeTestProvider("gps");}catch(IllegalArgumentException absent){/* already absent */}
  added=false;register(true);repairs++;
 }
 void keepAwake(long now){
  if(!wake.isHeld()||now>=renew){wake.acquire(120000L);renew=now+90000L;}
 }
 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int flags,int id){
  if(i==null||"stop".equals(i.getAction())){finish("模拟已停止");return START_NOT_STICKY;}
  if(live!=null)return START_NOT_STICKY;
  try{
   stage="创建前台通知";
   NotificationManager nm=getSystemService(NotificationManager.class);
   nm.createNotificationChannel(new NotificationChannel("track","模拟定位",NotificationManager.IMPORTANCE_LOW));
   PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE);
   PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,Track.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
   startForeground(12,new Notification.Builder(this,"track").setSmallIcon(android.R.drawable.ic_menu_mylocation)
    .setContentTitle("星轨定位 · GPS 模拟中").setContentText("点按查看位置或暂停路线").setContentIntent(open)
    .addAction(android.R.drawable.ic_delete,"停止模拟",stop).setOngoing(true).build());
   stage="检查模拟位置授权";
   if(!authorized()){finish(SELECT);return START_NOT_STICKY;}
   lm=getSystemService(LocationManager.class);
   stage="检查系统定位";
   if(Build.VERSION.SDK_INT>=28?!lm.isLocationEnabled():!lm.isProviderEnabled("gps")){
    finish("请先在手机快捷设置中打开系统定位，再点开始模拟");return START_NOT_STICKY;
   }
   stage="读取路线";
   route=new Route(i.getStringExtra("points"),i.getStringExtra("speed"),i.getBooleanExtra("loop",false));
   stage="加载高程数据";
   if(geoid==null)geoid=new Route.Geoid(getAssets().open("egm.gtx"));
   repairs=0;
   try{register(false);}catch(IllegalArgumentException e){resetProvider();}
   stage="初始化运动";
   motion=new Route.Motion(route,i.getBooleanExtra("walk",true),i.getBooleanExtra("rests",true),new java.util.Random());
   stage="请求处理器唤醒";
   wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Orbit:Route");
   wake.setReferenceCounted(false);renew=0;paused=false;live=this;push();
  }catch(Exception e){finish(error(stage,e)+(stage.contains("GPS")?"\n"+SELECT:""));}
  return START_NOT_STICKY;
 }
 void toggle(){
  paused=!paused;motion.last=SystemClock.elapsedRealtime();
  handler.removeCallbacksAndMessages(null);push();
 }
 void push(){
  try{
   long now=SystemClock.elapsedRealtime();
   stage="续期处理器唤醒";keepAwake(now);
   stage="计算路线位置";
   Route.P p=motion.tick(now,paused);
   boolean end=motion.end();
   stage="生成定位数据";
   Location l=new Location("gps");l.setLatitude(p.lat);l.setLongitude(p.lon);
   l.setAltitude(p.h+geoid.offset(p));l.setVerticalAccuracyMeters(5);
   if(Build.VERSION.SDK_INT>=34){l.setMslAltitudeMeters(p.h);l.setMslAltitudeAccuracyMeters(5);}
   l.setAccuracy(4);l.setSpeed((float)motion.v);
   if(l.getSpeed()>0)l.setBearing((float)p.b);
   l.setTime(System.currentTimeMillis());l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
   stage="写入 GPS 位置";
   try{lm.setTestProviderLocation("gps",l);}
   catch(IllegalArgumentException e){
    if(repairs>0)throw e;
    resetProvider();stage="重新写入 GPS 位置";lm.setTestProviderLocation("gps",l);
   }
   current=p;
   state=route.total==0?"定点模拟中":end?"已到达 · 保持终点":paused?"已暂停 · 保持当前位置":motion.resting()?"步行短停 · "+(int)Math.ceil(motion.resumeAt-motion.active)+" 秒后继续":motion.walk?"步行中":"匀速移动中";
   info=String.format(Locale.US,"%.6f,  %.6f\n海拔 %.1f m   ·   %.1f km/h",p.lat,p.lon,p.h,l.getSpeed()*3.6);
   if(route.total>0)info+=String.format(Locale.US,"\n累计 %.1f 米  ·  更新延迟 %d 次",motion.meters,motion.delays);
   info+=(wake.isHeld()?"\n已持有唤醒锁":"\n唤醒锁未生效")+(repairs>0?" · GPS 已重建":"");
   handler.postDelayed(this::push,500);
  }catch(Exception e){finish(error(stage,e)+(stage.contains("GPS")?"\n"+SELECT:""));}
 }
 void clear(){
  handler.removeCallbacksAndMessages(null);
  if(wake!=null&&wake.isHeld())wake.release();
  if(added)try{lm.removeTestProvider("gps");}catch(IllegalArgumentException absent){}catch(Exception e){state+="\n请在开发者选项取消模拟位置应用";}
  added=false;live=null;current=null;info="";
 }
 void finish(String s){state=s;clear();stopForeground(true);stopSelf();}
 public void onDestroy(){clear();super.onDestroy();}
}
