package studio.astra.orbit;
import java.util.*;
import java.io.*;
import static java.lang.Math.*;

final class Route {
 static final double R=6371008.8;
 static class P {
  double lat,lon,h,m,b;
  P(double a,double o,double z){lat=a;lon=o;h=z;}
 }
 final ArrayList<P> pts=new ArrayList<>();
 double total,speed;
 boolean loop;
 static double wrap(double d){return (d+540)%360-180;}
 static double distance(P a,P b){
  double x=sin(toRadians(b.lat-a.lat)/2),y=sin(toRadians(b.lon-a.lon)/2);
  return 2*R*asin(sqrt(min(1,x*x+cos(toRadians(a.lat))*cos(toRadians(b.lat))*y*y)));
 }
 Route(String text,String rate,boolean repeat){
  int line=0;
  for(String row:text.split("\n")){
   line++;if(row.trim().isEmpty())continue;
   try{
    String[] v=row.trim().split("[,，\\s]+");
    if(v.length!=3)throw new Exception();
    P p=new P(Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2]));
    if(!(abs(p.lat)<=90&&abs(p.lon)<=180&&abs(p.h)<=100000))throw new Exception();
    if(pts.size()>=3000)throw new IllegalArgumentException();
    if(pts.size()>0){double d=distance(pts.get(pts.size()-1),p);if(d<.01)continue;if(d>20000000)throw new Exception();total+=d;}
    p.m=total;pts.add(p);
   }catch(Exception e){throw new IllegalArgumentException(pts.size()>=3000?"最多 3000 点":"检查第 "+line+" 行的纬度、经度、海拔及点间距离");}
  }
  if(pts.isEmpty())throw new IllegalArgumentException("请输入至少一个坐标点");
  try{speed=Double.parseDouble(rate.trim())/3.6;}catch(Exception e){speed=0;}
  if(total>0&&!(speed>0&&speed<=500))throw new IllegalArgumentException("速度须大于 0 且不超过 1800 km/h");
  if(total==0)speed=0;loop=repeat;
 }
 P sample(double seconds){
  return atDistance(speed*seconds);
 }
 P atDistance(double d){
  if(total==0||(!loop&&d>=total))return pts.get(pts.size()-1);
  if(loop)d%=2*total;
  boolean back=d>=total;if(back)d=2*total-d;
  int i=1;while(i<pts.size()-1&&pts.get(i).m<d)i++;
  P a=pts.get(i-1),b=pts.get(i);
  double f=(d-a.m)/(b.m-a.m),arc=(b.m-a.m)/R;
  double u=sin((1-f)*arc)/sin(arc),v=sin(f*arc)/sin(arc);
  double x=toRadians(a.lat),y=toRadians(b.lat),l=toRadians(wrap(b.lon-a.lon));
  double X=u*cos(x)+v*cos(y)*cos(l),Y=v*cos(y)*sin(l),Z=u*sin(x)+v*sin(y);
  P p=new P(toDegrees(atan2(Z,hypot(X,Y))),wrap(a.lon+toDegrees(atan2(Y,X))),a.h+f*(b.h-a.h));
  double t=toRadians(p.lat),k=toRadians(b.lon-p.lon);
  p.b=(toDegrees(atan2(sin(k)*cos(y),cos(t)*sin(y)-sin(t)*cos(y)*cos(k)))+360+(back?180:0))%360;
  p.m=d;return p;
 }
 static final class Motion {
  final Route r;
  final Random random;
  final boolean walk,breaks;
  double meters,v,active,stopAt,resumeAt,phase;
  long last=-1;
  int delays;
  Motion(Route route,boolean walking,boolean rests,Random rng){
   r=route;random=rng;walk=walking&&r.total>0&&r.speed<=8/3.6;breaks=walk&&rests;
   phase=random.nextDouble()*6.28;
   schedule();
  }
  void schedule(){
   stopAt=breaks?active+45+random.nextDouble()*45:Double.POSITIVE_INFINITY;
   resumeAt=stopAt+2+random.nextDouble()*3;
  }
  boolean end(){return !r.loop&&meters>=r.total;}
  boolean resting(){return active>=stopAt&&active<resumeAt;}
  double speedAt(double t){
   if(!walk)return r.speed;
   double ramp=min(1,min(t/1.6,(stopAt-t)/1.6));
   double base=r.speed*(1+.064*sin(t*.49+phase)+.035*sin(t*.83)+.015*sin(t*1.49));
   return base*max(0,ramp);
  }
  P tick(long now,boolean paused){
   long gap=last<0?0:max(0,now-last);last=now;
   if(!paused&&!end()&&r.total>0){
    if(gap>1500)delays++;
    double dt=min(gap,750)/1000.;
    double initial=speedAt(active);
    active+=dt;
    if(active>=resumeAt){active-=resumeAt;schedule();}
    v=speedAt(active);
    meters+=(initial+v)*dt*.5;
    if(end()){meters=r.total;v=0;}
   }else v=0;
   return r.atDistance(meters);
  }
 }
 static class Geoid {
  float[] grid=new float[721*1440];
  Geoid(InputStream in)throws IOException{
   try(DataInputStream s=new DataInputStream(new BufferedInputStream(in))){
    if(s.readDouble()!=-90||s.readDouble()!=-180||s.readDouble()!=.25||s.readDouble()!=.25||s.readInt()!=721||s.readInt()!=1440)throw new IOException("EGM96");
    for(int i=0;i<grid.length;i++)grid[i]=s.readFloat();
   }
  }
  double offset(P p){
   double x=(p.lon+180)*4,y=(p.lat+90)*4;
   int row=min(719,(int)y),a=row*1440+(int)x%1440,b=row*1440+((int)x+1)%1440;
   double u=x-floor(x),v=y-row;
   return (1-v)*((1-u)*grid[a]+u*grid[b])+v*((1-u)*grid[a+1440]+u*grid[b+1440]);
  }
 }
}
