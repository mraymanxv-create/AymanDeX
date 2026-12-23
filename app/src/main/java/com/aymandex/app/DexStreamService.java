package com.aymandex.app;
​import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.WindowManager;
​import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
​public class DexStreamService extends Service {
public static volatile boolean isRunning = false;
private static final int PORT = 8080;
private static final String CHANNEL_ID = "aymandex_stream";
​private MediaProjection projection;
private VirtualDisplay virtualDisplay;
private ImageReader imageReader;
private HandlerThread captureThread;
private ServerSocket serverSocket;
private Thread serverThread;
​private volatile byte[] latestJpeg = new byte[0];
private volatile int jpegQuality = 60;
private volatile long lastCaptureMs = 0;
​@Override
public IBinder onBind(Intent intent) {
return null;
}
​@Override
public int onStartCommand(Intent intent, int flags, int startId) {
startForegroundNotif();
if (intent == null) {
return START_NOT_STICKY;
}
int code = intent.getIntExtra("code", 0);
Intent data = intent.getParcelableExtra("data");
if (code != 0 && data != null) {
stopEverything();
startCapture(code, data);
startHttpServer();
isRunning = true;
}
return START_NOT_STICKY;
}
​private void startForegroundNotif() {
NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
if (Build.VERSION.SDK_INT >= 26) {
NotificationChannel ch = new NotificationChannel(
CHANNEL_ID, "AymanDeX Stream", NotificationManager.IMPORTANCE_LOW);
nm.createNotificationChannel(ch);
}
Notification.Builder nb = Build.VERSION.SDK_INT >= 26
? new Notification.Builder(this, CHANNEL_ID)
: new Notification.Builder(this);
Notification n = nb.setContentTitle("AymanDeX")
.setContentText("البث شغال على المنفذ " + PORT)
.setSmallIcon(android.R.drawable.stat_sys_upload)
.build();
if (Build.VERSION.SDK_INT >= 29) {
startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
} else {
startForeground(1, n);
}
}
​private void startCapture(int code, Intent data) {
MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
projection = mpm.getMediaProjection(code, data);
if (projection == null) return;
​Handler mainHandler = new Handler(Looper.getMainLooper());
projection.registerCallback(new MediaProjection.Callback() {
@Override
public void onStop() {
stopSelf();
}
}, mainHandler);
​WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
DisplayMetrics dm = new DisplayMetrics();
wm.getDefaultDisplay().getRealMetrics(dm);
​int maxW = 720;
float scale = Math.min(1f, (float) maxW / Math.max(dm.widthPixels, 1));
int w = Math.max(240, Math.round(dm.widthPixels * scale));
int h = Math.max(240, Math.round(dm.heightPixels * scale));
int dpi = dm.densityDpi;
​captureThread = new HandlerThread("DexCapture");
captureThread.start();
Handler capHandler = new Handler(captureThread.getLooper());
​imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
imageReader.setOnImageAvailableListener(reader -> {
long now = System.currentTimeMillis();
if (now - lastCaptureMs < 55) {
Image skipped = reader.acquireLatestImage();
if (skipped != null) skipped.close();
return;
}
Image img = null;
try {
img = reader.acquireLatestImage();
if (img == null) return;
lastCaptureMs = now;
Image.Plane plane = img.getPlanes()[0];
ByteBuffer buf = plane.getBuffer();
int pixelStride = plane.getPixelStride();
int rowStride = plane.getRowStride();
int rowPadding = rowStride - pixelStride * img.getWidth();
​Bitmap bmp = Bitmap.createBitmap(
img.getWidth() + rowPadding / pixelStride,
img.getHeight(),
Bitmap.Config.ARGB_8888);
bmp.copyPixelsFromBuffer(buf);
​Bitmap cropped = rowPadding == 0
? bmp
: Bitmap.createBitmap(bmp, 0, 0, img.getWidth(), img.getHeight());
ByteArrayOutputStream baos = new ByteArrayOutputStream(32768);
cropped.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos);
latestJpeg = baos.toByteArray();
​if (cropped != bmp) cropped.recycle();
bmp.recycle();
} catch (Throwable ignored) {
} finally {
if (img != null) img.close();
}
}, capHandler);
​virtualDisplay = projection.createVirtualDisplay(
"AymanDeX", w, h, dpi,
DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
imageReader.getSurface(), null, capHandler);
}
​private void startHttpServer() {
serverThread = new Thread(() -> {
try {
serverSocket = new ServerSocket(PORT);
while (!serverSocket.isClosed()) {
Socket s = serverSocket.accept();
new Thread(() -> handleClient(s)).start();
}
} catch (Throwable ignored) {
}
});
serverThread.start();
}
​private void handleClient(Socket s) {
try (Socket socket = s;
BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
OutputStream out = socket.getOutputStream()) {
​String line = in.readLine();
if (line == null || line.isEmpty()) return;
String[] parts = line.split(" ");
String target = parts.length > 1 ? parts[1] : "/";
while (true) {
String hdr = in.readLine();
if (hdr == null || hdr.isEmpty()) break;
}
​Uri uri = Uri.parse("http://local" + target);
String path = uri.getPath() != null ? uri.getPath() : "/";
​if ("/".equals(path)) {
sendBytes(out, "200 OK", "text/html; charset=utf-8",
buildHtml().getBytes(StandardCharsets.UTF_8));
} else if ("/frame".equals(path)) {
String q = uri.getQueryParameter("q");
if (q != null) {
try {
jpegQuality = Math.max(25, Math.min(90, Integer.parseInt(q)));
} catch (Exception ignored) {
}
}
byte[] jpg = latestJpeg;
if (jpg.length > 0) {
sendBytes(out, "200 OK", "image/jpeg", jpg);
} else {
sendBytes(out, "204 No Content", "text/plain", new byte[0]);
}
} else if ("/apps".equals(path)) {
sendBytes(out, "200 OK", "application/json; charset=utf-8",
buildAppsJson().getBytes(StandardCharsets.UTF_8));
} else if ("/launch".equals(path)) {
String pkg = uri.getQueryParameter("pkg");
if (pkg != null) {
pkg = URLDecoder.decode(pkg, "UTF-8");
Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
if (launch != null) {
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
startActivity(launch);
}
}
sendBytes(out, "200 OK", "text/plain", "ok".getBytes(StandardCharsets.UTF_8));
} else if ("/tap".equals(path)) {
DexAccessibilityService acc = DexAccessibilityService.instance;
if (acc != null) {
float x = Float.parseFloat(uri.getQueryParameter("x"));
float y = Float.parseFloat(uri.getQueryParameter("y"));
acc.tap(x, y);
}
sendBytes(out, "200 OK", "text/plain", "ok".getBytes(StandardCharsets.UTF_8));
} else if ("/swipe".equals(path)) {
DexAccessibilityService acc = DexAccessibilityService.instance;
if (acc != null) {
float x1 = Float.parseFloat(uri.getQueryParameter("x1"));
float y1 = Float.parseFloat(uri.getQueryParameter("y1"));
float x2 = Float.parseFloat(uri.getQueryParameter("x2"));
float y2 = Float.parseFloat(uri.getQueryParameter("y2"));
long d = Long.parseLong(uri.getQueryParameter("d"));
acc.swipe(x1, y1, x2, y2, d);
}
sendBytes(out, "200 OK", "text/plain", "ok".getBytes(StandardCharsets.UTF_8));
} else if ("/nav".equals(path)) {
DexAccessibilityService acc = DexAccessibilityService.instance;
String k = uri.getQueryParameter("k");
if (acc != null && k != null) {
if ("home".equals(k)) acc.pressGlobal(AccessibilityService.GLOBAL_ACTION_HOME);
else if ("back".equals(k)) acc.pressGlobal(AccessibilityService.GLOBAL_ACTION_BACK);
else if ("recents".equals(k)) acc.pressGlobal(AccessibilityService.GLOBAL_ACTION_RECENTS);
}
sendBytes(out, "200 OK", "text/plain", "ok".getBytes(StandardCharsets.UTF_8));
} else {
sendBytes(out, "404 Not Found", "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
}
} catch (Throwable ignored) {
}
}
​private void sendBytes(OutputStream out, String status, String type, byte[] data) throws Exception {
String header = "HTTP/1.1 " + status + "\r\n" +
"Content-Type: " + type + "\r\n" +
"Content-Length: " + data.length + "\r\n" +
"Cache-Control: no-store, no-cache, must-revalidate\r\n" +
"Connection: close\r\n\r\n";
out.write(header.getBytes(StandardCharsets.US_ASCII));
out.write(data);
out.flush();
}
​private String buildAppsJson() {
PackageManager pm = getPackageManager();
Intent i = new Intent(Intent.ACTION_MAIN);
i.addCategory(Intent.CATEGORY_LAUNCHER);
List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
StringBuilder sb = new StringBuilder("[");
boolean first = true;
for (ResolveInfo ri : list) {
String label = ri.loadLabel(pm).toString()
.replace("\", "\\").replace(""", "\"").replace("\n", " ");
String pkg = ri.activityInfo.packageName;
if (!first) sb.append(",");
first = false;
sb.append("{"name":"").append(label).append("","pkg":"").append(pkg).append(""}");
}
sb.append("]");
return sb.toString();
}
​private String buildHtml() {
return "<!DOCTYPE html><html lang='ar' dir='rtl'><head><meta charset='utf-8'>"
+ "<title>AymanDeX</title>"
+ "<style>"
+ "*{box-sizing:border-box;margin:0;padding:0;font-family:Segoe UI,Arial,sans-serif}"
+ "body{background:#0B192C;color:#E2E8F0;height:100vh;overflow:hidden;display:flex;flex-direction:column}"
+ "#desk{flex:1;display:flex;align-items:center;justify-content:center;position:relative;overflow:hidden;"
+ "background:radial-gradient(circle at top,#1E3E62,#0B192C 70%)}"
+ "#screen{max-width:98%;max-height:96%;border-radius:10px;box-shadow:0 10px 40px rgba(0,0,0,.6);"
+ "cursor:crosshair;background:#000;user-select:none;-webkit-user-drag:none}"
+ "#drawer{display:none;position:absolute;bottom:10px;right:12px;width:360px;max-height:72vh;"
+ "background:#10253F;border:1px solid #2A4C73;border-radius:14px;padding:12px;overflow:auto;"
+ "box-shadow:0 12px 32px rgba(0,0,0,.65);z-index:20}"
+ "#drawer input{width:100%;padding:8px 10px;margin-bottom:10px;border-radius:8px;border:1px solid #2A4C73;"
+ "background:#0B192C;color:#fff}"
+ ".apps{display:flex;flex-wrap:wrap;gap:6px}"
+ ".app{width:31%;padding:8px 4px;background:#183558;border-radius:8px;text-align:center;"
+ "font-size:12px;cursor:pointer;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}"
+ ".app:hover{background:#0EA5E9;color:#fff}"
+ "#bar{height:48px;background:#081220;border-top:1px solid #1E3E62;display:flex;"
+ "align-items:center;padding:0 12px;gap:8px}"
+ "button,select{background:#183558;color:#E2E8F0;border:1px solid #2A4C73;border-radius:8px;"
+ "padding:6px 12px;cursor:pointer;font-size:13px}"
+ "button:hover{background:#0EA5E9;color:#fff}"
+ ".spacer{flex:1}"
+ "#clock{font-size:13px;color:#94A3B8;direction:ltr}"
+ "</style></head><body>"
+ "<div id='desk'>"
+ "<img id='screen' draggable='false' alt='AymanDeX'/>"
+ "<div id='drawer'><input id='search' placeholder='ابحث عن تطبيق...'><div class='apps' id='apps'></div></div>"
+ "</div>"
+ "<div id='bar'>"
+ "<button id='btnApps'>التطبيقات</button>"
+ "<button onclick="send('/nav?k=back')">رجوع</button>"
+ "<button onclick="send('/nav?k=home')">الرئيسية</button>"
+ "<button onclick="send('/nav?k=recents')">الحديثة</button>"
+ "<select id='q'><option value='40'>سريع (40%)</option><option value='60' selected>متوازن (60%)</option><option value='85'>عالي (85%)</option></select>"
+ "<button id='btnFs'>ملء الشاشة</button>"
+ "<div class='spacer'></div>"
+ "<div id='clock'>--:--</div>"
+ "</div>"
+ "<script>"
+ "var img=document.getElementById('screen'),q=document.getElementById('q');"
+ "var drawer=document.getElementById('drawer'),appsEl=document.getElementById('apps'),allApps=[];"
+ "function send(u){var x=new XMLHttpRequest();x.open('GET',u,true);x.send();}"
+ "var busy=false;"
+ "function next(){if(busy)return;busy=true;var n=new Image();"
+ "n.onload=function(){img.src=n.src;busy=false;setTimeout(next,45);};"
+ "n.onerror=function(){busy=false;setTimeout(next,250);};"
+ "n.src='/frame?q='+q.value+'&t='+Date.now();}"
+ "next();"
+ "var sx=0,sy=0,st=0,down=false;"
+ "function pos(e){var r=img.getBoundingClientRect();"
+ "return {x:(e.clientX-r.left)/r.width,y:(e.clientY-r.top)/r.height};}"
+ "img.onmousedown=function(e){var p=pos(e);sx=p.x;sy=p.y;st=Date.now();down=true;};"
+ "window.onmouseup=function(e){if(!down)return;down=false;var p=pos(e);"
+ "var dx=Math.abs(p.x-sx),dy=Math.abs(p.y-sy);"
+ "if(dx<0.02&&dy<0.02){send('/tap?x='+p.x.toFixed(4)+'&y='+p.y.toFixed(4));}"
+ "else{send('/swipe?x1='+sx.toFixed(4)+'&y1='+sy.toFixed(4)+'&x2='+p.x.toFixed(4)+'&y2='+p.y.toFixed(4)+'&d='+Math.max(100,Date.now()-st));}};"
+ "function renderApps(f){appsEl.innerHTML='';f=f.toLowerCase();"
+ "for(var i=0;i<allApps.length;i++){var a=allApps[i];if(f&&a.name.toLowerCase().indexOf(f)=-1)continue;"
+ "var d=document.createElement('div');d.className='app';d.textContent=a.name;d.title=a.name;"
+ "(function(pkg){d.onclick=function(){send('/launch?pkg='+encodeURIComponent(pkg));drawer.style.display='none';};})(a.pkg);"
+ "appsEl.appendChild(d);}}"
+ "document.getElementById('btnApps').onclick=function(){"
+ "var open=drawer.style.display='block';drawer.style.display=open?'none':'block';"
+ "if(!open&&!allApps.length){var x=new XMLHttpRequest();x.open('GET','/apps',true);"
+ "x.onload=function(){try{allApps=JSON.parse(x.responseText);renderApps('');}catch(e){}};x.send();}};"
+ "document.getElementById('search').oninput=function(){renderApps(this.value);};"
+ "document.getElementById('btnFs').onclick=function(){var e=document.documentElement;"
+ "if(e.requestFullscreen)e.requestFullscreen();else if(e.webkitRequestFullscreen)e.webkitRequestFullscreen();};"
+ "function tick(){var d=new Date();document.getElementById('clock').textContent="
+ "('0'+d.getHours()).slice(-2)+':'+('0'+d.getMinutes()).slice(-2);}tick();setInterval(tick,10000);"
+ "</script></body></html>";
}
​private void stopEverything() {
isRunning = false;
try { if (serverSocket != null) serverSocket.close(); } catch (Throwable ignored) {}
serverSocket = null;
try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Throwable ignored) {}
virtualDisplay = null;
try { if (imageReader != null) imageReader.close(); } catch (Throwable ignored) {}
imageReader = null;
try { if (projection != null) projection.stop(); } catch (Throwable ignored) {}
projection = null;
try { if (captureThread != null) captureThread.quitSafely(); } catch (Throwable ignored) {}
captureThread = null;
}
​@Override
public void onDestroy() {
stopEverything();
super.onDestroy();
}
}
