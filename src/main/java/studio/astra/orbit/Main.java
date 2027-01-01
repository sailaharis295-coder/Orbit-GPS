package studio.astra.orbit;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.util.Locale;
import static java.lang.Math.*;

public class Main extends Activity {
 static final int INK=0xff132f43,TEAL=0xff006c62,GRAY=0xff516878;
 static final String DEMO="0.000000, 0.000000, 0\n0.000500, 0.000800, 0\n0.001000, 0.001600, 0";
 SharedPreferences prefs;
 LinearLayout box;
 EditText points,speed;
 TextView status,summary;
 Button start,pause,stop,gpx,example,mapButton;
 CheckBox loop,walk,rests;
 Chart chart;
 Route preview;
 Handler h=new Handler(Looper.getMainLooper());
 int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
 GradientDrawable bg(int col){GradientDrawable g=new GradientDrawable();g.setColor(col);g.setCornerRadius(dp(14));return g;}
 <T extends View>T add(T v,int height){
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height);lp.topMargin=dp(9);box.addView(v,lp);return v;
 }
 TextView text(String s,int size,int col){
  TextView v=add(new TextView(this),-2);v.setText(s);v.setTextSize(size);v.setTextColor(col);return v;
 }
 LinearLayout row(){return add(new LinearLayout(this),-2);}
 Button button(LinearLayout parent,String label,int col,View.OnClickListener f){
  Button b=new Button(this);b.setText(label);b.setTextSize(15);b.setTextColor(Color.WHITE);b.setBackground(bg(col));b.setOnClickListener(f);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(parent.getChildCount()>0)lp.leftMargin=dp(7);parent.addView(b,lp);return b;
 }
 EditText field(String s){
  EditText e=add(new EditText(this),-2);e.setTextSize(15);e.setBackground(bg(Color.WHITE));e.setTextColor(INK);e.setPadding(dp(12),dp(10),dp(12),dp(10));e.setText(s);return e;
 }
 public void onCreate(Bundle b){
  super.onCreate(b);prefs=getSharedPreferences("trip",0);
  ScrollView sc=new ScrollView(this);sc.setBackgroundColor(0xffedf4f5);
  box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(17),dp(10),dp(17),dp(36));sc.addView(box);
  sc.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
  setContentView(sc);box.setFocusableInTouchMode(true);box.requestFocus();
  text("星轨定位",27,INK).setTypeface(Typeface.DEFAULT_BOLD);
  text("WGS84    /    GPS 测试    ·    V1.5",13,TEAL);
  status=text("",16,INK);status.setTextIsSelectable(true);
  chart=add(new Chart(),dp(155));chart.setBackground(bg(INK));
  summary=text("",14,GRAY);
  mapButton=button(row(),"卫星地图  ·  选点 / 画路线",TEAL,v->openMap());
  LinearLayout actions=row();
  start=button(actions,"开始模拟",TEAL,v->begin());
  pause=button(actions,"暂停",INK,v->{if(Track.live!=null)Track.live.toggle();refresh();});
  stop=button(actions,"停止",0xffb34242,v->{if(Track.live!=null)Track.live.finish("模拟已停止");refresh();});
  text("纬度, 经度, 海拔（米）",17,INK).setTypeface(Typeface.DEFAULT_BOLD);
  text("每行一个点。单点固定，多点依次直连。连续重复坐标只保留首点。",14,GRAY);
  points=field(prefs.getString("p",""));points.setMinLines(3);points.setMaxLines(7);points.setGravity(Gravity.TOP);points.setHorizontallyScrolling(false);
  points.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  points.setOnTouchListener((v,e)->{if(v.canScrollVertically(1)||v.canScrollVertically(-1))v.getParent().requestDisallowInterceptTouchEvent(true);return false;});
  LinearLayout files=row();
  gpx=button(files,"导入 GPX",INK,v->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),11);}catch(Exception e){message("找不到文件选择器");}});
  example=button(files,"载入示例",GRAY,v->replace(DEMO));
  text("移动速度（km/h）",16,INK);
  speed=field(prefs.getString("s","5"));speed.setSingleLine();speed.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
  walk=add(new CheckBox(this),-2);walk.setText("步行变速（基准速度不超过 8 km/h）");walk.setChecked(prefs.getBoolean("walk",true));
  rests=add(new CheckBox(this),-2);rests.setText("步行时每 45～90 秒短停 2～5 秒");rests.setChecked(prefs.getBoolean("rests",true));
  walk.setOnCheckedChangeListener((v,t)->validate());
  loop=add(new CheckBox(this),-2);loop.setText("沿原路往返循环");loop.setChecked(prefs.getBoolean("l",false));
  text("模拟时本页保持亮屏，锁屏后仍请求处理器唤醒。暂停和终点驻留也会耗电，用完请点停止。更新间隔超过 1.5 秒计为一次延迟。",13,GRAY);
  text("首次使用",18,INK).setTypeface(Typeface.DEFAULT_BOLD);
  text("打开手机定位，在开发者选项中找到“选择模拟位置信息应用”，选中星轨定位。返回后点开始，允许使用期间定位。结束后点停止。",14,GRAY);
  button(row(),"打开开发者选项",TEAL,v->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));}catch(Exception e){message("请先在系统设置中开启开发者选项");}});
  text("仅模拟系统 GPS。卫星影像需联网。地图选点默认海拔为 0 米，可手动修改。高度基准按 EGM96 换算。示例使用虚构坐标。GPX 读取轨迹点或路线点，缺失海拔按 0 米，分段会相连。",13,GRAY);
  TextWatcher change=new TextWatcher(){public void beforeTextChanged(CharSequence a,int b,int c,int d){}public void onTextChanged(CharSequence a,int b,int c,int d){}public void afterTextChanged(Editable e){validate();}};
  points.addTextChangedListener(change);speed.addTextChangedListener(change);loop.setOnCheckedChangeListener((v,t)->validate());validate();
 }
 void openMap(){
  try{
   Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
   android.webkit.WebView web=new android.webkit.WebView(this);
   web.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
   web.getSettings().setJavaScriptEnabled(true);
   web.setWebChromeClient(new android.webkit.WebChromeClient());
   web.getSettings().setAllowContentAccess(false);
   web.getSettings().setAllowFileAccess(false);
   web.setWebViewClient(new android.webkit.WebViewClient(){
    public boolean shouldOverrideUrlLoading(android.webkit.WebView v,android.webkit.WebResourceRequest r){return true;}
   });
   web.addJavascriptInterface(new Object(){
    @android.webkit.JavascriptInterface public void cancel(){runOnUiThread(dialog::dismiss);}
    @android.webkit.JavascriptInterface public void apply(String value){
     runOnUiThread(()->{
      if(!dialog.isShowing()||Track.live!=null||value==null||value.length()>160000)return;
      try{new Route(value,"5",false);}catch(Exception e){message("请检查选点");return;}
      new AlertDialog.Builder(Main.this).setMessage("用卫星地图选点替换当前路线？").setNegativeButton("继续选点",null).setPositiveButton("使用",(d,w)->{points.setText(value);save();dialog.dismiss();}).show();
     });
    }
   },"Orbit");
   dialog.setContentView(web);
   dialog.setOnDismissListener(d->{web.removeJavascriptInterface("Orbit");web.destroy();});
   dialog.show();
   web.loadUrl("file:///android_asset/map.html");
  }catch(Exception ex){message("请安装或更新 Android 系统 WebView");}
 }
 void replace(String s){new AlertDialog.Builder(this).setMessage("替换当前路线？").setNegativeButton("取消",null).setPositiveButton("替换",(d,w)->{points.setText(s);save();}).show();}
 void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void validate(){
  try{
   preview=new Route(points.getText().toString(),speed.getText().toString(),loop.isChecked());
   String kind=walk.isChecked()&&preview.speed<=8/3.6?"步行":"匀速";
   summary.setText(preview.total==0?"单点驻留":String.format(Locale.US,"%s · %d 点 · %.1f 米 · 单程约 %.1f 分钟（不含停顿）",kind,preview.pts.size(),preview.total,preview.total/preview.speed/60));
  }catch(Exception e){preview=null;summary.setText(e.getMessage());}
  chart.invalidate();refresh();
 }
 void save(){prefs.edit().putString("p",points.getText().toString()).putString("s",speed.getText().toString()).putBoolean("l",loop.isChecked()).putBoolean("walk",walk.isChecked()).putBoolean("rests",rests.isChecked()).apply();}
 void begin(){
  if(preview==null||Track.live!=null)return;
  if(points.length()>180000){message("路线文本过长，请精简后重试");return;}save();
  if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
   String[] perms={android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.POST_NOTIFICATIONS};
   requestPermissions(java.util.Arrays.copyOf(perms,Build.VERSION.SDK_INT>=33?3:2),7);return;
  }
  try{startForegroundService(new Intent(this,Track.class).putExtra("points",points.getText().toString()).putExtra("speed",speed.getText().toString()).putExtra("loop",loop.isChecked()).putExtra("walk",walk.isChecked()).putExtra("rests",rests.isChecked()));}
  catch(Exception e){Track.state=Track.error("启动前台服务",e);refresh();}
 }
 public void onRequestPermissionsResult(int id,String[] p,int[] r){
  if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED)begin();else message("需要定位权限才能启动定位前台服务");
 }
 void enable(View v,boolean on){if(v.isEnabled()!=on){v.setEnabled(on);v.setAlpha(on?1:.45f);}}
 void refresh(){
  Track t=Track.live;boolean off=t==null;
  status.setKeepScreenOn(!off);
  for(View v:new View[]{points,speed,loop,example,gpx,mapButton,walk})enable(v,off);
  enable(rests,off&&walk.isChecked()&&preview!=null&&preview.speed<=8/3.6&&preview.total>0);
  enable(start,off&&preview!=null);enable(stop,!off);enable(pause,!off&&t.route.total>0&&!Track.state.startsWith("已到达"));pause.setText(!off&&t.paused?"继续":"暂停");
  String label=Track.state+(off?"":"\n"+Track.info);if(!label.contentEquals(status.getText()))status.setText(label);chart.invalidate();
 }
 void poll(){refresh();h.postDelayed(this::poll,500);}
 protected void onResume(){super.onResume();poll();}
 protected void onPause(){h.removeCallbacksAndMessages(null);save();super.onPause();}
 protected void onActivityResult(int id,int result,Intent data){
  if(id!=11||result!=RESULT_OK||data==null)return;
  try(InputStream in=getContentResolver().openInputStream(data.getData())){
   XmlPullParser x=Xml.newPullParser();x.setInput(in,null);
   StringBuilder out=new StringBuilder();String lat=null,lon=null,ele="0";int n=0;
   for(int ev=x.next();ev!=XmlPullParser.END_DOCUMENT;ev=x.next()){
    String name=x.getName();boolean pt="trkpt".equals(name)||"rtept".equals(name);
    if(ev==XmlPullParser.START_TAG&&pt){lat=x.getAttributeValue(null,"lat");lon=x.getAttributeValue(null,"lon");ele="0";}
    else if(ev==XmlPullParser.START_TAG&&"ele".equals(name)&&lat!=null)ele=x.nextText().trim();
    else if(ev==XmlPullParser.END_TAG&&pt){
     if(++n>3000)throw new IOException();
     out.append(Double.parseDouble(lat)).append(", ").append(Double.parseDouble(lon)).append(", ").append(Double.parseDouble(ele)).append('\n');lat=null;
    }
   }
   if(n==0)throw new IOException();replace(out.toString().trim());
  }catch(Exception e){message("无法读取，请使用含 1 到 3000 个轨迹点或路线点的 GPX");}
 }
 class Chart extends View {
  Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  Chart(){super(Main.this);}
  protected void onDraw(Canvas c){
   int w=getWidth(),h=getHeight();paint.setStrokeWidth(dp(1));paint.setColor(0x224bd9c4);
   for(int i=dp(20);i<w;i+=dp(26))c.drawLine(i,dp(8),i,h-dp(8),paint);
   for(int i=dp(20);i<h;i+=dp(26))c.drawLine(dp(8),i,w-dp(8),i,paint);
   if(preview==null)return;
   Route.P a=preview.pts.get(0);double k=cos(toRadians(a.lat)),l=0,r=0,b=0,t=0;
   for(Route.P p:preview.pts){double x=Route.wrap(p.lon-a.lon)*k,y=p.lat-a.lat;l=min(l,x);r=max(r,x);b=min(b,y);t=max(t,y);}
   double scale=min((w-dp(52))/max(1e-9,r-l),(h-dp(50))/max(1e-9,t-b));
   float ox=(float)(w*.5-(l+r)*scale*.5),oy=(float)(h*.5+(b+t)*scale*.5),px=ox,py=oy;
   paint.setStrokeWidth(dp(3));paint.setColor(0xff64efd3);
   for(Route.P p:preview.pts){
    float x=ox+(float)(Route.wrap(p.lon-a.lon)*k*scale),y=oy-(float)((p.lat-a.lat)*scale);
    c.drawLine(px,py,x,y,paint);c.drawCircle(x,y,dp(4),paint);px=x;py=y;
   }
   paint.setColor(0xffffc467);c.drawCircle(px,py,dp(6),paint);
   Route.P q=Track.current==null?a:Track.current;
   float x=ox+(float)(Route.wrap(q.lon-a.lon)*k*scale),y=oy-(float)((q.lat-a.lat)*scale);
   paint.setColor(0x6655eaff);c.drawCircle(x,y,dp(14),paint);paint.setColor(Color.WHITE);c.drawCircle(x,y,dp(6),paint);
   paint.setTextSize(dp(11));c.drawText("↑ 北    路线示意",dp(10),dp(16),paint);
  }
 }
}
